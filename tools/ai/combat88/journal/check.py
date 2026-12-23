"""Run: python tools/ai/combat88/journal/check.py FASTUTIL_JAR [--large].

Uses the campaign's existing loaded-world doubles and real persistence implementations.
The optional larger case populates two journals at the entry counts from the 04:20 trace.
"""
from pathlib import Path
import os
import subprocess
import sys

tests = Path(__file__).resolve().parent
ai = tests.parents[1]
sys.dont_write_bytecode = True
sys.path.insert(0, str(ai))
import test_campaign_state_names as names

fastutil = Path(sys.argv[1]).resolve(strict=True)
os.environ['VILLAGE_TEST_CLASSPATH'] = str(fastutil)
if '--large' in sys.argv[2:]:
    os.environ['COMBAT88_LARGE'] = '1'
custom = names.run(harness=(tests / 'StateNamesCheck.java').read_text(encoding='utf8'))
print(custom.stdout, end='')
if custom.returncode:
    sys.exit(custom.stderr)
subprocess.run([sys.executable, '-B', ai / 'check_journal_load.py', fastutil], check=True)
sys.exit(names.main())
