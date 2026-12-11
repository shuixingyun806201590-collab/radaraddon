#!/usr/bin/env python3
"""Independent trace core tests; no Minecraft launch or production modification."""
from pathlib import Path
import argparse,hashlib,os,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[3]
HERE=Path(__file__).resolve().parent/'trace'
def run(args,env=None):
    p=subprocess.run(args,env=env,encoding='utf-8',capture_output=True)
    if p.returncode:raise RuntimeError(p.stdout+'\n'+p.stderr)
    return p
def main():
    parser=argparse.ArgumentParser();parser.add_argument('--java',default='java');parser.add_argument('--modes',nargs='+',default=['state','disabled','short','aborted','queuefull','failure','overflow','concurrent','prelude','system']);args=parser.parse_args()
    products=[HERE/(name+'.java') for name in ['FlightTraceState','FlightTraceBatch','FlightTrace']]
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in products}
    text=products[-1].read_text(encoding='utf-8')
    for name in ['enter','exit']:
        assert ('public static void '+name+'(int id) {\n        if(!enabled)return;') in text,'Disabled gate must precede clocks and ThreadLocal'
    with tempfile.TemporaryDirectory(prefix='trace-core-review-') as td:
        work=Path(td);classes=work/'classes';classes.mkdir()
        run([args.java,'-Dfile.encoding=UTF-8','-Duser.language=en','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-d',str(classes),*map(str,products),str(ROOT/'build/flight-trace/generated/TraceRoots.java'),str(HERE/'TraceCoreReview.java')])
        if 'writer' in args.modes:
            bytecode=run([args.java,'-m','jdk.jdeps/com.sun.tools.javap.Main','-p','-c','-classpath',str(classes),'flightperf.trace.FlightTrace']).stdout
            assert 'OperatingSystemMXBean.getProcessCpuLoad:' not in bytecode and 'OperatingSystemMXBean.getCpuLoad:' not in bytecode
            assert 'OperatingSystemMXBean.getProcessCpuTime:' in bytecode and 'OperatingSystemMXBean.getFreeMemorySize:' in bytecode
            print('PASS compiled runtime invokes no expensive CPU-load API; cumulative CPU and free memory calls remain',flush=True)
        for mode in args.modes:
            env=os.environ.copy();env['FLIGHT_TRACE']='0' if mode=='disabled' else '1'
            p=run([args.java,'-Dfile.encoding=UTF-8','-Duser.language=en','-ea','-Xverify:all','-cp',str(classes),'flightperf.trace.TraceCoreReview',mode,str(work/mode)],env)
            print(p.stdout.strip(),flush=True)
            if p.stderr:print(p.stderr.strip(),flush=True)
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in products},'Core changed during tests'
    print('PASS core unchanged; deterministic counters plus real isolated writer lifecycle; no game/FPS or full injection claim')
if __name__=='__main__':main()
