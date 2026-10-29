"""JH-2: continuous TAOV-law flights, real Java planner parity and JH-1 projectile integration.

--before uses the author revision 4f419889 before the review fixes. lift=24 is an explicit external-force sensitivity case,
NOT a measurement of VS/Create forces. No aircraft state is reset between passes.
"""
from pathlib import Path
import json, math, os, re, shutil, subprocess, sys, tempfile
import test_ga_aim as aim

ROOT = Path(__file__).resolve().parents[2]
BASE = '4f419889'
BEFORE = '--before' in sys.argv
JAVA = shutil.which('java')
JAVAC = shutil.which('javac')
NODE = shutil.which('node')
ENV = {k:v for k,v in os.environ.items() if k != 'JAVA_TOOL_OPTIONS'}
FAIL = []
def check(ok, text):
    print(('PASS ' if ok else 'FAIL ') + text)
    if not ok: FAIL.append(text)
def read(rel, old=False):
    return subprocess.check_output(['git','show',BASE+':'+rel],cwd=ROOT).decode('utf-8') if old else (ROOT/rel).read_text(encoding='utf-8')
def block(text, name):
    return re.search(r'// BEGIN '+name+r'\n(.*?)// END '+name,text,re.S).group(1)

HOOK = r'''
      if(wasPhase!=="DIVE"&&mem.phase==="DIVE") TRACE.push({pass:mem.passes+1,t,h:s.p[1]-ground(s.p[0],s.p[2]),v:len(s.v),pitch:-Math.asin(TAOV.noseOf(s)[1])*180/Math.PI,r:rNow});
      if(wasPhase==="DIVE"&&mem.phase!=="DIVE"&&TRACE.length){
        const pp=picture(t,s,cur,agmT,threat,agmLeft,blk,heavyOn,heavyLeft,jdamOn,bombOn,bombLeft,nukeOn,nukeLeft);
        Object.assign(TRACE.at(-1),{end:c.mode==="FLOOR"?"floor":blk.on?"blocked":rNow<GA.C.PULL_RANGE||pp.agl+Math.min(0,s.v[1])*GA.C.DIVE_LOOK<GA.C.PULL_FLOOR?"pull":"missed",endh:pp.agl,endr:rNow});
      }
      {const pp=picture(t,s,cur,agmT,threat,agmLeft,blk,heavyOn,heavyLeft,jdamOn,bombOn,bombLeft,nukeOn,nukeLeft);
       ROWS.push([k,pp.t,...pp.pos,...pp.vel,...pp.nose,pp.agl,pp.aglAhead,pp.aglNear,...pp.tpos,...pp.tvel,pp.hasAgm?1:0,...pp.apos,pp.agm,c.mode,...c.dir,c.speed,c.fireGun?1:0,c.fireRockets?1:0,mem.passes].join(" "));}
'''
SHOT = r'''SHOTS.push({w:WEAPON,pass:mem.passes+1,t,own:s.p.slice(),vel:s.v.slice(),nose:nose.slice(),tpos:cur.p.slice(),tvel:cur.v.slice(),kind:cur.kind});'''
DRIVER = r'''
const fs=require('fs'), summaries=[];
for(const lift of [0,24]) for(const [name,y,v,kind] of [["ground",1,0,"player"],["moving_player",1,3,"player"],["deck",12,0,"ship"],["moving_deck",12,8,"ship"]]) {
  globalThis.LIFT=lift;globalThis.TRACE=[];globalThis.SHOTS=[];globalThis.ROWS=[];
  GASIM.SCENES.jh2={targets:()=>[{kind,p:[0,y,2500],v:[v,0,0],hits:0}]};
  GASIM.run({scene:"jh2",seconds:1200});
  const id=name+"_"+lift;
  fs.writeFileSync(process.argv[2]+"/"+id+".rows",ROWS.join("\n"));
  summaries.push({id,trace:TRACE.filter(x=>x.end).slice(0,6),shots:SHOTS.filter(x=>x.pass<=6)});
}
console.log(JSON.stringify(summaries));
'''

PARITY = r'''
package com.yourname.radaraddon.ai.tac;
import java.nio.file.*;import java.util.*;
public class Jh2Parity {
 public static void main(String[] args)throws Exception {
  int n=0;for(String file:args){GaMemory m=new GaMemory();for(String l:Files.readAllLines(Path.of(file))){
   String[] a=l.split(" ");int i=1;GaPicture p=new GaPicture();p.t=Double.parseDouble(a[i++]);
   p.pos=v(a,i);i+=3;p.vel=v(a,i);i+=3;p.nose=v(a,i);i+=3;p.agl=d(a,i++);p.aglAhead=d(a,i++);p.aglNear=d(a,i++);
   p.tpos=v(a,i);i+=3;p.tvel=v(a,i);i+=3;p.hasAgm=d(a,i++)>0;p.apos=v(a,i);i+=3;p.agm=(int)d(a,i++);
   p.hasTarget=true;p.cruise=55;p.light=true;p.gun=true;
   GaCommand c=GaPlanner.plan(p,m);String mode=a[i++];TacV dir=v(a,i);i+=3;double speed=d(a,i++);boolean gun=d(a,i++)>0,rocket=d(a,i++)>0;int pass=(int)d(a,i);
   if(!c.mode.name().equals(mode)||c.dir.sub(dir).len()>1e-8||Math.abs(c.speed-speed)>1e-8||c.fireGun!=gun||c.fireRockets!=rocket||m.passes!=pass)
    throw new AssertionError(file+" tick="+a[0]+" Java="+c.mode+" JS="+mode);
   n++;
  }}System.out.println("production planner parity ticks="+n);
 }
 static double d(String[]a,int i){return Double.parseDouble(a[i]);}
 static TacV v(String[]a,int i){return new TacV(d(a,i),d(a,i+1),d(a,i+2));}
}
'''

