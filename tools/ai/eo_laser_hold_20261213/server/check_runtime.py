"""Compile the complete production station with world/device/network boundaries; keep old evidence untouched.

The old station fixture is extracted as Python AST up to its compiler invocation. Its
unchanged StationProbe also runs against the modified production runtime. Missing
value types in this selected-source checkout come from baseline/ (GitHub 542704c8).
"""
from pathlib import Path
import ast, hashlib, json, os, subprocess, sys, tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
PKG = ROOT / 'src/main/java/com/yourname/radaraddon/eo'
sys.path.insert(0, str(ROOT / 'tools/ai'))
import test_eo_station as historic


def fixtures():
    tree = ast.parse((ROOT / 'tools/ai/test_eo_station.py').read_text())
    main = next(n for n in tree.body if isinstance(n, ast.FunctionDef) and n.name == 'main')
    body = []
    for node in main.body:
        if isinstance(node, ast.Assign) and isinstance(node.value, ast.Call) and isinstance(node.value.func, ast.Name) and node.value.func.id == 'jdk_tools':
            break
        body.append(node)
    scope = dict(vars(historic))
    exec(compile(ast.Module(body=body, type_ignores=[]), '<historic-fixtures>', 'exec'), scope)
    sources, names = scope['sources'], scope['names']
    base = 'com/yourname/radaraddon/'
    sources['net/minecraft/server/level/ServerLevel.java'] = '''package net.minecraft.server.level;
      public class ServerLevel {
        public static ServerLevel latest;public long time;public ServerLevel(){latest=this;}
        public java.util.Map<java.util.UUID,ServerPlayer> players=new java.util.HashMap<>();
        public long getGameTime(){return time;}public ServerLevel getServer(){return this;}public ServerLevel getPlayerList(){return this;}
        public ServerPlayer getPlayer(java.util.UUID id){return players.get(id);}
        public Dimension dimension(){return new Dimension();}public static class Dimension {
          public net.minecraft.resources.ResourceLocation location(){return new net.minecraft.resources.ResourceLocation("test:world");}}
      }'''
    sources['net/minecraft/server/level/ServerPlayer.java'] = '''package net.minecraft.server.level;
      public class ServerPlayer {
        public final java.util.UUID id=java.util.UUID.randomUUID();public ServerLevel level;
        public ServerPlayer(ServerLevel level){this.level=level;level.players.put(id,this);}
        public java.util.UUID getUUID(){return id;}public ServerLevel serverLevel(){return level;}
        public String lastMessage;public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){lastMessage=c.text;}
      }'''
    key = base+'block/entity/LaserTargetingPodBlockEntity.java'
    s = sources[key].replace('public class LaserTargetingPodBlockEntity {', '''public class LaserTargetingPodBlockEntity {
        public static final double MAX_LASE_RANGE=5000;
        public ServerLevel level=ServerLevel.latest;public UUID user;public boolean removed,canUse=true,reachable=true,followSlew;
        public com.yourname.radaraddon.eo.EoStationRuntime runtime,delegate;public int hookCalls;public boolean consumeHook;
        public ServerLevel getLevel(){return level;}public boolean isRemoved(){return removed;}
        public boolean eoCanUse(ServerPlayer p){return canUse&&p.serverLevel()==level;}
        public boolean eoCanAimAt(Vec3 p){return reachable;}public UUID getUser(){return user;}
        public com.yourname.radaraddon.eo.EoStationRuntime eoLaserDelegate(){return delegate;}
        public boolean eoHandleLaserLink(ServerPlayer p,com.yourname.radaraddon.eo.net.EoIntentPacket packet){hookCalls++;return consumeHook;}
        ''')
    s = s.replace('public void setUser(UUID p){}', 'public boolean setUser(UUID p){user=p;if(p==null&&runtime!=null)runtime.close();return true;}')
    s = s.replace('slewed=d;', 'slewed=d;if(followSlew)look=d;')
    sources[key] = s
    sources[base+'eo/net/EoStatePacket.java'] = '''package com.yourname.radaraddon.eo.net;
      public class EoStatePacket {public boolean fireReady,laserEnabled;public net.minecraft.world.phys.Vec3 laserHold;
        public Object[] args;public EoStatePacket(Object...args){this.args=args;}}'''
    sources[base+'eo/net/EoNetwork.java'] = '''package com.yourname.radaraddon.eo.net;
      public class EoNetwork {public static EoStatePacket last;
        public static void send(net.minecraft.server.level.ServerPlayer p,EoStatePacket s){last=s;}}'''
    key = base+'eo/OpticalVisibilityService.java'
    s = sources[key].replace('public static final double MAX_RANGE=5000;', '''public static final double MAX_RANGE=5000;
        public static boolean unknown,stale,laserBlocked;public static Vec3 acquisitionPoint;
        public static OpticalTargetRef lastObserved;
        public static void reset(){blocked=false;anchorHidden=false;groundAtCentre=false;allGround=false;rackBlocked=false;
          unknown=false;stale=false;laserBlocked=false;acquisitionPoint=null;lastObserved=null;calls=0;}
        ''')
    s = s.replace('l.time,c,1,new OpticalVisibilityResult(blocked?OpticalVisibility.BLOCKED:OpticalVisibility.CLEAR',
        'l.time-(stale?1:0),c,1,new OpticalVisibilityResult(unknown?OpticalVisibility.UNKNOWN:blocked||laserBlocked&&c==OpticalChannel.LASER?OpticalVisibility.BLOCKED:OpticalVisibility.CLEAR')
    s = s.replace('Vec3 n=d.normalize();', '''if(acquisitionPoint!=null){OpticalObservation o1=result(l,target,c);
          return new OpticalObservation(target,acquisitionPoint,new Vec3(9,0,0),o1.tick(),c,o1.quality(),o1.visibility());}
          Vec3 n=d.normalize();''')
    s = s.replace('if(rackBlocked&&o.y<-.5', 'lastObserved=t;if(rackBlocked&&o.y<-.5')
    sources[key] = s
    sources['LaserHoldProbe.java'] = (HERE / 'LaserHoldProbe.java').read_text()
    return sources, names


