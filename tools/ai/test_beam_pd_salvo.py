"""Offline integration of BeamPdAi, BeamPdBlockEntity, both indices and the production CBC type checks.
Minecraft, Forge and optional dependency class hierarchies are fixtures. No game or saved world required.
"""
import ecs2_fixtures as fx
import test_beam_pd as base

RAD = "com.yourname.radaraddon."
CBC = "rbasamoyai.createbigcannons.munitions."
MORE = "com.cainiao1053.cbcmoreshells.munitions."
FORGE = "net.minecraftforge."
ENT = "net.minecraft.world.entity."


def integration():
    t = base.tree()
    del t.files["BeamRun.java"]
    t.real("beampd/BeamPdAi.java")
    t.add(ENT+"EntityType", "public class EntityType<T> {public boolean is(Object tag){return false;}}")
    t.add(ENT+"projectile.AbstractArrow", "public class AbstractArrow extends net.minecraft.world.entity.Entity {}")
    t.add(ENT+"Entity", base.S[ENT+"Entity"].replace("public class Entity {", """public class Entity {
     public EntityType<?> getType(){return new EntityType<>();}
     public net.minecraft.world.phys.Vec3 getDeltaMovement(){return new net.minecraft.world.phys.Vec3(0,0,8);}"""))
    t.add("net.minecraft.core.registries.Registries", "public class Registries {public static final int ENTITY_TYPE=1;}")
    t.add("net.minecraft.tags.TagKey", "public class TagKey<T>{public static <U> TagKey<U> create(int i,Object k){return new TagKey<>();}}")
    t.add("net.minecraft.resources.ResourceLocation", "public record ResourceLocation(String a,String b){}")
    t.add(FORGE+"eventbus.api.EventPriority", "public enum EventPriority {LOWEST}")
    t.add(FORGE+"eventbus.api.SubscribeEvent", "public @interface SubscribeEvent {EventPriority priority() default EventPriority.LOWEST;}")
    t.add(FORGE+"fml.common.Mod", "public @interface Mod {public @interface EventBusSubscriber {String modid();}}")
    for verb in ("Join","Leave"):
        name="Entity"+verb+"LevelEvent"
        t.add(FORGE+"event.entity."+name, "public record "+name+"(net.minecraft.world.level.Level getLevel,net.minecraft.world.entity.Entity getEntity){}")
    t.add(FORGE+"event.level.LevelEvent", "public class LevelEvent {public record Unload(net.minecraft.world.level.Level getLevel){}}")
    t.add(RAD+"RadarAddonMod",'public class RadarAddonMod {public static final String MOD_ID="radaraddon";}')
    t.add(RAD+"munitions.AiCombatMass","public class AiCombatMass {public static boolean isTaovAi(long ship){return ship==41;}}")
    t.add(RAD+"arena.TaovAiBridge","public class TaovAiBridge {public static boolean pooled(long ship){return false;}}")
    t.add(RAD+"campaign.FriendlyArmor","public class FriendlyArmor {public static int armorSide(Object l,long id){return id==41||id==42?1:id==54?-1:0;}}")
    t.add(RAD+"combat.RwrScan","public class RwrScan {public static boolean shouldIndex(Object e){return false;}}")
    t.add(RAD+"cannon.CannonStackPenalty", """import net.minecraft.core.BlockPos;
     public record CannonStackPenalty(Object level,BlockPos blockPosition){
      public static CannonStackPenalty peekPoce(){return null;} public static BlockPos mountPosOf(Object o){return null;}
     }""")
    t.add(RAD+"BreadMissileVsSafety", """public class BreadMissileVsSafety {
     public static final String NBT_LAUNCH_SHIP="launch_ship";
     public static long launchShipId(net.minecraft.world.entity.Entity e){return e.launchShip;}}""")
    t.add(RAD+"combat.LaunchIdentity", """public class LaunchIdentity {
     public static void stampAtLaunch(Object w,Object e){} public static Object ownerPlayer(Object e){return null;}
     public static int stampCode(Object e){return 0;} public static long fromShip(Object e){return 0;}
     public static long hostShip(Object e){return 0;}}""")
    t.add(RAD+"beampd.BeamPdKill", base.S[RAD+"beampd.BeamPdKill"].replace("public class BeamPdKill {",
               "public class BeamPdKill {static boolean isBomb(Object o){return false;}"))
    t.add(CBC+"AbstractCannonProjectile", "public class AbstractCannonProjectile extends net.minecraft.world.entity.Entity {public boolean grounded;public boolean isInGround(){return grounded;}}")
    for pkg, name in ((CBC,"big_cannon.AbstractBigCannonProjectile"),(CBC,"autocannon.AbstractAutocannonProjectile"),
                      (MORE,"dual_cannon.NormalAPShotProjectile"),(MORE,"flak_cannon.AbstractFlakcannonProjectile"),
                      (MORE,"racked_projectile.HEBombProjectile"),(MORE,"big_cannon.CannonTorpedoProjectile"),
                      (MORE,"big_cannon.HECannonRocketProjectile")):
        t.add(pkg+name,"public class "+name.split(".")[-1]+" extends "+CBC+"AbstractCannonProjectile {}")
    src=fx.source("firecontrol/FireControlShellTrace.java")
    start=src.index("public static boolean isCiwsCannonShellType(")
    end=src.index("private static void unindexCiwsShell",start)
    t.add(RAD+"firecontrol.FireControlShellTrace","import "+CBC+"AbstractCannonProjectile;import "+ENT+"Entity;"
          +"class OrdinanceMissileEntity extends Entity{} public class FireControlShellTrace {"+src[start:end]+"}")
    t.add(RAD+"beampd.SalvoRun", HARNESS)
    return t


