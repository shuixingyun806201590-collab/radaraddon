#!/usr/bin/env python3
"""Replay the unchanged real MC/Forge API check with evidence in this new task folder."""
import importlib.util
from pathlib import Path

HERE = Path(__file__).resolve().parent
SOURCE = HERE.parent / "creative_guard_fire_20261213/compile_api.py"

if __name__ == "__main__":
    spec = importlib.util.spec_from_file_location("guard_retarget_target_api", SOURCE)
    validation = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(validation)
    # Both folders have the same tools/ai parent. Production ROOT and BASE remain
    # the original module's actual repo paths; only the evidence directory changes.
    validation.HERE = HERE
    validation.main()
