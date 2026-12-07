"""Tests for Android-only resilience compatibility around pinned upstream Hachi."""
from types import SimpleNamespace

import pytest
import httpx

from hachi_android import resilience_compat as compat


class TransientHttpFailure(Exception):
    def __init__(self, status_code: int):
        self.response = SimpleNamespace(status_code=status_code)


class Recorder:
    def __init__(self):
        self.failures = 0
        self.successes = 0

    def snapshot(self):
        return SimpleNamespace(is_usable=lambda: True)

    def record_failure(self):
        self.failures += 1

    def record_success(self, _latency):
        self.successes += 1


class FlakyStream:
    def __init__(self):
        self.calls = 0

    def generate_stream(self, **_kwargs):
        self.calls += 1
        if self.calls == 1:
            raise TransientHttpFailure(503)
        yield "Hello"
        return SimpleNamespace(content="Hello")


def test_httpx_status_error_response_code_is_classified_as_transient():
    from hachi.core import resilience

    def status_error(code: int) -> httpx.HTTPStatusError:
        request = httpx.Request("POST", "https://example.invalid/chat/completions")
        response = httpx.Response(code, request=request)
        try:
            response.raise_for_status()
        except httpx.HTTPStatusError as exc:
            return exc
        raise AssertionError("Expected HTTPStatusError")

    compat.install_resilience_compatibility_patch()
    assert resilience._is_transient(status_error(503))
    assert not resilience._is_transient(status_error(404))


def test_stream_retries_503_before_first_chunk(monkeypatch):
    monkeypatch.setattr(compat.time, "sleep", lambda _delay: None)
    recorder = Recorder()
    stream = FlakyStream()
    fake = SimpleNamespace(
        _policy=SimpleNamespace(max_attempts=3, backoff_base_s=0.01),
        _recorder=recorder,
        _inner=stream,
        _fallbacks=[],
    )
    compat.install_resilience_compatibility_patch()
    gen = compat._generate_stream_with_retry(fake, messages=[])
    assert next(gen) == "Hello"
    with pytest.raises(StopIteration) as stopped:
        next(gen)
    assert stopped.value.value.content == "Hello"
    assert stream.calls == 2
    assert recorder.failures == 1
    assert recorder.successes == 1


def test_stream_does_not_retry_after_first_chunk(monkeypatch):
    monkeypatch.setattr(compat.time, "sleep", lambda _delay: None)

    class PartialThenFail:
        calls = 0

        def generate_stream(self, **_kwargs):
            self.calls += 1
            yield "partial"
            raise TransientHttpFailure(503)

    recorder = Recorder()
    stream = PartialThenFail()
    fake = SimpleNamespace(
        _policy=SimpleNamespace(max_attempts=3, backoff_base_s=0.01),
        _recorder=recorder,
        _inner=stream,
        _fallbacks=[],
    )
    compat.install_resilience_compatibility_patch()
    gen = compat._generate_stream_with_retry(fake, messages=[])
    assert next(gen) == "partial"
    with pytest.raises(TransientHttpFailure):
        next(gen)
    assert stream.calls == 1
    assert recorder.failures == 1


def test_non_transient_http_status_is_not_retried():
    class BadRequest:
        calls = 0

        def generate_stream(self, **_kwargs):
            self.calls += 1
            raise TransientHttpFailure(404)
            yield  # pragma: no cover

    recorder = Recorder()
    stream = BadRequest()
    fake = SimpleNamespace(
        _policy=SimpleNamespace(max_attempts=3, backoff_base_s=0.01),
        _recorder=recorder,
        _inner=stream,
        _fallbacks=[],
    )
    compat.install_resilience_compatibility_patch()
    with pytest.raises(TransientHttpFailure):
        next(compat._generate_stream_with_retry(fake, messages=[]))
    assert stream.calls == 1