def main():
    sources, names = fixtures()
    javac = os.environ.get('RADAR_JAVAC', '/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin/javac')
    java = str(Path(javac).with_name('java'))
    production = [PKG/(name+'.java') if (PKG/(name+'.java')).exists() else HERE/'baseline'/(name+'.java') for name in names]
    hashes = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in production}
    for p in (ROOT/'tools/ai/test_eo_station.py',ROOT/'tools/ai/test_eo_environment.py',ROOT/'tools/ai/test_eo_weapons.py',HERE/'check_runtime.py',HERE/'LaserHoldProbe.java'):
        hashes[str(p.relative_to(ROOT))]=hashlib.sha256(p.read_bytes()).hexdigest()
    transcript = []
    with tempfile.TemporaryDirectory(prefix='eo-laser-hold-') as temp:
        work = Path(temp)
        for name, source in sources.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source)
        commands = [[javac,'-encoding','UTF-8','-d',str(work/'out'),*[str(p) for p in production],*[str(p) for p in work.rglob('*.java')]],
                    [java,'-cp',str(work/'out'),'StationProbe'],[java,'-cp',str(work/'out'),'LaserHoldProbe']]
        for command in commands:
            run=subprocess.run(command,capture_output=True,text=True)
            output=run.stdout+run.stderr;print(output,end='');transcript.append(output)
            if run.returncode:
                (HERE/'output.log').write_text(''.join(transcript));raise SystemExit(run.returncode)
    (HERE/'output.log').write_text(''.join(transcript))
    (HERE/'source-sha256.json').write_text(json.dumps(hashes,indent=2)+'\n')


if __name__ == '__main__':main()
