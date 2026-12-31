"""Exercise the production impact, whistle and voice paths with a fixed camera and clock."""
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
CLIENT = "campaign/soldier/client/"


def body(file):
    text = (ROOT / (file + ".java")).read_text(encoding="utf8")
    return re.sub(r"(?m)^(?:package |import |@Mod[.]).*\n|@SubscribeEvent\s*", "", text).replace("public final class", "final class")


STUBS = """
class Vec3 {
    final double x,y,z;
    Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    Vec3 add(Vec3 p){return new Vec3(x+p.x,y+p.y,z+p.z);}
    Vec3 subtract(Vec3 p){return new Vec3(x-p.x,y-p.y,z-p.z);}
    Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}
    double distanceToSqr(Vec3 p){double a=x-p.x,b=y-p.y,c=z-p.z;return a*a+b*b+c*c;}
    double distanceTo(Vec3 p){return Math.sqrt(distanceToSqr(p));}
    Vec3 normalize(){return scale(1/Math.sqrt(x*x+y*y+z*z));}
    Vec3 lerp(Vec3 p,double t){return add(p.subtract(this).scale(t));}
}
record BlockPos(int x){static BlockPos containing(Vec3 p){return new BlockPos((int)Math.floor(p.x));}}
enum BlockTags {LEAVES,FLOWERS,DIRT,SAND,LOGS,PLANKS,SPARK}
class LiquidBlock {}
class FluidTags {static Object WATER;}
record BlockState(SoundType getSoundType, BlockTags tag) {
    boolean is(Object t){return t==tag;}
    boolean isAir(){return getSoundType==null;}
    Object getBlock(){return this;}
    BlockState getFluidState(){return this;}
}
class WorldShipRayClip {
    static boolean hull;
    static WorldShipRayClip clipShips(ClientLevel l,Vec3 a,Vec3 b,long skip){
        if(a.distanceTo(b)>.1)throw new AssertionError();
        return hull?new WorldShipRayClip():null;
    }
    static WorldShipRayClip clipWorldBlock(ClientLevel l,Vec3 a,Vec3 b){return null;}
    boolean isInside(){return false;} Vec3 getLocation(){return null;}
}
enum ParticleTypes {SMOKE,SMALL_FLAME,CRIT,BLOCK}
enum Blocks {STONE; Object defaultBlockState(){return this;}}
record BlockParticleOption(Object type,Object state){}
class LevelEvent {record Unload(ClientLevel getLevel){}}
class ClientPlayerNetworkEvent {class LoggingOut{}}
class TickEvent {
    enum Phase {START,END}
    static class ClientTickEvent {Phase phase=Phase.END;}
}
class Util {static long now; static long getMillis(){return now;}}
class HitSfxClientConfig {
    static float volume=1; static boolean enabled=true;
    static boolean enabled(){return enabled;} static float volume(){return volume;}
}
class RandomSource extends Random {
    static RandomSource create(){return new RandomSource();}
    RandomSource(){super(40);}
}
enum SoundSource {HOSTILE}
class FarFxDepth {static void request(){}}
enum SoundEvent {TRENCH,TRENCH_FAR,BELL,REPORT,BODY,METAL,WOOD,DIRT,LEAF,BOUNCE,NEAR,FAR,ROAR,REPLY,MOVE,ALARM,CHARGE;
    SoundEvent get(){return this;}}
class ModSounds {
    static SoundEvent INFANTRY_SHOT_FAR=SoundEvent.REPORT, INFANTRY_IMPACT_BODY=SoundEvent.BODY,INFANTRY_IMPACT_METAL=SoundEvent.METAL,
        INFANTRY_IMPACT_WOOD=SoundEvent.WOOD,INFANTRY_IMPACT_DIRT=SoundEvent.DIRT,
        INFANTRY_IMPACT_FOLIAGE=SoundEvent.LEAF,INFANTRY_RICOCHET_HARD=SoundEvent.BOUNCE,
        ASSAULT_WHISTLE=SoundEvent.NEAR,ASSAULT_WHISTLE_FAR=SoundEvent.FAR,INFANTRY_CHARGE_ROAR=SoundEvent.ROAR,
        ASSAULT_WHISTLE_TRENCH=SoundEvent.TRENCH,ASSAULT_WHISTLE_TRENCH_FAR=SoundEvent.TRENCH_FAR,TRENCH_CHARGE_BELL=SoundEvent.BELL;
}
class SoundEvents {
    static SoundEvent PILLAGER_AMBIENT=SoundEvent.REPLY,VINDICATOR_AMBIENT=SoundEvent.MOVE,
        VINDICATOR_CELEBRATE=SoundEvent.ALARM,PILLAGER_CELEBRATE=SoundEvent.CHARGE;
}
record SimpleSoundInstance(SoundEvent id,SoundSource source,float volume,float pitch,RandomSource rnd,double x,double y,double z){}
class RadarAudioClient {
    static boolean enabled=true;
    static List<Integer> delays=new ArrayList<>();
    static List<SimpleSoundInstance> pcm=new ArrayList<>(),fallback=new ArrayList<>();
    static boolean play(SimpleSoundInstance s,int delay,boolean pass){
        if(delay<0||pass)throw new AssertionError();
        if(enabled){pcm.add(s);delays.add(delay);}
        return enabled;
    }
}
class ClientLevel {
    boolean loaded=true; int reads,particles;
    BlockPos cell; BlockState state;
    List<SimpleSoundInstance> voices=new ArrayList<>();
    boolean isLoaded(BlockPos p){return loaded;}
    BlockState getBlockState(BlockPos p){if(!loaded)throw new AssertionError();reads++;cell=p;return state;}
    void addParticle(Object t,double...xyz){particles++;}
    void playLocalSound(double x,double y,double z,SoundEvent s,SoundSource src,float v,float p,boolean delay){
        voices.add(new SimpleSoundInstance(s,src,v,p,null,x,y,z));
    }
}
class Minecraft {
    static final Minecraft mc=new Minecraft();
    final Minecraft gameRenderer=this;
    ClientLevel level=new ClientLevel(); boolean paused;
    Vec3 eye=new Vec3(0,0,0);
    static Minecraft getInstance(){return mc;}
    Minecraft getMainCamera(){return this;} Vec3 getPosition(){return eye;}
    Minecraft getSoundManager(){return this;} boolean isPaused(){return paused;}
    void play(SimpleSoundInstance s){playDelayed(s,0);}
    void playDelayed(SimpleSoundInstance s,int delay){RadarAudioClient.fallback.add(s);RadarAudioClient.delays.add(delay);}
}
"""

