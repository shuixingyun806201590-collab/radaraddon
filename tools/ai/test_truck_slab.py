"""Offline 6-wheel truck on a half block. Blueprint cells approximated by point masses, no live VS collisions."""
from pathlib import Path
import tempfile, struct, subprocess
import test_ground_ai as sim
from truck_blueprint import OUTPUT, read_nbt

def run(baseline=False):
    root=read_nbt(OUTPUT.read_bytes())[1]
    wheels=[]
    blocks=[]
    pts=[]
    for b in root['blocks'][1][1]:
        x,y,z=b['pos'][1][1]
        kind=root['palette'][1][1][b['state'][1]]['Name'][1]
        if kind.endswith(':air'):continue
        blocks.append((z-3,y-1,x-5,1000))
        if kind.endswith(':car_tire_medium'):
            wheels.append((z-3,x-5))
            assert struct.unpack('>d',b['nbt'][1]['WheelAccel'][1])[0]==2
        elif y>=1:
            pts.append((z-3,y-1,x-5))
    assert len(wheels)==6
    def rows(a):return ','.join('{'+','.join(map(str,row))+'}' for row in a)
    with tempfile.TemporaryDirectory() as tmp:
        p=Path(tmp)
        sim.CAR_HULL=p/'IfvWHull.java'
        sim.CAR_HULL.write_text('package com.yourname.radaraddon.ai.ground; public class IfvWHull {'
            +'static final double HEIGHT=6, TIRE_ACCEL=2, STEER_ARM=6;'
            +'static final double[][] BLOCKS={'+rows(blocks)+'},HULL_PTS={'+rows(pts)+'};'
            +'static final int[][] TIRES={'+rows(wheels)+'};}')
        src=sim.BENCH.read_text(encoding='utf8')
        sim.BENCH=p/'GroundBench.java'
        src=src.replace('car ? GroundModel.IFV_W : GroundModel.T72','car ? GroundModel.TRUCK : GroundModel.T72')
        src=src.replace('z < -10.0 ? G0 + 1 : G0','z < -5.5 ? G0 + 0.5 : G0')
        assert 'new Scen("car_step1", (x, z) -> z < -5.5 ? G0 + 0.5' in src
        src=src.replace('c[2], fwdShip, comShip, gameTime)', 'c[2], fwdShip, comShip, gameTime).truckDrive()',1)
        override={}
        if baseline:
            src=src.replace('.truckDrive()', '')
            old=p/'GroundDriver.java'
            old.write_bytes(subprocess.check_output(['git','show','c249ad115:src/main/java/com/yourname/radaraddon/ai/ground/GroundDriver.java']))
            override['ground/GroundDriver']=old
        sim.BENCH.write_text(src,encoding='utf8')
        try:
            out,_=sim.compile_and_run('javac','java',tmp,'car','car_step1',override)
        except subprocess.CalledProcessError as e:
            print(e.stderr[:800])
            raise
        result=sim.parse(out)[0]['car_step1']
        print({k:result[k] for k in ['arrived','time','flip','stuck','attempts','maxPitch','maxV']})
        if baseline:return
        assert result['arrived'] and not result['flip'] and not result['stuck']

if __name__=='__main__':run('--baseline' in __import__('sys').argv)
