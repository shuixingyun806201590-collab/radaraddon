"""Execute production napalm impact and sphere emission; Minecraft boundaries are receipt stubs."""
from pathlib import Path
import re, subprocess, tempfile
from test_kg_bay_runtime import method
ROOT=Path(__file__).resolve().parents[2]

def source(body):
    # Shorten names only; keep actual production branches and calls.
    return re.sub(r'(?:com\.yourname\.radaraddon|net\.minecraft)(?:\.[a-z][A-Za-z0-9_]*)*\.([A-Z][A-Za-z0-9_]*)',r'\1',body)

BASE=r'''
import java.util.*;
public class NapalmProbe {
 static int checks,heFx,track,spheres,fields,water,damage,fires,particles;static double selectedScale;
 static List<double[]> emissions=new ArrayList<>();static List<String> sounds=new ArrayList<>();
 static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static class Vec3{double x,y,z;Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}
 static class AABB{AABB(Vec3 a,Vec3 b){}AABB inflate(double r){return this;}}
 interface LevelAccessor{List<Entity> getEntitiesOfClass(Class<Entity> c,AABB b,java.util.function.Predicate<Entity> p);}
 static class Level implements LevelAccessor{boolean isClientSide(){return false;}public List<Entity> getEntitiesOfClass(Class<Entity> c,AABB b,java.util.function.Predicate<Entity> p){return List.of();}
  void playSound(Object a,BlockPos b,Object sound,Object cat,float vol,float pitch){sounds.add(sound.toString());}
  void playLocalSound(double x,double y,double z,Object sound,Object cat,float vol,float pitch,boolean d){}
 }
 static class ServerLevel extends Level{RandomSource random=new RandomSource();boolean loaded=true,noGrief;
  BlockState getBlockState(BlockPos p){return new BlockState();}void setBlock(BlockPos p,BlockState state,int flags){fires++;}}
 static class Entity{boolean wet,dead,foreign,safe,terminal;Level world;Entity(Level l){world=l;}boolean isInWater(){return wet;}Level level(){return world;}void discard(){dead=true;}
  void setSecondsOnFire(int i){}double distanceToSqr(Vec3 c){return 0;}Optional<Capability> getCapability(Object key,Object side){return Optional.empty();}}
 static class Player extends Entity{Player(Level l){super(l);}} static class ServerPlayer extends Player{ServerPlayer(Level l){super(l);}}
 static class Capability{boolean camera_shake;int camera_shake_time;void syncPlayerVariables(Entity e){}}
 static class MianbaosModernwarfareModVariables{static Object PLAYER_VARIABLES_CAPABILITY=new Object();}
 static class KgFireBombtansheEntity extends Entity{int kg;KgFireBombtansheEntity(Level l,int k){super(l);kg=k;}KgFireBombtansheEntity kind(){return this;}double effectScale(){return Math.cbrt(kg/500.0);}}
 static class VsPhysics{static boolean isLiveLevel(ServerLevel l){return true;}}
 static class WeaponFxGate{static boolean skipForeign(Entity e){return e.foreign;}}
 static class BombDropSafe{static boolean blockDetonation(Entity e){return e.safe;}}
 static class TerminalDiag{static void declined(Entity e,String s,double x,double y,double z){}}
 static class FireBombScorch{static Vec3 snapDown(ServerLevel l,Vec3 p,long ship){return p;}}
 static class BreadMissileVsSafety{static long launchShipId(Entity e){return -1;}}
 static class WeaponDestruction{static boolean beginTerminal(Entity e,Vec3 p,float v){if(e.terminal)return false;e.terminal=true;return true;}}
 static class WeaponEntityBlast{static void apply(ServerLevel l,Entity e,Vec3 p,float v){damage++;}}
 static class WeaponSpectacle{static void from(LevelAccessor l,double x,double y,double z,Entity e){heFx++;}}
 static class FcrStrikeTracker{static void notifyImpact(Entity e,Vec3 p){track++;}}
 static class BreadBoomSounds{static void heavyBomb(LevelAccessor l,double x,double y,double z){sounds.add("near3");sounds.add("far4");}}
 static class SoundSource{static Object NEUTRAL=new Object();}
 static class Holder{String id;Holder(String i){id=i;}String get(){return id;}}
 static class MianbaosModernwarfareModSounds{static Holder EXPLODE_FAR_SOUND5=new Holder("far5");}
 static class AiCombatMass{static void onBurst(LevelAccessor l,double x,double y,double z,float power,Entity e){}}
 static class BreadSpreadFields{
  static void waterBurst(ServerLevel l,double x,double y,double z){water++;}
  static void igniteSphere(ServerLevel l,double x,double y,double z,double scale){spheres++;selectedScale=scale;NapalmProbe.igniteSphere(l,x,y,z,scale);}
  static void startNapalm(ServerLevel l,double x,double y,double z,double scale){fields++;}}
 static class BlockPos{static BlockPos containing(double x,double y,double z){return new BlockPos();}}
 static class BlockState{boolean isAir(){return true;}boolean canSurvive(ServerLevel l,BlockPos p){return true;}}
 static class Block{BlockState defaultBlockState(){return new BlockState();}}static class Blocks{static Block FIRE=new Block();}
 static class FireSpreadHandler{static boolean chunkReady(ServerLevel l,BlockPos p){return l.loaded;}}
 static class MiluNoGrief{static boolean taggedNear(ServerLevel l,Vec3 p){return l.noGrief;}}
 static class WeaponDestructionService{static boolean mayAlterSurface(ServerLevel l,BlockPos p){return true;}}
 static class RandomSource extends Random{static RandomSource create(){return new RandomSource();}public int nextInt(int b){return b/2;}}
 static class Mth{static double nextDouble(RandomSource r,double lo,double hi){return (lo+hi)/2;}}
 static class SimpleParticleType{}static class ParticleHolder{SimpleParticleType get(){return new SimpleParticleType();}}
 static class MianbaosModernwarfareModParticleTypes{static ParticleHolder EXPLOSIONLARGE=new ParticleHolder();}
 static boolean farCoord(double x,double z){return Math.abs(x)>8e6||Math.abs(z)>8e6;}
 static void puff(ServerLevel l,SimpleParticleType p,double x,double y,double z,double vx,double vy,double vz,float speed,int count){particles++;emissions.add(new double[]{x,y,z,vx,vy,vz});ok(speed==.1f&&count==0,"bread directed particle packet");}
 METHODS
 public static void main(String[]a){var l=new ServerLevel();
  for(int kg:new int[]{250,500,1000}){var e=new KgFireBombtansheEntity(l,kg);int before=particles;
   execute(l,0,0,0,e);ok(e.dead,"parent consumed");ok(heFx==0,"napalm must not emit generic HE spectacle");ok(track==spheres,"impact tracking retained");
   ok(particles-before==515,"complete bread sphere not bottom-only prefix");ok(selectedScale==Math.cbrt(kg/500.0),"tier scale");
   double min=emissions.stream().skip(before).mapToDouble(p->p[1]).min().orElseThrow(),max=emissions.stream().skip(before).mapToDouble(p->p[1]).max().orElseThrow();
   ok(Math.abs(min+5*selectedScale)<1e-8&&Math.abs(max-5*selectedScale)<1e-8,"both upper/lower hemisphere emitted");
   execute(l,0,0,0,e);ok(particles-before==515,"terminal once");
  }
  ok(fields==3&&sounds.size()==9&&damage==3,"spread/three original audio layers/damage retained");
  int parityStart=particles;execute(l,0,0,0,new Entity(l));int tierStart=particles;execute(l,0,0,0,new KgFireBombtansheEntity(l,500));
  ok(tierStart-parityStart==515&&particles-tierStart==515,"original fire rack and 500 tier emit same count");
  for(int i=0;i<515;i++)ok(Arrays.equals(emissions.get(parityStart+i),emissions.get(tierStart+i)),"original and 500 tier particle positions/velocities match");
  int before=particles;var wet=new Entity(l);wet.wet=true;execute(l,0,0,0,wet);ok(water==1&&particles==before&&fields==5,"wet hit emits only water");
  var safe=new Entity(l);safe.safe=true;execute(l,0,0,0,safe);ok(!safe.dead&&particles==before,"drop safety retained");
  l.noGrief=true;int oldFires=fires;igniteSphere(l,0,0,0,1);ok(fires==oldFires&&particles==before+515,"no-grief keeps visuals without block fire");
  l.loaded=false;before=particles;igniteSphere(l,0,0,0,1);ok(particles==before,"unloaded columns skipped");
  System.out.println("PASS "+checks+" napalm production impact/emission assertions");
 }
}
'''
def run(old=False, old_sphere=False):
    entry=method('bread/procedures/FireBombexplodeProcedure.java','public static void execute(')
    sphere=method('munitions/BreadSpreadFields.java','public static void igniteSphere(ServerLevel sl, double x, double y, double z, double scale)')
    if old:
        text=subprocess.check_output(['git','show','c1a658624:src/main/java/com/yourname/radaraddon/bread/procedures/FireBombexplodeProcedure.java'],cwd=ROOT,encoding='utf-8')
        entry=text[text.index('public static void execute('):text.rfind('}')]
    if old_sphere:
        text=subprocess.check_output(['git','show','c1a658624:src/main/java/com/yourname/radaraddon/munitions/BreadSpreadFields.java'],cwd=ROOT,encoding='utf-8')
        start=text.index('public static void igniteSphere(ServerLevel sl, double x, double y, double z, double scale)')
        end=text.index('public static void gasBurst',start)
        sphere=text[start:end]
    with tempfile.TemporaryDirectory(prefix='napalm-fx-') as tmp:
        p=Path(tmp)/'NapalmProbe.java';p.write_text(BASE.replace('METHODS',source(entry+'\n'+sphere)),encoding='utf-8')
        built=subprocess.run(['javac','-encoding','UTF-8','-d',tmp,str(p)],capture_output=True,text=True,encoding='utf-8');assert built.returncode==0,built.stderr
        return subprocess.run(['java','-cp',tmp,'NapalmProbe'],capture_output=True,text=True,encoding='utf-8')