TEST = """
class Check extends RadarAudioClient implements Flags {
    static int count;
    static Minecraft mc=Minecraft.getInstance();
    static ClientLevel l=mc.level;
    static Vec3 origin=new Vec3(0,0,0), near=new Vec3(36,0,0);
    static void check(boolean ok){if(!ok)throw new AssertionError("check "+count);count++;}
    static SimpleSoundInstance last(){return pcm.get(pcm.size()-1);}
    static void ticks(int ticks){
        while(ticks-->0){Util.now+=50;BattleEffects.tick(new TickEvent.ClientTickEvent());}
    }
    static void dust(int flags,double x){BattleEffects.accept(new SiegeFxPacket(DUST,flags,origin,new Vec3(x,0,0),5));}
    static void whistle(Vec3 at){BattleEffects.accept(new SiegeFxPacket(WHISTLE,0,at,at,3));}
    static void route(SoundType type,BlockTags tag,SoundEvent expected){
        int before=pcm.size();
        l.state=new BlockState(type,tag);
        dust(WALL,2.985);
        check(pcm.size()==before+1&&last().id()==expected&&last().x()==2.985&&l.cell.x()==3);
        ticks(1);
    }
    static void budget(){
        HitSfxClientConfig.enabled=false;dust(WALL,2);HitSfxClientConfig.enabled=true;
        HitSfxClientConfig.volume=0;dust(WALL,2);HitSfxClientConfig.volume=1;
        dust(0,2);dust(WALL,48.001);dust(HIT,-48.001);
        check(pcm.isEmpty()&&l.reads==0);
        dust(HIT|WALL,48);check(last().id()==SoundEvent.BODY&&l.reads==0);
        l.state=new BlockState(SoundType.GRAVEL,null);
        dust(WALL,4);dust(WALL,4);dust(WALL,4);
        check(pcm.size()==3&&l.reads==2&&l.particles==20);
        ticks(1);pcm.clear();
        BattleEffects.accept(new SiegeFxPacket(SHOT,HIT,origin,near,2));
        ticks(2);check(pcm.isEmpty());
        dust(WALL,3);dust(WALL,3);dust(WALL,3);
        int n=l.particles;
        ticks(1);check(pcm.size()==3&&l.particles==n+1);
        enabled=false;dust(HIT,3);
        check(fallback.size()==1&&fallback.get(0).id()==SoundEvent.BODY&&pcm.size()==3);
        enabled=true;ticks(1);
        var late=new BattleEffect(new SiegeFxPacket(SHOT,0,origin,near,6));
        late.age=10; check(!late.expired());
        double t=late.progress(.5f); check(t>0&&t<1&&late.expired());
        var stale=new BattleEffect(late.cue);stale.age=stale.duration+11;
        check(stale.expired());
        int reports=pcm.size();
        for(int x:new int[]{32,512,120,190,200,220})
            BattleEffects.accept(new SiegeFxPacket(SHOT,0,new Vec3(x,0,0),origin,4));
        check(pcm.size()==reports+2 && last().id()==SoundEvent.REPORT && last().x()==190);
        ticks(1);
        BattleEffects.accept(new SiegeFxPacket(SHOT,0,new Vec3(380,0,0),origin,6));
        check(pcm.size()==reports+3 && last().x()==380);
        ticks(8);
    }
    static void materials(){
        route(SoundType.GRASS,BlockTags.DIRT,SoundEvent.DIRT);
        route(SoundType.GRASS,BlockTags.LEAVES,SoundEvent.LEAF);
        route(SoundType.VINE,null,SoundEvent.LEAF);
        route(SoundType.GRAVEL,null,SoundEvent.DIRT);
        route(SoundType.WOOD,null,SoundEvent.WOOD);
        route(SoundType.STONE,BlockTags.LOGS,SoundEvent.WOOD);
        route(SoundType.STONE,BlockTags.PLANKS,SoundEvent.WOOD);
        route(null,null,SoundEvent.DIRT);
        for(SoundType type:new SoundType[]{SoundType.METAL,SoundType.STONE,null}){
            l.loaded=type!=null;WorldShipRayClip.hull=!l.loaded;
            l.state=new BlockState(type,null);
            int start=pcm.size(),bounces=0;
            float min=2,max=0;
            for(int i=0;i<900;i++){
                dust(WALL,-2.985);
                if(last().id()==SoundEvent.BOUNCE)bounces++;
                else if(last().id()!=SoundEvent.METAL)throw new AssertionError();
                min=Math.min(min,last().pitch());max=Math.max(max,last().pitch());
                if(i%3==2)ticks(1);
            }
            check(pcm.size()==start+900&&bounces>250&&bounces<350);
            check(min>=.94f&&max<=1.08f&&min<.95f&&max>1.07f);
        }
        l.loaded=true;WorldShipRayClip.hull=false;
    }
    static void calls(){
        pcm.clear();
        whistle(new Vec3(0,81,36));check(last().id()==SoundEvent.NEAR);
        whistle(new Vec3(0,0,80.001));check(last().id()==SoundEvent.FAR);
        ticks(10);check(pcm.size()==2);
        whistle(new Vec3(0,0,80));whistle(near);
        mc.paused=true;ticks(30);mc.paused=false;
        ticks(9);check(pcm.size()==4);
        ticks(1);check(last().id()==SoundEvent.ROAR&&last().z()==80&&pcm.size()==5);
        ticks(289);whistle(near);ticks(1);whistle(new Vec3(36.001,0,0));
        ticks(9);check(pcm.size()==7&&last().id()==SoundEvent.FAR);
        ticks(1);check(last().id()==SoundEvent.ROAR&&last().x()==36.001&&pcm.size()==8);
        ticks(290);whistle(near);Util.now--;ticks(10);check(last().id()==SoundEvent.NEAR);
        whistle(near);mc.eye=new Vec3(36,80.01,0);ticks(10);mc.eye=origin;
        ticks(20);check(last().id()==SoundEvent.NEAR);
        whistle(near);BattleEffects.unload(new LevelEvent.Unload(l));ticks(10);check(last().id()==SoundEvent.NEAR);
        whistle(near);BattleEffects.disconnect(null);ticks(10);check(last().id()==SoundEvent.NEAR);
        whistle(near);mc.level=l=new ClientLevel();ticks(10);check(last().id()==SoundEvent.NEAR);
        whistle(near);ticks(10);check(last().id()==SoundEvent.ROAR);
        BattleEffects.disconnect(null);whistle(near);ticks(10);check(last().id()==SoundEvent.ROAR);
        int n=pcm.size();
        SoundEvent[] voices={SoundEvent.REPLY,SoundEvent.MOVE,SoundEvent.ALARM,SoundEvent.CHARGE};
        for(int i=0;i<voices.length;i++){
            BattleEffects.accept(new SiegeFxPacket(VOICE,i+1,near,origin,11));
            var s=l.voices.get(i);
            check(s.id()==voices[i]&&s.x()==36&&s.volume()==(i>=2?.87f:.51f)
                &&s.pitch()==(i>=2?1.13f:.97f)+11*.009f);
        }
        ticks(12);check(pcm.size()==n&&l.voices.size()==4);
    }
    static void trench(){
        var budget=new BattleBudget();
        check(budget.allow(20,WHISTLE,0)&&budget.trench(21));
        check(!budget.trench(320)&&!budget.allow(320,WHISTLE,0));
        check(budget.trench(321));
        var front=new Vec3(8,263,30);var back=new Vec3(8,263,48);
        var sizes=new HashSet<Integer>();var gaps=new HashSet<Integer>();
        for(int seed=-64;seed<=64;seed++){
            BattleEffects.disconnect(null);mc.eye=new Vec3(8,263,10);
            pcm.clear();delays.clear();fallback.clear();
            var packet=new SiegeFxPacket(WHISTLE,0,front,back,seed*0x9e3779b9);
            BattleEffects.accept(packet);
            int n=pcm.size()-2;
            check(n>=2&&n<=4&&delays.get(0)==0);sizes.add(n);
            var coordinates=new HashSet<String>();
            for(int i=0;i<n;i++){
                var s=pcm.get(i);
                check(s.id()==SoundEvent.TRENCH&&s.volume()>.51&&s.z()==30&&s.y()==263);
                check(coordinates.add(s.x()+","+s.z()));
                if(i>0){int gap=delays.get(i)-delays.get(i-1);check(gap>=8&&gap<=20);gaps.add(gap);}
            }
            var bell=pcm.get(n);
            check(bell.id()==SoundEvent.BELL&&delays.get(n)==4&&bell.z()==48&&bell.x()!=front.x);
            check(coordinates.add(bell.x()+","+bell.z()));
            check(last().id()==SoundEvent.ROAR&&delays.get(n+1)==10);
            ticks(299);BattleEffects.accept(packet);check(pcm.size()==n+2);
            ticks(1);BattleEffects.accept(packet);check(pcm.size()==2*(n+2));
            var original=List.copyOf(pcm.subList(0,n+2));var timing=List.copyOf(delays.subList(0,n+2));
            check(original.equals(pcm.subList(n+2,pcm.size())));
            BattleEffects.disconnect(null);enabled=false;delays.clear();
            BattleEffects.accept(packet);check(original.equals(fallback)&&timing.equals(delays));enabled=true;
        }
        check(sizes.size()==3&&gaps.size()==13);
        BattleEffects.disconnect(null);mc.eye=new Vec3(8,263,-190);pcm.clear();
        BattleEffects.accept(new SiegeFxPacket(WHISTLE,0,front,back,9));
        check(pcm.stream().filter(x->x.id()==SoundEvent.TRENCH_FAR&&x.volume()>.34).count()>=2);
        check(pcm.stream().noneMatch(x->x.id()==SoundEvent.ROAR)&&last().id()==SoundEvent.BELL);
        BattleEffects.disconnect(null);mc.eye=new Vec3(8,263,-308);pcm.clear();
        BattleEffects.accept(new SiegeFxPacket(WHISTLE,0,front,back,9));check(pcm.isEmpty());
        BattleEffects.disconnect(null);mc.eye=origin;
    }
    public static void main(String[] args){
        budget();materials();calls();trench();Projectile.verify();
        System.out.println("PASS "+count+" infantry impact, budget, voice and charge checks");
    }
}
"""


