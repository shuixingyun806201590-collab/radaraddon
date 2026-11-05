#!/usr/bin/env python3
"""Compile real pure battery geometry; no Minecraft substitutes or external dependencies.

Use JAVA_HOME or javac/java on PATH. Optional --export-contract writes the exact Java-produced
sample to the shared art contract while preserving the fortification owner's extra fields.
This checks geometry/isolation; actual new-component-only wiring is tested by the runtime harness.
"""
from pathlib import Path
import argparse
import json
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PKG = Path('com/yourname/radaraddon/campaign')
HARNESS = r'''import java.util.*;
import com.yourname.radaraddon.campaign.CampaignBatteryLayout;
import com.yourname.radaraddon.campaign.CampaignVillageLayout;
public class BatteryLayoutHarness {
 static long checks;static double minimum=Double.POSITIVE_INFINITY,maximum;
 static final String[] ROLES={"RADAR","PAC2","PAC3","COMMAND","SUPPLY","CIWS"};
 static final int[] EXTENTS={4,7,7,3,3,3};
 static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static String one(long seed){
  int[][] points=new int[ROLES.length][];StringBuilder key=new StringBuilder();
  for(int i=0;i<ROLES.length;i++){
   points[i]=CampaignBatteryLayout.offset(seed,ROLES[i],0);int[] p=points[i];
   check(Arrays.equals(p,CampaignBatteryLayout.offset(seed,ROLES[i],0)),"stable seed/role");
   check(Math.hypot(p[0],p[1])<=50,"node radius <= 50");
   int q=CampaignBatteryLayout.preferredQuarter(seed,ROLES[i],0);check(q>=0&&q<4,"valid preview heading");
   int[][] forward={{0,-1},{1,0},{0,1},{-1,0}};check(p[0]*forward[q][0]+p[1]*forward[q][1]>0,"preview heading outward");
   key.append(Arrays.toString(p));
  }
  for(int i=0;i<3;i++)for(int j=i+1;j<3;j++){
   double d=Math.hypot(points[i][0]-points[j][0],points[i][1]-points[j][1]);minimum=Math.min(minimum,d);maximum=Math.max(maximum,d);
   check(d>=35&&d<=60,"radar/launcher centres separated 35..60");
  }
  for(int i=0;i<ROLES.length;i++)for(int j=i+1;j<ROLES.length;j++){
   int distance=Math.max(Math.abs(points[i][0]-points[j][0]),Math.abs(points[i][1]-points[j][1]));
   check(distance>EXTENTS[i]+EXTENTS[j]+3,"distinct structures keep clearance incl CIWS");
  }
  int ax=points[1][0]-points[0][0],az=points[1][1]-points[0][1],bx=points[2][0]-points[0][0],bz=points[2][1]-points[0][1];
  check(Math.abs(ax*bz-az*bx)>1000,"primary sites form a broad asymmetric triangle");
  check(Arrays.equals(points[1],CampaignBatteryLayout.offset(seed,"ASM",0)),"first coastal launcher site");
  check(Arrays.equals(points[2],CampaignBatteryLayout.offset(seed,"ASM",1)),"second coastal launcher site");
  check(Arrays.equals(points[1],CampaignBatteryLayout.offset(seed,"ENGINEER",0)),"first engineer site");
  check(Arrays.equals(points[2],CampaignBatteryLayout.offset(seed,"ENGINEER",1)),"second engineer site");
  check(Arrays.equals(points[1],CampaignBatteryLayout.offset(seed,"PAC2",100)),"PAC2 array index does not change role site");
  check(Arrays.equals(points[2],CampaignBatteryLayout.offset(seed,"PAC3",-5)),"PAC3 array index does not change role site");
  return key.toString();
 }
 static void fortifications(){
  for(int extent=0;extent<=9;extent++)for(int pad=0;pad<=10;pad++)for(boolean sensor:new boolean[]{false,true}){
   int r=Math.max(extent+5,pad+4);Set<String> all=new HashSet<>();java.util.List<int[]> cells=CampaignBatteryLayout.fortificationCells(extent,pad,sensor);
   check(!cells.isEmpty(),"fortification exists");
   for(int[] c:cells){check(c.length==4,"cell coordinate/material tuple");check(all.add(c[0]+":"+c[1]+":"+c[2]),"no duplicate cells");check(Math.abs(c[0])<=14&&Math.abs(c[2])<=14,"bounded fortification");check(c[2]>=0,"front firing half-plane stays empty");check(c[1]>=0&&c[1]<=(sensor?1:2),"sensor/launcher wall height");check(c[3]>=0&&c[3]<=1,"material index");check(Math.max(Math.abs(c[0]),Math.abs(c[2]))>=extent+4,"weapon envelope clearance");check(Math.max(Math.abs(c[0]),Math.abs(c[2]))>=pad+3,"weapon pad clearance");check(!(Math.abs(c[0])<=1&&c[2]>=r-1),"rear three-wide service gap");if(c[1]==0)check(c[3]==0,"earth foundation layer");if(sensor)check(Math.abs(c[0])>=r-1&&c[2]<=Math.min(5,r/2),"sensor only short side berms");}
   for(int[] c:cells)if(c[1]>0)check(all.contains(c[0]+":0:"+c[2]),"all walls have a foundation");
   check(all.contains((r-1)+":1:0")&&all.contains((1-r)+":1:0"),"both flanks protected");
   if(!sensor)check(all.contains("3:2:"+(r-1)),"rear wall has protected cap beside service gap");
  }
  for(int bad:new int[]{-1,100,Integer.MAX_VALUE}){boolean failed=false;try{CampaignBatteryLayout.fortificationCells(bad,6,false);}catch(IllegalArgumentException expected){failed=true;}check(failed,"invalid footprint rejected");}
 }
 static void headings(){
  boolean[] all={true,true,true,true};
  check(CampaignBatteryLayout.facing(new double[]{.4,.3,.2,.1},all,2)==3,"terrain minimum beats preferred heading");
  check(CampaignBatteryLayout.facing(new double[]{0,0,0,0},all,3)==3,"preferred wins safe equal terrain");
  check(CampaignBatteryLayout.facing(new double[]{0,0,0,0},all,-1)==2,"legacy south first tie order");
  check(CampaignBatteryLayout.facing(new double[]{0,0,0,0},new boolean[]{true,true,false,true},-1)==1,"legacy east next tie order");
  check(CampaignBatteryLayout.facing(new double[]{.4,.2,.3,0},new boolean[]{true,true,true,false},3)==1,"unknown heading cannot win");
  check(CampaignBatteryLayout.facing(new double[]{0,0,0,0},new boolean[4],0)==2,"all unknown falls back south");
  check(CampaignBatteryLayout.facing(new double[]{.5e-9,0,0,0},all,0)==0,"within epsilon terrain tie");
  check(CampaignBatteryLayout.facing(new double[]{1.1e-9,0,0,0},all,0)==2,"outside epsilon terrain priority");
  check(CampaignBatteryLayout.facing(new double[]{Double.NaN,Double.POSITIVE_INFINITY,0,.1},all,0)==2,"nonfinite score ignored");
 }
 static void fortificationSample(){
  for(String name:new String[]{"launcher","sensor","ciws"}){int extent=name.equals("launcher")?7:name.equals("sensor")?4:3,pad=name.equals("sensor")?8:6;boolean sensor=!name.equals("launcher");System.out.println("SAMPLE,"+name+","+extent+","+pad+","+sensor);for(int[] c:CampaignBatteryLayout.fortificationCells(extent,pad,sensor))System.out.println("CELL,"+c[0]+","+c[1]+","+c[2]+","+c[3]);}
 }
 static void sample(){
  long seed=CampaignVillageLayout.seed(12,0,0,0);System.out.println(seed);
  for(String role:ROLES){int[] p=CampaignBatteryLayout.offset(seed,role,0);System.out.println(role+","+p[0]+","+p[1]+","+CampaignBatteryLayout.preferredQuarter(seed,role,0));}
 }
 public static void main(String[]args){
  if(args.length>0&&args[0].equals("sample")){sample();return;}if(args.length>0&&args[0].equals("fortifications")){fortificationSample();return;}
  Set<String> distinct=new HashSet<>();
  for(int i=0;i<10000;i++){long seed=CampaignVillageLayout.seed(0x7116d2L+i,i%16,i*113-7000,i*-47);String key=one(seed);if(i<1000)distinct.add(key);}
  for(long s:new long[]{0,1,-1,Long.MIN_VALUE,Long.MAX_VALUE})one(s);
  check(distinct.size()>500,"different seeds change individual positions, beyond eight rotations/reflections");
  fortifications();headings();
  boolean unsupported=false;try{CampaignBatteryLayout.offset(0,"UNKNOWN",0);}catch(IllegalArgumentException expected){unsupported=true;}check(unsupported,"unrecognised role fails explicitly");
  System.out.printf(java.util.Locale.ROOT,"PASS %d real geometry checks; 10005 seeds; primary distance %.3f..%.3f; unique samples %d%n",checks,minimum,maximum,distinct.size());
 }
}'''
MUTATIONS = {
    'spacing': ('{-23,-16}', '{23,-16}'),
    'radius': ('{-34,14}', '{-64,14}'),
    'seed_variation': ('long local=mix(seed+0x9e3779b97f4a7c15L*(slot+1));', 'long local=mix(0);'),
    'coastal_pair': ('1+Math.floorMod(index,2)', '1'),
    'fort_clearance': ('Math.max(extent+5,padRadius+4)', 'Math.max(extent+1,padRadius+4)'),
    'front_corridor': ('for(int z=0;z<=r;z++)', 'for(int z=-r;z<=r;z++)'),
    'rear_access': ('z>=r-1&&Math.abs(x)>1', 'z>=r-1'),
    'sensor_height': ('int top=sensor?1:2;', 'int top=2;'),
    'terrain_priority': ('Math.abs(rise[preferredQuarter]-minimum)<=1e-9', 'true'),
    'safe_tie': ('if(preferredQuarter>=0', 'if(false&&preferredQuarter>=0'),
    'unknown_heading': ('if(!Double.isFinite(minimum))return 2;', 'if(!Double.isFinite(minimum))return 0;'),
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--export-contract', type=Path)
    args = parser.parse_args()
    if os.environ.get('JAVA_HOME'):
        jdk = Path(os.environ['JAVA_HOME'])
    elif shutil.which('javac'):
        jdk = Path(shutil.which('javac')).resolve().parents[1]
    else:
        raise SystemExit('需要 JDK 17：设置 JAVA_HOME 或将 javac/java 加入 PATH。')
    source = ROOT/'src/main/java'/PKG/'CampaignBatteryLayout.java'
    production = source.read_text()
    # The geometry has no world/unit access: saved-position preservation is a separate runtime responsibility.
    assert not any(s in production for s in ('CampaignUnit', 'ServerLevel', 'net.minecraft', 'net.minecraftforge')), 'pure geometry must not mutate existing world/units'
    with tempfile.TemporaryDirectory(prefix='battery-layout-') as folder:
        tmp = Path(folder)
        harness = tmp/'BatteryLayoutHarness.java'
        harness.write_text(HARNESS)
        out = tmp/'classes'
        subprocess.run([str(jdk/'bin/javac'), '-proc:none', '-encoding', 'UTF-8', '-d', str(out), str(source), str(ROOT/'src/main/java'/PKG/'CampaignVillageLayout.java'), str(harness)], check=True)
        result = subprocess.run([str(jdk/'bin/java'), '-cp', str(out), 'BatteryLayoutHarness'], text=True, capture_output=True)
        print(result.stdout, end='')
        assert result.returncode == 0, result.stderr
        if args.export_contract:
            rows = subprocess.check_output([str(jdk/'bin/java'), '-cp', str(out), 'BatteryLayoutHarness', 'sample'], text=True).splitlines()
            contract = json.loads(args.export_contract.read_text()) if args.export_contract.exists() else {}
            contract.update({'schema': 1, 'layoutSource': str(source.relative_to(ROOT)), 'API': 'public static int[] offset(long seed, String role, int index)', 'seed': {'expression': 'CampaignVillageLayout.seed(worldSeed,nodeId,nodeX,nodeZ)', 'worldSeed': 12, 'nodeId': 0, 'nodeX': 0, 'nodeZ': 0, 'value': int(rows[0])}, 'sampleOffsets': []})
            for row in rows[1:]:
                role, x, z, quarter = row.split(',')
                contract['sampleOffsets'].append({'role': role, 'index': 0, 'offset': [int(x), 0, int(z)], 'preferredQuarter': int(quarter)})
            samples = {}
            for row in subprocess.check_output([str(jdk/'bin/java'), '-cp', str(out), 'BatteryLayoutHarness', 'fortifications'], text=True).splitlines():
                values = row.split(',')
                if values[0] == 'SAMPLE':
                    name = values[1]
                    samples[name] = {'extent': int(values[2]), 'padRadius': int(values[3]), 'sensor': values[4] == 'true', 'cells': []}
                else:
                    samples[name]['cells'].append(list(map(int, values[1:])))
            contract['facingAPI'] = {'signature': 'public static int facing(double[] rise, boolean[] known, int preferredQuarter)', 'quarterOrder': '0=north, 1=east, 2=south, 3=west', 'rule': 'Minimum finite known terrain score first; preferred only if absolute difference <=1e-9; other ties follow 2,1,0,3; all unknown falls back to south 2.'}
            contract['fortificationCells'] = {'API': 'public static java.util.List<int[]> fortificationCells(int extent, int padRadius, boolean sensor)', 'cellFormat': ['dx', 'dy', 'dz', 'materialIndex'], 'ordering': 'ascending y,z,x; no duplicate cells', 'examples': samples}
            args.export_contract.parent.mkdir(parents=True, exist_ok=True)
            args.export_contract.write_text(json.dumps(contract, ensure_ascii=False, indent=2)+'\n')
            print('PASS Java-produced sample exported:', args.export_contract)
        for case, (before, after) in MUTATIONS.items():
            assert before in production, case
            mutant = tmp/'mutant'/PKG/'CampaignBatteryLayout.java'
            mutant.parent.mkdir(parents=True, exist_ok=True)
            mutant.write_text(production.replace(before, after))
            mout = tmp/('classes-'+case)
            compiled = subprocess.run([str(jdk/'bin/javac'), '-proc:none', '-encoding', 'UTF-8', '-d', str(mout), str(mutant)], text=True, capture_output=True)
            assert compiled.returncode == 0, compiled.stderr
            result = subprocess.run([str(jdk/'bin/java'), '-cp', str(mout)+os.pathsep+str(out), 'BatteryLayoutHarness'], text=True, capture_output=True)
            assert result.returncode != 0 and 'AssertionError' in result.stderr, 'mutation survived: '+case
            print('PASS mutation killed:', case)


if __name__ == '__main__':
    main()
