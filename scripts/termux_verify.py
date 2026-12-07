#!/usr/bin/env python3
"""Self-check for a Hachi-For-Android Termux install. Prints a table, writes JSON, exit 0 iff the CORE is usable.

CORE   = what the engine needs to start (upstream's core dependencies + hachi + hachi_android).
MEMORY = optional vector search (upstream degrades to keyword search without it).
"""
from __future__ import annotations

import importlib
import json
import platform
import sqlite3
import sys

CORE = ["pydantic", "pydantic_core", "fastapi", "starlette", "anthropic", "httpx", "typer", "uvicorn",
        "cryptography", "keyring", "PIL", "rich", "textual", "tomlkit", "platformdirs", "hachi", "hachi.cli.main",
        "hachi_android"]


def attempt(fn):
    try:
        return fn() or "ok"
    except Exception as exc:  # report, never crash the report
        return f"FAIL: {type(exc).__name__}: {str(exc)[:160]}"


def vec_check() -> str:
    import sqlite_vec

    if not hasattr(sqlite3.Connection, "enable_load_extension"):
        return "FAIL: this Python's sqlite3 has no enable_load_extension"
    c = sqlite3.connect(":memory:")
    c.enable_load_extension(True)
    sqlite_vec.load(c)
    c.enable_load_extension(False)
    version = c.execute("select vec_version()").fetchone()[0]
    c.execute("create virtual table v using vec0(e float[2])")
    c.execute("insert into v(rowid, e) values (1, ?)", (sqlite_vec.serialize_float32([1.0, 0.0]),))
    hit = c.execute("select rowid from v where e match ? and k = 1", (sqlite_vec.serialize_float32([1.0, 0.1]),)).fetchone()
    return f"ok vec_version={version} knn_hit={hit[0] if hit else None}"


def main(out_path: str | None) -> int:
    rep: dict = {"python": platform.python_version(), "machine": platform.machine(), "core": {}, "memory": {}}
    for name in CORE:
        rep["core"][name] = attempt(lambda n=name: importlib.import_module(n) and None)
    rep["memory"]["numpy"] = attempt(lambda: importlib.import_module("numpy").__version__)
    rep["memory"]["onnxruntime"] = attempt(lambda: str(importlib.import_module("onnxruntime").get_available_providers()))
    rep["memory"]["tokenizers"] = attempt(lambda: importlib.import_module("tokenizers").__version__)
    rep["memory"]["sqlite-vec (load+knn)"] = attempt(vec_check)
    rep["memory"]["hachi vector_search_supported()"] = attempt(
        lambda: str(importlib.import_module("hachi.core.memory._vectors").vector_search_supported()))

    core_ok = all(v == "ok" for v in rep["core"].values())
    mem_ok = all(str(v).startswith("ok") or v == "True" or not str(v).startswith("FAIL") for v in rep["memory"].values()) \
        and rep["memory"]["hachi vector_search_supported()"] == "True"
    rep["verdict"] = {"core_usable": core_ok, "vector_memory": mem_ok}

    width = max(len(k) for sec in ("core", "memory") for k in rep[sec]) + 2
    for sec in ("core", "memory"):
        print(f"\n[{sec.upper()}]")
        for k, v in rep[sec].items():
            print(f"  {k:<{width}}{v}")
    print(f"\nVERDICT: core_usable={core_ok}  vector_memory={mem_ok}"
          + ("" if mem_ok else "  (memory falls back to keyword search; see FEATURE-PARITY)"))
    if out_path:
        with open(out_path, "w") as f:
            json.dump(rep, f, indent=2)
    return 0 if core_ok else 1


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1] if len(sys.argv) > 1 else None))