def delegated():
    hooks = [body("mixin/Mixin" + n) for n in ("ProjectileImpactSnapshot", "InfantryImpactSound")]
    assert '"m_6532_"' in hooks[0] and 'method = "playHitSound"' in hooks[1] and "targets = SoldierMusket.ROUND_TYPE" in hooks[1]
    contact = body("campaign/soldier/SiegeAtmosphere").split("public static void contact(")[1].split("static void call(")[0]
    return """
record Key(String getNamespace,String getPath){Key getLocation(){return this;}}
class BuiltInRegistries {static BuiltInRegistries ENTITY_TYPE=new BuiltInRegistries(); Key getKey(Key key){return key;}}
class Level {boolean isClientSide(){return !(this instanceof ServerLevel);}} class ServerLevel extends Level {}
class Owner {Key id;Key getType(){return id;}} class SoldierBody extends Owner {int kind(){return 1;}}
class SoldierKind {static int LMG=1;} class SoldierMusket {static String ROUND_TYPE=Projectile.class.getName();}
class ImpactSnapshots {static void fromProjectile(Projectile p,HitResult h){throw new AssertionError();}}
class CallbackInfo {boolean canceled;void cancel(){canceled=true;}}
class LivingEntity {}
record EntityHitResult(HitResult.Type getType,Vec3 getLocation,Object getEntity) implements HitResult {}
interface HitResult {enum Type{BLOCK,ENTITY,MISS} Type getType();Vec3 getLocation();}
class VsPhysics {static boolean isLiveLevel(Level l){return true;}}
class ShipyardBand {static boolean maybeShipyardBlock(int x,int z){return false;}}
class BlastWorldPoint {static Vec3 worldOrNull(Level l,Vec3 at){return null;}}
class SiegeAtmosphere implements Flags {
    static List<SiegeFxPacket> sent=new ArrayList<>();static SiegeAtmosphere state(Level l){return new SiegeAtmosphere();}
    void send(Level l,int t,int f,Vec3 a,Vec3 b,int range){sent.add(new SiegeFxPacket(t,f,a,b,1));}
    static void contact(""" + contact.replace("net.minecraft.world.entity.", "") + """
}
record Projectile(Level level,Owner getOwner) implements Flags {
    Vec3 getDeltaMovement(){return new Vec3(0,0,8);}
    boolean muted(String id){var ci=new CallbackInfo();radaraddon$infantryImpact(new Key("",id),Check.origin,ci);return ci.canceled;}
    static void verify(){
        var s=new SoldierBody();var p=new Projectile(new ServerLevel(),s);var c=new Projectile(new Level(),s);
        var hit=new EntityHitResult(HitResult.Type.ENTITY,new Vec3(7,3,2),new LivingEntity());var sent=SiegeAtmosphere.sent;
        c.radaraddon$impactSnapshot(hit,null);new Projectile(p.level,new Owner()).radaraddon$impactSnapshot(hit,null);
        p.radaraddon$impactSnapshot(new EntityHitResult(HitResult.Type.MISS,Check.origin,null),null);Check.check(sent.isEmpty());
        p.radaraddon$impactSnapshot(hit,null);p.radaraddon$impactSnapshot(new EntityHitResult(HitResult.Type.BLOCK,Check.near,null),null);
        Check.check(sent.size()==2&&sent.get(0).type()==DUST&&sent.get(0).detail()==(HIT|MG)&&sent.get(0).to()==hit.getLocation());
        Check.check(sent.get(0).from().z==1&&sent.get(1).detail()==(WALL|MG)&&sent.get(1).to()==Check.near);
        int n=Check.pcm.size();
        BattleEffects.accept(new SiegeFxPacket(SHOT,DELEGATED|HIT,Check.origin,Check.near,3));
        Check.ticks(3);Check.check(Check.pcm.size()==n);
        BattleEffects.accept(sent.get(0));Check.check(Check.pcm.size()==n+1&&Check.last().id()==SoundEvent.BODY&&Check.last().x()==7);
        for(String id:List.of("siege_soldier","friendly_soldier")){
            s.id=new Key("radaraddon",id);Check.check(c.muted("block")&&!c.muted("bullet_water_hit")&&!p.muted("block"));
        }
        s.id=new Key("other","siege_soldier");Check.check(!c.muted("block")&&!new Projectile(c.level,null).muted("block"));
        s.id=new Key("minecraft","player");Check.check(!c.muted("block"));
    }
""" + "\n".join(h[h.index("private void radaraddon$"):h.rindex("}")].replace("SoundEvent sound", "Key sound") for h in hooks) + "}"


