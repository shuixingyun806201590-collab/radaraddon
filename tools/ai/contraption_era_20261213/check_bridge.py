#!/usr/bin/env python3
"""Rerun the existing complete weapon bridge/sight regression without overwriting its historical evidence."""
import argparse
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--runtime',type=Path,required=True)
args=parser.parse_args()
with tempfile.TemporaryDirectory(prefix='_era_bridge_',dir=ROOT/'tools/ai') as temporary:
    target=Path(temporary)/'bridge'
    shutil.copytree(ROOT/'tools/ai/turret_weapons_20261213/bridge',target,ignore=shutil.ignore_patterns('build','evidence','__pycache__'))
    result=subprocess.run([sys.executable,str(target/'check.py'),'--runtime',str(args.runtime)])
    output=HERE/'evidence/bridge-current'
    if output.exists():shutil.rmtree(output)
    if (target/'evidence').exists():shutil.copytree(target/'evidence',output)
    raise SystemExit(result.returncode)
