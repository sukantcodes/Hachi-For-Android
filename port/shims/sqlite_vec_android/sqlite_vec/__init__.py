"""Android/Termux stand-in for the `sqlite_vec` PyPI module.

PyPI's sqlite-vec has no Android wheel, but the project publishes an official
`loadable-android-aarch64` binary. The install script drops that `vec0.so` next to this file.
Only the two functions upstream Hachi calls are provided (`load`, `serialize_float32`),
with the same behaviour as the real module. Override the binary with HACHI_SQLITE_VEC_PATH.
"""
from __future__ import annotations

import os
import struct
from pathlib import Path

__version__ = "0.1.9"


def loadable_path() -> str:
    """Path of the extension (SQLite appends the platform suffix itself)."""
    return os.environ.get("HACHI_SQLITE_VEC_PATH") or str(Path(__file__).with_name("vec0"))


def load(conn) -> None:
    conn.load_extension(loadable_path())


def serialize_float32(vector) -> bytes:
    return struct.pack(f"{len(vector)}f", *vector)
