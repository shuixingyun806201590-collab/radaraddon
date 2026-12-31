# Legacy check entry point. The recorded whistles must never be overwritten by a synthesized tone.
from pathlib import Path
import runpy

if __name__ == '__main__':
    runpy.run_path(str(Path(__file__).resolve().parents[2] / 'test_battle_sounds.py'), run_name='__main__')