HARNESS = """
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.*;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.NormalAPShotProjectile;
import com.cainiao1053.cbcmoreshells.munitions.flak_cannon.AbstractFlakcannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.big_cannon.*;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.HEBombProjectile;
public class SalvoRun {
 static final ServerLevel l=new ServerLevel();
 static final BlockPos p=new BlockPos(0,64,0);
 static final BeamPdBlockEntity tower=new BeamPdBlockEntity(p,
      new net.minecraft.world.level.block.state.BlockState().setValue(BeamPdBlock.FACING,Direction.NORTH));
 static void tick(){ l.time++; tower.serverTick(l,p); }
 static Entity add(Entity e,long from){
   e.pos=new Vec3(.5,65.5,-60);e.launchShip=from;
   ActiveMissileIndex.all.add(e);
   BeamPdAi.join(new EntityJoinLevelEvent(l,e));
   return e;
 }
 public static void main(String[] args){
   VsPhysics.hull=41;
   tower.setLevel(l);
   for(int i=0;i<30;i++)tick();
   add(new AbstractBigCannonProjectile(),54);
   add(new AbstractAutocannonProjectile(),54); // also appears in the supplementary list
   add(new NormalAPShotProjectile(),54);
   Entity ally=add(new NormalAPShotProjectile(),42);
   if(ally.data.getInt("RadarArmorSide")!=1)throw new AssertionError("missing launch identity");
   ally.launchShip=0;
   add(new NormalAPShotProjectile(),0);
   add(new CannonTorpedoProjectile(),54);
   add(new HECannonRocketProjectile(),54);
   add(new HEBombProjectile(),54);
   var spent=new AbstractBigCannonProjectile();spent.grounded=true;add(spent,54);
   for(int i=0;i<15;i++)tick();
   if(tower.target()!=null||l.casts!=0)throw new AssertionError("ineligible or repeated rounds counted");
   Entity fourth=add(new AbstractFlakcannonProjectile(),54);
   tick();
   if(tower.target()==null||l.casts!=4||fourth.data.getInt("RadarArmorSide")!=-1)
      throw new AssertionError("mixed CBC and More Shells volley");
   var saved=tower.saveWithoutMetadata();
   if(saved.getLong("PdShellHull")!=41||saved.getLong("PdShellReady")!=l.time+260)throw new AssertionError("clock");
   System.out.println("PASS mixed CBC / CBC More Shells, source, duplicate, unknown, grounded, rocket, bomb, torpedo and clock");
 }
}
"""

if __name__ == "__main__":
    ok, out = fx.compile_run(integration(),RAD+"beampd.SalvoRun")
    print(out[-1700:])
    raise SystemExit(0 if ok else 1)