def visibility():
    body=method('munitions/BreadSpreadFields.java','private static void puff(')
    harness=r"""import java.util.*;public class PuffProbe{
     static final double SEE=128;static int sends;
     static class SimpleParticleType{}static class Holder{SimpleParticleType t=new SimpleParticleType();SimpleParticleType get(){return t;}}
     static class MianbaosModernwarfareModParticleTypes{static Holder EXPLOSIONLARGE=new Holder();}
     record Vec3(double x,double y,double z){}record ServerPlayer(double range){double distanceToSqr(Vec3 v){return range*range;}}
     static class ServerLevel{List<ServerPlayer> players(){return List.of(new ServerPlayer(100),new ServerPlayer(300),new ServerPlayer(512),new ServerPlayer(513));}
      void sendParticles(ServerPlayer p,SimpleParticleType t,boolean force,double x,double y,double z,int n,double a,double b,double c,float speed){if(!force)throw new AssertionError();sends++;}}
     METHOD
     public static void main(String[]a){ServerLevel l=new ServerLevel();puff(l,MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get(),0,0,0,0,0,0,.1f,0);
      if(sends!=3)throw new AssertionError("napalm force range");sends=0;puff(l,new SimpleParticleType(),0,0,0,0,0,0,.1f,0);
      if(sends!=1)throw new AssertionError("other particles range unchanged");System.out.println("PASS production napalm packet range 512 / other 128");}}
    """.replace('METHOD',body)
    with tempfile.TemporaryDirectory(prefix='napalm-range-') as tmp:
        p=Path(tmp)/'PuffProbe.java';p.write_text(harness,encoding='utf-8')
        subprocess.run(['javac','-encoding','UTF-8','-d',tmp,str(p)],check=True)
        subprocess.run(['java','-cp',tmp,'PuffProbe'],check=True)

if __name__=='__main__':
    r=run();assert r.returncode==0,r.stdout+r.stderr;print(r.stdout,end='')
    r=run(True);assert r.returncode!=0 and 'napalm must not emit generic HE spectacle' in r.stderr,r.stdout+r.stderr;print('CONFIRMED old napalm entry adds generic HE effect')

    r=run(old_sphere=True);assert r.returncode!=0 and 'complete bread sphere' in r.stderr,r.stdout+r.stderr;print('CONFIRMED old emitter loses upper hemisphere')

    visibility()
