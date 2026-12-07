"""The Termux sqlite_vec shim, exercised with the desktop vec0 binary of the same version (0.1.9)."""
import os, subprocess, sys, textwrap
from pathlib import Path

import pytest

SHIM = Path(__file__).parents[1] / "shims" / "sqlite_vec_android"


def _real_vec0() -> str | None:
    """Locate the PyPI package's binary *without* the shim on the path."""
    code = "import sqlite_vec,sys;print(sqlite_vec.loadable_path())"
    r = subprocess.run([sys.executable, "-c", code], capture_output=True, text=True)
    return r.stdout.strip() if r.returncode == 0 else None


REAL = _real_vec0()
pytestmark = pytest.mark.skipif(REAL is None, reason="desktop sqlite-vec not installed")


def _run(code: str) -> subprocess.CompletedProcess:
    env = dict(os.environ, PYTHONPATH=str(SHIM), HACHI_SQLITE_VEC_PATH=REAL)
    return subprocess.run([sys.executable, "-c", textwrap.dedent(code)], capture_output=True, text=True, env=env)


def test_shim_is_the_module_in_use_and_knn_works():
    r = _run("""
        import sqlite3, sqlite_vec
        assert "sqlite_vec_android" in sqlite_vec.__file__, sqlite_vec.__file__
        c = sqlite3.connect(":memory:"); c.enable_load_extension(True); sqlite_vec.load(c); c.enable_load_extension(False)
        c.execute("create virtual table v using vec0(e float[3])")
        for i, vec in enumerate([[1,0,0],[0,1,0],[0.9,0.1,0]], start=1):
            c.execute("insert into v(rowid, e) values (?, ?)", (i, sqlite_vec.serialize_float32(vec)))
        rows = c.execute("select rowid from v where e match ? and k = 2 order by distance",
                         (sqlite_vec.serialize_float32([1,0,0]),)).fetchall()
        print(rows)
    """)
    assert r.returncode == 0, r.stderr
    assert r.stdout.strip() == "[(1,), (3,)]"


def test_serialize_matches_real_module():
    real = subprocess.run([sys.executable, "-c", "import sqlite_vec;print(sqlite_vec.serialize_float32([0.5,-2.0,3.25]).hex())"],
                          capture_output=True, text=True).stdout.strip()
    shim = _run("import sqlite_vec;print(sqlite_vec.serialize_float32([0.5,-2.0,3.25]).hex())").stdout.strip()
    assert real == shim != ""
