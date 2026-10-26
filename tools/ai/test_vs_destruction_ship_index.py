"""Run production DestructionShipIndex/ShipRayGrid and VsPhysics dimension methods.

Only the two facade methods are extracted verbatim from VsPhysics to avoid loading
unrelated force/teleport APIs; external VS/MC classes are fixtures. This does not
certify a running VS world. The baseline index must fail the same dimension case.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon'


def method(source, signature):
    start = source.index(signature)
    brace = source.index('{', start)
    depth = 0
    for end in range(brace, len(source)):
        depth += (source[end] == '{') - (source[end] == '}')
        if depth == 0:
            return source[start:end + 1]
    raise AssertionError('Unclosed method: ' + signature)


STUBS = {
    'javax/annotation/Nullable.java': 'package javax.annotation; public @interface Nullable {}',
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}''',
    'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public class AABB {public final double minX,minY,minZ,maxX,maxY,maxZ;
public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
public AABB inflate(double k){return new AABB(minX-k,minY-k,minZ-k,maxX+k,maxY+k,maxZ+k);}
public boolean intersects(AABB b){return minX<b.maxX&&maxX>b.minX&&minY<b.maxY&&maxY>b.minY&&minZ<b.maxZ&&maxZ>b.minZ;}}''',
    'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
public class Level {public Object dim; public boolean live=true;public Level(Object s){dim=s;}
public Object getDimensionId(){return dim;}}''',
    'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {public long tick=1;
public ServerLevel(Object s){super(s);}public long getGameTime(){return tick;}}''',
    'com/yourname/radaraddon/vs2/ReflectCache.java': '''package com.yourname.radaraddon.vs2;
public class ReflectCache {public static java.lang.reflect.Method publicMethod(Class<?> c,String name){
try{return c.getMethod(name);}catch(NoSuchMethodException e){return null;}}}''',
    'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;
public class VS2ReflectionHelper {public static Object getLoadedShipById(net.minecraft.world.level.Level l,long id){
return VsPhysics.ships.stream().filter(x->x instanceof VsPhysics.Ship s&&s.id==id).findFirst().orElse(null);}}''',
}

HARNESS = '''package com.yourname.radaraddon.destruction;
import com.yourname.radaraddon.vs2.*;import net.minecraft.world.phys.*;import net.minecraft.server.level.ServerLevel;
public class IndexProbe {
 static int count;static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);count++;}
 static AABB box(double x){return new AABB(x,0,0,x+10,10,10);}
 public static class MissingShip {}
 public static class ThrowingShip {public String getChunkClaimDimension(){throw new IllegalStateException("unavailable");}}
 public static void main(String[]args){
  var level=new ServerLevel("overworld");var area=box(0);
  var own=new VsPhysics.Ship(1,"overworld",area);var other=new VsPhysics.Ship(2,"nether",area);
  VsPhysics.ships.add(own);VsPhysics.ships.add(other);
  var index=new DestructionShipIndex();var found=index.query(level,area);
  check(found.size()==1&&found.get(0)==own,"foreign dimension admitted: got "+found.size());
  check(index.query(level,area).size()==1&&VsPhysics.reads==1,"same tick reuses broadphase");
  check(index.query(level,box(200)).isEmpty(),"unrelated area not selected");
  own.bounds=box(20);
  check(index.query(level,area).isEmpty(),"same tick narrow phase rejects moved-out ship");
  check(index.query(level,box(20)).equals(java.util.List.of(own)),"motion padding still finds moved-in ship");
  own.dim="nether";
  check(index.query(level,box(20)).isEmpty(),"same tick dimension change is revalidated");
  own.dim="overworld";own.bounds=box(300);level.tick++;
  check(index.query(level,box(300)).equals(java.util.List.of(own))&&VsPhysics.reads==2,"next tick rebuilds moved ship");
  own.bounds=null;level.tick++;
  check(index.query(level,box(300)).isEmpty(),"unknown bounds never becomes global candidate");
  own.bounds=area;level.tick++;
  check(index.query(level,area).equals(java.util.List.of(own)),"bounds returning next tick is rediscovered");
  VsPhysics.ships.add(new VsPhysics.Ship(3,null,area));VsPhysics.ships.add(new MissingShip());
  VsPhysics.ships.add(new ThrowingShip());VsPhysics.ships.add(new VsPhysics.Ship(4,99,area));level.tick++;
  check(index.query(level,area).equals(java.util.List.of(own)),"unknown/non-string/missing/throwing claims rejected");
  check(VsPhysics.loadedShipById(level,1)==own,"observer matching loaded ship preserved");
  check(VsPhysics.loadedShipById(level,2)==null,"observer foreign ship rejected");
  check(VsPhysics.loadedShipById(level,3)==null&&VsPhysics.loadedShipById(level,4)==null,"observer unknown identities rejected");
  check(!VsPhysics.isShipInDimension(level,null),"null ship rejected");
  check(!VsPhysics.isShipInDimension(null,own),"null level rejected");
  level.dim=null;level.tick++;
  check(index.query(level,area).isEmpty(),"unknown level dimension rejects candidates");
  level.dim="overworld";level.live=false;level.tick++;
  check(index.query(level,area).isEmpty()&&VsPhysics.loadedShipById(level,1)==null,"fake/nonlive level rejected");
  System.out.println("PASS "+count+" actual-index/grid and extracted-facade assertions");
 }
}'''


def run(index_source):
    vsp = (JAVA / 'vs2/VsPhysics.java').read_text(encoding='utf-8')
    facade = '''package com.yourname.radaraddon.vs2;
import java.lang.reflect.Method;import java.util.*;import javax.annotation.Nullable;
import net.minecraft.world.level.Level;import net.minecraft.world.phys.AABB;
public class VsPhysics {
 public static class Ship {public long id;public Object dim;public AABB bounds;
 public Ship(long id,Object dim,AABB b){this.id=id;this.dim=dim;bounds=b;}public Object getChunkClaimDimension(){return dim;}}
 public static List<Object> ships=new ArrayList<>(); public static int reads;
 public static List<Object> allShips(Level level){reads++;return ships;}
 public static AABB worldBounds(Object ship){return ship instanceof Ship s?s.bounds:null;}
 public static boolean isLiveLevel(Level level){return level!=null&&level.live;}
''' + method(vsp, 'public static boolean isShipInDimension(') + '\n' + method(vsp, 'public static Object loadedShipById(') + '\n}'
    files = dict(STUBS)
    files['com/yourname/radaraddon/vs2/VsPhysics.java'] = facade
    files['com/yourname/radaraddon/vs2/ShipRayGrid.java'] = (JAVA / 'vs2/ShipRayGrid.java').read_text(encoding='utf-8')
    files['com/yourname/radaraddon/destruction/DestructionShipIndex.java'] = index_source
    files['com/yourname/radaraddon/destruction/IndexProbe.java'] = HARNESS
    with tempfile.TemporaryDirectory(prefix='vs-blast-index-') as tmp:
        paths = []
        for name, body in files.items():
            path = Path(tmp) / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding='utf-8')
            paths.append(str(path))
        subprocess.run([shutil.which('javac'), '-encoding', 'UTF-8', '-d', tmp, *paths], check=True, capture_output=True)
        return subprocess.run([shutil.which('java'), '-cp', tmp, 'com.yourname.radaraddon.destruction.IndexProbe'],
                              capture_output=True, text=True, encoding='utf-8', timeout=20)


if __name__ == '__main__':
    result = run((JAVA / 'destruction/DestructionShipIndex.java').read_text(encoding='utf-8'))
    assert result.returncode == 0, result.stdout + result.stderr
    print(result.stdout, end='')
    old = subprocess.run(['git', 'show', '4722ce01:src/main/java/com/yourname/radaraddon/destruction/DestructionShipIndex.java'],
                         cwd=ROOT, capture_output=True, text=True, encoding='utf-8', check=True).stdout
    result = run(old)
    assert result.returncode != 0 and 'foreign dimension admitted: got 2' in result.stderr, result.stdout + result.stderr
    print('Old-code counterexample CONFIRMED: another dimension enters the blast domain.')