def run():
    packet = body("network/SiegeFxPacket")
    flags = re.findall(r"public static final int .*?;", packet)
    voice = re.search(r"public static final int VOICE_REPLY.*?;", body("campaign/soldier/SoldierShout")).group()
    effects = body(CLIENT + "BattleEffects").split("private static void puff(")[0]
    effects = re.sub(r"(?m)^.*ImmediateMeshGuard.*\n", "", effects)
    effects = re.sub(r"(private static void bed\(.*?\{).*?(?=private static void shot)", r"\1}\n", effects, flags=re.S)
    effects = effects.replace("com.yourname.radaraddon.vs2.", "").replace("class BattleEffects {", "class BattleEffects implements Flags {")
    tracer = body(CLIENT + "BattleEffect").replace("class BattleEffect {", "class BattleEffect implements Flags {")
    probe = body("sfx/hit/HitSfxProbe").split("public static HitSfxMaterial material(BlockState state)")[1]
    probe = probe.replace("net.minecraft.world.level.block.", "")
    sounds = sorted(set(re.findall(r"SoundType\.(\w+)", probe)) | {"STONE"})
    rules = body("sfx/hit/HitSfxRules").split("public static HitSfxKind kind")[0]
    rules = rules[:rules.index("public static String armorEvent")] + rules[rules.index("public static final double SPEED_OF_SOUND_BPT"):]
    src = "\n".join([
        "import java.util.*;", STUBS, "interface Flags {" + "".join(flags) + "}",
        "record SiegeFxPacket(int type,int detail,Vec3 from,Vec3 to,int seed) implements Flags {}",
        "class SoldierShout {" + voice + "}", "enum SoundType {" + ",".join(sounds) + "}",
        body("sfx/hit/HitSfxMaterial").replace("public enum", "enum"), rules + "}",
        "class HitSfxProbe {static BlockTags CBC_SPARK=BlockTags.SPARK; static HitSfxMaterial material(BlockState state)" + probe,
        body("campaign/soldier/BattleBudget").replace("class BattleBudget {","class BattleBudget implements Flags {"),
        body("munitions/WeaponSolids"), body(CLIENT + "TrenchSignal"), body(CLIENT + "InfantryAudio"), tracer, effects,
        "private static void puff(Vec3 a,double rise,float gray,float scale,int life){}}", TEST, delegated(),
    ])
    with TemporaryDirectory() as tmp:
        (Path(tmp) / "Check.java").write_text(src, encoding="utf8")
        subprocess.run(["javac", "-J-Xmx128m", "-encoding", "UTF-8", "Check.java"], cwd=tmp, check=True)
        subprocess.run(["java", "-Xmx64m", "Check"], cwd=tmp, check=True)


if __name__ == "__main__":
    run()