def run(tmp):
    text=read('tools/ai/tac_viewer.html',BEFORE)
    parts=[block(text,n) for n in ['taov_flight_model','tac_planner','ga_planner','ga_sim']]
    # External force on every physical substep, including the first pass. No round-specific injected degradation.
    parts[0]=parts[0].replace('const a = add(force, [0, -G, 0]);','const a = add(force, [0, -G + globalThis.LIFT, 0]);')
    sim=parts[3].replace('if (nukeOn && tossFrom',HOOK+'\nif (nukeOn && tossFrom',1)
    sim=sim.replace('lastRocket = k; stats.rockets++; side = -side;', 'lastRocket = k; stats.rockets++; side = -side;'+SHOT.replace('WEAPON','"r"'),1)
    sim=sim.replace('if (c.fireGun) stats.gunTime += TICK;', 'if (c.fireGun) {stats.gunTime += TICK;'+SHOT.replace('WEAPON','"g"')+'}',1)
    path=tmp/'loop.js';path.write_text('\n'.join(parts[:3])+sim+DRIVER,encoding='utf-8')
    r=subprocess.run([NODE,str(path),str(tmp)],capture_output=True,text=True,encoding='utf-8',check=True)
    data=json.loads(r.stdout)
    out,err=aim.compile_harness(tmp,True)
    if not out: raise RuntimeError(err)
    # Replay every closed-loop picture through the actual Java planner, not only selected/random poses.
    planner=tmp/'src'/aim.P/'ai/tac/GaPlanner.java'
    if BEFORE: planner.write_text(read('src/main/java/com/yourname/radaraddon/ai/tac/GaPlanner.java',True),encoding='utf-8')
    harness=tmp/'Jh2Parity.java';harness.write_text(PARITY,encoding='utf-8')
    subprocess.run([JAVAC,'-encoding','UTF-8','-cp',str(out),'-d',str(out),str(planner),str(harness)],check=True,capture_output=True)
    r=subprocess.run([JAVA,'-cp',str(out),'com.yourname.radaraddon.ai.tac.Jh2Parity',*[str(tmp/(x['id']+'.rows')) for x in data]],capture_output=True,text=True,env=ENV)
    check(r.returncode==0,'Java/JS every-tick parity: '+(r.stdout.strip() or r.stderr[-600:]))
    # Weapon directions always use the production JH-1 solver; --before is pre-JH2, not pre-JH1.
    scenes=[]
    for x in data:
        for s in x['shots']:
            s.update(seenOld=s['tvel'],seenNew=s['tvel'],heavy=4,kind_w=s['w'],scene=x['id'])
            scenes.append(s)
    rows=aim.prepare(scenes);answers=aim.run_harness(out,rows,tmp)
    bins={}
    for s,j in zip(scenes,answers):
        d=j['newR'] if s['w']=='r' else j['newG']
        if d is None or s['w']=='g' and aim.ang(s['nose'],d)>math.radians(8): continue
        hit=aim.land(s,s['w'],d)
        if hit is not None: bins.setdefault((s['scene'],s['pass'],s['w']),[]).append(hit[0])
    for x in data:
        ok=len(x['trace'])==6
        for t in x['trace']:
            errors=[]
            for w in ['r','g']:
                e=sorted(bins.get((x['id'],t['pass'],w),[]));t[w+'_shots']=len(e);t[w+'_p90']=round(e[min(len(e)-1,int(.9*len(e)))],3) if e else None
                ok=ok and bool(e) and e[min(len(e)-1,int(.9*len(e)))]<8
                errors+=e
            for k in ['t','h','v','pitch','r','endh','endr']: t[k]=round(t[k],2)
        ok = ok and all(max(t[w+'_p90'] if t[w+'_p90'] is not None else 999 for t in x['trace']) <= 2*(x['trace'][0][w+'_p90'] or 0)+1 for w in ['r','g'])
        check(ok,x['id']+' six completed passes, both weapons every pass, p90 strike error <8 blocks')
        print(json.dumps({'case':x['id'],'passes':x['trace']},ensure_ascii=False))
    dest=ROOT/'build/tasklogs'/('jh2-review-before.json' if BEFORE else 'jh2-review-after.json')
    dest.write_text(json.dumps([{k:v for k,v in x.items() if k!='shots'} for x in data],indent=2,ensure_ascii=False),encoding='utf-8')

if __name__=='__main__':
    with tempfile.TemporaryDirectory() as td:
        run(Path(td))
    print('jh2_multipass failures='+str(len(FAIL)))
    sys.exit(bool(FAIL))
