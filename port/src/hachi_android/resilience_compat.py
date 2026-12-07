"""Narrow compatibility fixes for the pinned upstream Hachi resilience layer.

The pinned upstream retry classifier does not inspect httpx.HTTPStatusError.response,
and ResilientClient.generate_stream does not retry failures before the first token.
Patch these two gaps at runtime without forking or editing upstream source.
"""
from __future__ import annotations

import logging
import time
from collections.abc import Generator
from typing import Any

logger = logging.getLogger(__name__)
_INSTALLED = False


def _generate_stream_with_retry(
    self: Any,
    messages: list[Any],
    system_prompt: str | None = None,
    tools: list[dict[str, Any]] | None = None,
    dynamic_system: str | None = None,
) -> Generator[str, None, Any]:
    """Retry transient provider failures only until the first output chunk."""
    from hachi.core import resilience

    policy = self._policy
    recorder = self._recorder
    last_exc: BaseException | None = None

    for attempt in range(1, policy.max_attempts + 1):
        if not recorder.snapshot().is_usable():
            if last_exc is not None:
                raise last_exc
            raise RuntimeError(f"Provider {recorder._provider} circuit breaker is open")

        started = time.monotonic()
        inner_gen = self._inner.generate_stream(
            messages=messages,
            system_prompt=system_prompt,
            tools=tools,
            dynamic_system=dynamic_system,
        )
        emitted = False
        try:
            while True:
                try:
                    chunk = next(inner_gen)
                except StopIteration as stop:
                    response = stop.value
                    recorder.record_success((time.monotonic() - started) * 1000)
                    return response
                emitted = True
                try:
                    yield chunk
                except GeneratorExit:
                    inner_gen.close()
                    raise
        except GeneratorExit:
            raise
        except Exception as exc:
            last_exc = exc
            recorder.record_failure()
            # Retrying after a visible chunk could duplicate output or billing.
            if emitted or not resilience._is_transient(exc) or attempt >= policy.max_attempts:
                if not emitted and self._fallbacks:
                    logger.warning(
                        "Android resilience adapter: streaming failed before output; "
                        "trying configured fallback chain (%s)",
                        type(exc).__name__,
                    )
                    response = self._call_with_chain(
                        lambda client: (
                            lambda: client.generate(
                                messages=messages,
                                system_prompt=system_prompt,
                                tools=tools,
                                dynamic_system=dynamic_system,
                            )
                        ),
                        include_primary=False,
                    )
                    if response.content:
                        yield response.content
                    return response
                raise

            delay = policy.backoff_base_s * (2 ** (attempt - 1))
            logger.warning(
                "Android resilience adapter: transient stream failure "
                "(attempt %d/%d, %s); retrying in %.2fs",
                attempt,
                policy.max_attempts,
                type(exc).__name__,
                delay,
            )
            time.sleep(delay)

    if last_exc is not None:
        raise last_exc
    raise RuntimeError("Android resilience adapter: no streaming attempts made")


def install_resilience_compatibility_patch() -> None:
    """Install idempotent httpx-status classification and pre-output stream retry."""
    global _INSTALLED
    if _INSTALLED:
        return

    from hachi.core import resilience
    from hachi.core.resilience import ResilientClient

    original_classifier = resilience._is_transient

    def classify_httpx_status(exc: BaseException) -> bool:
        response = getattr(exc, "response", None)
        status_code = getattr(response, "status_code", None)
        if isinstance(status_code, int) and status_code in resilience._TRANSIENT_STATUS_CODES:
            return True
        return original_classifier(exc)

    resilience._is_transient = classify_httpx_status
    ResilientClient.generate_stream = _generate_stream_with_retry
    _INSTALLED = True
