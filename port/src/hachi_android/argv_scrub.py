"""Blank this process's original argv block so a launch secret can't be read from /proc/<pid>/cmdline.

Same-uid processes (including agent-run shell commands) can read cmdline; scrubbing narrows that window.
Best effort and Linux/Android only: returns False where unsupported. Python's own sys.argv copy is unaffected.
"""
from __future__ import annotations

import ctypes


def scrub_argv() -> bool:
    try:
        with open("/proc/self/stat", "rb") as f:
            fields = f.read().rsplit(b")", 1)[1].split()
        # proc(5): arg_start is field 48 and arg_end field 49; `fields` starts at field 3.
        arg_start, arg_end = int(fields[45]), int(fields[46])
        if not 0 < arg_start < arg_end:
            return False
        ctypes.memset(arg_start, 0, arg_end - arg_start)
        return True
    except Exception:
        return False


def argv_is_scrubbed() -> bool:
    try:
        with open("/proc/self/cmdline", "rb") as f:
            return f.read().strip(b"\0") == b""
    except OSError:
        return False
