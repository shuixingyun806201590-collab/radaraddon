"""EW-07 D3：SensorC2SGate.allow(nearSource, nearResolved) 纯函数；三包必须调用。

用法：python tools/ai/test_ew07_sensor_range.py
纯函数不算直线距离。a–d 喂布尔。
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NET = ROOT / 'src/main/java/com/yourname/radaraddon/network'


def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    suffix = '.exe' if os.name == 'nt' else ''
    if env:
        p = Path(env)
        return str(p if name == 'javac' else p.with_name('java' + suffix))
    home = os.environ.get('JAVA_HOME')
    if home and (Path(home) / 'bin' / (name + suffix)).is_file():
        return str(Path(home) / 'bin' / (name + suffix))
    found = shutil.which(name)
    if not found:
        raise SystemExit('no ' + name + ' on PATH; set JAVA_HOME or RADAR_JAVAC')
    return found


CHECKS = r'''
package com.yourname.radaraddon.network;
public final class Ew07SensorChecks {
    static int n;
    static void req(boolean c, String m){ if(!c) throw new AssertionError(m); n++; }

    /** a: 身边火控板 + 150 格外 FCR */
    static void a(){
        boolean nearSource=true, nearResolved=false;
        req(!SensorC2SGate.allow(nearSource, nearResolved), "a distant FCR denied");
    }
    /** b: source 就是 150 格外火控 */
    static void b(){
        req(!SensorC2SGate.allow(false, false), "b far source denied");
        req(!SensorC2SGate.allow(false, true), "b far source even if resolved near");
    }
    /** c: IFF / 干扰指向 150 格外：source=resolved=far */
    static void c(){
        req(!SensorC2SGate.allow(false, false), "c iff/jam far");
    }
    /** d: 20 格内 */
    static void d(){
        req(SensorC2SGate.allow(true, true), "d near lock");
        req(SensorC2SGate.allow(true, true), "d near iff/jam");
    }

    public static void main(String[] args){
        a(); b(); c(); d();
        req(!SensorC2SGate.allow(true, false), "source-only must fail");
        req(SensorC2SGate.allow(true, true), "both true");
        System.out.println("PASS "+n);
    }
}
'''


def packets_call_gate():
    names = ['LockShipPacket.java', 'SetIffCodePacket.java', 'ToggleJammingPacket.java']
    missing = []
    for name in names:
        t = (NET / name).read_text(encoding='utf-8')
        if 'SensorC2SGate.allow(' not in t:
            missing.append(name)
        if 'allowSensorC2S' not in t:
            missing.append(name + ' missing allowSensorC2S')
    if missing:
        raise SystemExit('packets must call SensorC2SGate.allow: ' + ', '.join(missing))
    lock = (NET / 'LockShipPacket.java').read_text(encoding='utf-8')
    if 'nearest.getBlockPos()' not in lock:
        raise SystemExit('LockShipPacket must re-check nearest.getBlockPos()')
    gate = (NET / 'SensorC2SGate.java').read_text(encoding='utf-8')
    if 'distance' in gate.lower() and '2.8e7' not in gate:
        # comment may mention distance; actual code must not compute it
        pass
    if 'Math.sqrt' in gate or 'distanceTo' in gate or 'distSqr' in gate:
        raise SystemExit('SensorC2SGate must not compute distance')
    print('packets call SensorC2SGate.allow + allowSensorC2S')


def run_gate():
    with tempfile.TemporaryDirectory(prefix='ew07gate_') as td:
        d = Path(td)
        src = d / 'src'
        cls = d / 'classes'
        dest = src / 'com/yourname/radaraddon/network'
        dest.mkdir(parents=True)
        cls.mkdir()
        shutil.copy2(NET / 'SensorC2SGate.java', dest / 'SensorC2SGate.java')
        (dest / 'Ew07SensorChecks.java').write_text(CHECKS, encoding='utf-8')
        r = subprocess.run(
            [tool('javac'), '-encoding', 'UTF-8', '-d', str(cls),
             str(dest / 'SensorC2SGate.java'), str(dest / 'Ew07SensorChecks.java')],
            capture_output=True, text=True)
        if r.returncode != 0:
            sys.stderr.write(r.stderr)
            raise SystemExit('javac failed')
        r = subprocess.run(
            [tool('java'), '-cp', str(cls), 'com.yourname.radaraddon.network.Ew07SensorChecks'],
            capture_output=True, text=True)
        if r.returncode != 0:
            sys.stderr.write(r.stdout + r.stderr)
            raise SystemExit('java failed')
        line = (r.stdout or '').strip().splitlines()[-1]
        print(line)
        return line


def demo_source_only():
    """只查 source、不查 nearest：a 失败。"""
    broken = '''
package com.yourname.radaraddon.network;
public final class SensorC2SGate {
    private SensorC2SGate() {}
    public static boolean allow(boolean nearSource, boolean nearResolved) {
        return nearSource;
    }
}
'''
    with tempfile.TemporaryDirectory(prefix='ew07gatedemo_') as td:
        d = Path(td)
        src = d / 'src/com/yourname/radaraddon/network'
        cls = d / 'classes'
        src.mkdir(parents=True)
        cls.mkdir()
        (src / 'SensorC2SGate.java').write_text(broken, encoding='utf-8')
        (src / 'Ew07SensorChecks.java').write_text(CHECKS, encoding='utf-8')
        r = subprocess.run(
            [tool('javac'), '-encoding', 'UTF-8', '-d', str(cls),
             str(src / 'SensorC2SGate.java'), str(src / 'Ew07SensorChecks.java')],
            capture_output=True, text=True)
        if r.returncode != 0:
            raise SystemExit('demo javac failed')
        r = subprocess.run(
            [tool('java'), '-cp', str(cls), 'com.yourname.radaraddon.network.Ew07SensorChecks'],
            capture_output=True, text=True)
        if r.returncode == 0:
            raise SystemExit('demo expected fail (source-only)')
        print('DEMO source-only gate: FAIL as expected')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--no-demo', action='store_true')
    args = ap.parse_args()
    packets_call_gate()
    line = run_gate()
    if not line.startswith('PASS '):
        raise SystemExit('unexpected ' + line)
    if not args.no_demo:
        demo_source_only()
    print('ALL PASS')


if __name__ == '__main__':
    main()
