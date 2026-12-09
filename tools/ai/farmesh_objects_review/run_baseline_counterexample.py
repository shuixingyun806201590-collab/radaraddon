#!/usr/bin/env python3
"""Prove that the old production shader fails the actual red-roof pixel contract.

Only the legacy absence of the newly added FarObject uniform is tolerated in this
separate baseline run. The production shaders and pixel/color assertions are not
modified. The current candidate still runs the original strict 20-probe tool.
"""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
import run_shader_compile

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ref", default="c57c2044605964261ce9250d631cb0f65562fa44")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="far-objects-baseline-") as tmp:
        old = Path(tmp)
        for name in ("far_mesh.vsh", "far_mesh.fsh", "far_mesh.json"):
            path = "src/main/resources/assets/radaraddon/shaders/core/" + name
            content = subprocess.check_output(["git", "show", args.ref + ":" + path], cwd=ROOT)
            (old / name).write_bytes(content)
            print("BASELINE", args.ref, name, "sha256=" + hashlib.sha256(content).hexdigest())
        run_shader_compile.SHADERS = old
        probe = (HERE / "run_shader_pixels.py").read_text()
        # Both checks are solely for FarObject, which the legacy version did not contain.
        old_checks = ('uniform("FarObject", 0.0, required=True)',
                      'uniform("FarObject", float(object_layer), required=True)')
        for statement in old_checks:
            if probe.count(statement) != 1:
                raise AssertionError("Pixel probe changed; review baseline setup before reusing it")
            probe = probe.replace(statement, statement.replace("required=True", "required=False"))
        scope = {"__name__": "baseline_pixel_counterexample", "__file__": str(HERE / "run_shader_pixels.py")}
        exec(compile(probe, str(HERE / "run_shader_pixels.py"), "exec"), scope)
        try:
            run_shader_compile.main(scope["probes"])
        except AssertionError as failure:
            if "observed roof uses actual red RGB" not in str(failure):
                raise
            print("EXPECTED OLD-BEHAVIOR FAILURE:", failure)
            print("BASELINE_COUNTEREXAMPLE PASS: unmodified old shader fails red roof preservation; current strict shader probes pass separately.")
        else:
            raise AssertionError("Old shader unexpectedly met the new behavior contract")


if __name__ == "__main__":
    main()
