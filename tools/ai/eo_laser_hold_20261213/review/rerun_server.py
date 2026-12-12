"""Run the unchanged server probes; redirect only their output artifacts into review/.

The author fixture modules and Java assertions remain unchanged. Input reads
(baseline sources and LaserHoldProbe.java) use their original server/ locations.
"""
from pathlib import Path
import importlib.util, sys

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
SERVER = HERE.parent/'server'

class OutputDirectory:
    def __init__(self, source, destination): self.source, self.destination = source, destination
    def __truediv__(self, name):
        if name in ('output.log','source-sha256.json','reachability-output.log','reachability-source-sha256.json'):
            return self.destination/name
        return self.source/name

for name, destination in [('check_runtime','server_runtime'),('check_reachability','reachability')]:
    spec = importlib.util.spec_from_file_location('independent_'+name, SERVER/(name+'.py'))
    probe = importlib.util.module_from_spec(spec);spec.loader.exec_module(probe)
    output = HERE/destination;output.mkdir(parents=True,exist_ok=True)
    probe.HERE = OutputDirectory(SERVER, output)
    probe.main()
