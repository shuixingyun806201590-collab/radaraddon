#!/usr/bin/env python3
"""Actual guard core/lifecycle/casualty logic; real MC geometry, explicit world/TAOV/effect/debris boundaries."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
P = "com/yourname/radaraddon/"


def boundaries():
    spec = importlib.util.spec_from_file_location("creative_base", HERE.parent / "creative_guard_fire_20261213/check.py")
    module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
    original = module.boundaries()
    keep = ("RadarAddonMod.java", "vs2/VsPhysics.java", "world/ExistingBlockEntities.java", "crew/CrewShipScan.java",
            "ai/ground/core/GroundCores.java", "ai/ground/core/GroundCoreRegistry.java", "ai/ground/ifv/GroundIfvCombat.java")
    out = {path: body for path, body in original.items() if not path.startswith(P) or path[len(P):] in keep}

    def put(name, body):
        out[name.replace(".", "/") + ".java"] = "package " + name.rpartition(".")[0] + ";\n" + body

    def change(path, old, new):
        assert old in out[path], (path, old)
        out[path] = out[path].replace(old, new)

    put("net.minecraft.world.level.block.Block", '''public class Block {public final String id;private Block(String v){id=v;}
      private static final java.util.Map<String,Block> ALL=new java.util.HashMap<>();public static Block of(String s){return ALL.computeIfAbsent(s,Block::new);}}''')
    put("net.minecraft.world.level.block.state.BlockState", '''public class BlockState {
      final net.minecraft.world.level.block.Block block;public BlockState(){this("radaraddon:ground_ai_core");}
      public BlockState(String id){block=net.minecraft.world.level.block.Block.of(id);}public net.minecraft.world.level.block.Block getBlock(){return block;}
      public boolean hasProperty(Object p){return true;}public net.minecraft.core.Direction getValue(Object p){return net.minecraft.core.Direction.WEST;}
      public boolean hasBlockEntity(){return !block.id.equals("minecraft:air");}}''')
    put("net.minecraft.core.registries.BuiltInRegistries", '''public class BuiltInRegistries {public static final Registry BLOCK=new Registry();
      public static class Registry {public net.minecraft.resources.ResourceLocation getKey(net.minecraft.world.level.block.Block b){return new net.minecraft.resources.ResourceLocation(b.id);}}}''')
    change("net/minecraft/server/level/ServerLevel.java", "public boolean isLoaded(", '''public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){
      var b=blocks.get(p);return b==null?new net.minecraft.world.level.block.state.BlockState("minecraft:air"):b.getBlockState();}
      public boolean isLoaded(''')
    change(P + "vs2/VsPhysics.java", "public static final class Hull {", "public static final class Hull { public double mass=100;")
    change(P + "vs2/VsPhysics.java", "public class VsPhysics {", '''public class VsPhysics {
      public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 p,boolean partial){return worldPos(s).add(p);}
      ''')
    put("com.yourname.radaraddon.ai.ground.GroundPilots", '''public class GroundPilots {public static int drives,parks;
      public static void coreTick(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction f,String m){drives++;}
      public static void coreBroken(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction f){parks++;}
      public static void coreUnloaded(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){} public static void forget(long id){} }''')
    put("com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat", '''public class GroundGuardCombat {public static int ticks,releases;
      public static boolean supports(String s){return GroundGuardRules.supports(s);}public static void coreRemoved(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){releases++;}
      public static void coreTick(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,String m){ticks++;}public static void forget(long id){}}''')
    put("com.yourname.radaraddon.ai.ground.guards.GroundGuardNativeDeath", '''public class GroundGuardNativeDeath {public static int calls;public static boolean effectBeforeSettlement;
      public static void settle(com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity m){calls++;
      effectBeforeSettlement=com.yourname.radaraddon.bread.procedures.ShellrackexplodeProcedure.starts>0;}}''')
    put("com.yourname.radaraddon.ai.ground.ifv.GroundIfvCombat", '''public class GroundIfvCombat {
      public static void coreRemoved(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){}
      public static void coreTick(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,String m){}public static void forget(long id){}}''')
    put("com.yourname.radaraddon.ai.ground.GroundTacTest", '''public class GroundTacTest {public static boolean forget(long id){return false;}}''')
    put("com.yourname.radaraddon.ai.ground.GroundNavGoto", '''public class GroundNavGoto {public static void stop(long id){}}''')
    for name in ("ai.ground.GroundCrewHits","ai.ground.gun.GroundTurretArmor","ai.ground.gun.GroundGunRegistry","vehicle.wheel.TrackRowWatch","vehicle.wheel.TrackCrushQueue"):
        put("com.yourname.radaraddon."+name, "public class "+name.rsplit(".",1)[-1]+" {public static void forget(long id){}}")
    put("com.yourname.radaraddon.ai.ground.body.GroundTankSpawner", '''public class GroundTankSpawner {public static boolean building;
      public static boolean building(net.minecraft.server.level.ServerLevel l,long id){return building;}}''')
    put("com.yourname.radaraddon.ai.ground.body.GroundTaovTurret", '''public class GroundTaovTurret {public static double inertiaMass(Object s){return ((com.yourname.radaraddon.vs2.VsPhysics.Hull)s).mass;}}''')
    put("com.yourname.radaraddon.arena.TaovAiBridge", '''public class TaovAiBridge {public static boolean pooled;
      public static boolean pooled(long id){return pooled;}}''')
    put("com.yourname.radaraddon.shipyard.ShipYardCaptureGuard", '''public class ShipYardCaptureGuard {public static boolean active;public static boolean isActive(){return active;}}''')
    put("com.yourname.radaraddon.destruction.WeaponDestructionService", '''public class WeaponDestructionService {public static boolean allowed=true;
      public static boolean mayAlterSurface(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return allowed;}}''')
    put("com.yourname.radaraddon.campaign.CampaignBodies", '''public class CampaignBodies {public static boolean discarding,teardown;public static boolean isRetiring(long id){return discarding||teardown;}}''')
    put("com.yourname.radaraddon.campaign.CampaignUnit", '''public class CampaignUnit {public double hp=100;public String blueprint="radaraddon:n90m";public boolean alive(){return hp>0;}}''')
    put("com.yourname.radaraddon.campaign.CampaignSavedData", '''public class CampaignSavedData {public CampaignUnit unit;
      private static final java.util.Map<net.minecraft.server.level.ServerLevel,CampaignSavedData> DATA=new java.util.IdentityHashMap<>();
      public static CampaignSavedData get(net.minecraft.server.level.ServerLevel l){return DATA.computeIfAbsent(l,k->new CampaignSavedData());}
      public CampaignUnit byShip(long id){return unit;}}''')
    put("com.yourname.radaraddon.campaign.CampaignCombat", '''public class CampaignCombat {public static int deaths;
      public static void damage(net.minecraft.server.level.ServerLevel l,CampaignUnit u,double n,java.util.UUID owner){u.hp-=n;deaths++;
      com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties.campaignDeath(l,42);}}''')
    put("com.yourname.radaraddon.munitions.AiCombatMass", '''public class AiCombatMass {public static int sinks,discards;public static double debit,span;
      public static void noteHpSpan(long id,double n){span=n;}public static double effectiveMass(long id,double n){return n-debit;}
      public static void sinkNow(net.minecraft.server.level.ServerLevel l,long id,double n){sinks++;debit=n;}
      public static boolean discardAi(net.minecraft.server.level.ServerLevel l,long id){discards++;return true;}}''')
    put("com.yourname.radaraddon.bread.procedures.ShellrackexplodeProcedure", '''public class ShellrackexplodeProcedure {public static int starts;
      public static net.minecraft.world.phys.Vec3 at;public static void execute(net.minecraft.world.level.Level l,double x,double y,double z){starts++;at=new net.minecraft.world.phys.Vec3(x,y,z);}}''')
    put("com.yourname.radaraddon.ai.ground.debris.GroundTurretBlowoff", '''public class GroundTurretBlowoff {public static int attempts;public static boolean success=true,latched;
      public static boolean detach(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.core.BlockPos pos){attempts++;
      var c=l.blocks.get(net.minecraft.core.BlockPos.ZERO);latched=c!=null&&c.getPersistentData().getBoolean("GuardCatastrophic");return success;}}''')
    put("com.verr1.taov.foundation.data.battles.AIVehicleBlackboard", '''public class AIVehicleBlackboard {public double hpRemain=1;}''')
    put("com.verr1.taov.util.TaovAISpawningUtils", '''public class TaovAISpawningUtils {public static final String AI_INFO="ai";}''')
    put("com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity", '''public class AIManagerBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
      public double hpLeft=1;public final Network network=new Network();public AIManagerBlockEntity(net.minecraft.core.BlockPos p){super(null,p,new net.minecraft.world.level.block.state.BlockState("taov_core:ai_manager"));}
      public long getShipOrGroundID(){return ship;}public java.util.Optional<Network> aiNetwork(){return java.util.Optional.of(network);}
      public static class Network {public final java.util.Map<String,com.verr1.taov.foundation.data.battles.AIVehicleBlackboard> data=new java.util.HashMap<>();
      public Network(){data.put("ai",new com.verr1.taov.foundation.data.battles.AIVehicleBlackboard());}public java.util.Map<String,com.verr1.taov.foundation.data.battles.AIVehicleBlackboard> getAttachedData(){return data;}}}''')
    put("net.minecraftforge.eventbus.api.SubscribeEvent", '''public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}''')
    put("net.minecraftforge.event.entity.ProjectileImpactEvent", '''public class ProjectileImpactEvent {
      public enum ImpactResult {DEFAULT,SKIP_ENTITY,STOP_AT_CURRENT,STOP_AT_CURRENT_NO_DAMAGE}
      public boolean canceled;public ImpactResult result=ImpactResult.DEFAULT;public net.minecraft.world.entity.Entity entity;public net.minecraft.world.phys.HitResult hit;
      public ProjectileImpactEvent(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.HitResult h){entity=e;hit=h;}
      public boolean isCanceled(){return canceled;}public ImpactResult getImpactResult(){return result;}
      public net.minecraft.world.entity.Entity getEntity(){return entity;}public net.minecraft.world.phys.HitResult getRayTraceResult(){return hit;}}''')
    put("net.minecraftforge.event.entity.player.PlayerInteractEvent", '''public class PlayerInteractEvent {public static class LeftClickBlock {
      public enum Action {START,STOP}public Action action=Action.START;public net.minecraft.world.level.Level level;public net.minecraft.core.BlockPos pos;
      public boolean canceled;public net.minecraftforge.eventbus.api.Event.Result use=net.minecraftforge.eventbus.api.Event.Result.DEFAULT;
      public LeftClickBlock(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){level=l;pos=p;}
      public boolean isCanceled(){return canceled;}public net.minecraftforge.eventbus.api.Event.Result getUseBlock(){return use;}
      public Action getAction(){return action;}public net.minecraft.world.level.Level getLevel(){return level;}
      public net.minecraft.core.BlockPos getPos(){return pos;}}}''')
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--baseline-ref", help="Replace only the core wiring with the pinned pre-feature source")
    ap.add_argument("--baseline-reset-ref", help="Replace only the real pool-reset wiring, retaining the new casualty module")
    ap.add_argument("--output", type=Path)
    args = ap.parse_args()
    ref = json.loads((HERE.parent / "ifv8_combat_20261213/evidence/api-command.json").read_text())
    javac = ref[0]; java = str(Path(javac).with_name("java")); cp = ref[ref.index("-cp") + 1]
    names = ["ai/ground/core/GroundCoreBlockEntity.java", "ai/ground/GroundShipReset.java", "ai/ground/guards/GroundGuardRules.java",
             "ai/ground/guards/GroundGuardLife.java", "ai/ground/guards/GroundGuardCasualties.java"]
    report = {"scope": __doc__, "baseline_ref": args.baseline_ref, "baseline_reset_ref": args.baseline_reset_ref, "production_sources": {}}
    with tempfile.TemporaryDirectory(prefix="guard-casualty-") as directory:
        work = Path(directory); src = work / "src"; classes = work / "classes"; classes.mkdir()
        for name, body in boundaries().items():
            target = src / name; target.parent.mkdir(parents=True, exist_ok=True); target.write_text(body)
        for name in names:
            path = "src/main/java/" + P + name
            baseline = args.baseline_ref if name.endswith("GroundCoreBlockEntity.java") else args.baseline_reset_ref if name.endswith("GroundShipReset.java") else None
            body = subprocess.run(["git", "show", baseline + ":" + path], cwd=ROOT, capture_output=True, check=True).stdout if baseline else (ROOT / path).read_bytes()
            report["production_sources"][path] = hashlib.sha256(body).hexdigest()
            target = src / (P + name); target.parent.mkdir(parents=True, exist_ok=True); target.write_bytes(body)
        target = src / (P + "ai/ground/core/GuardCasualtyChecks.java"); target.write_bytes((HERE / "GuardCasualtyChecks.java").read_bytes())
        cmd = [javac, "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes)] + [str(p) for p in src.rglob("*.java")]
        run = subprocess.run(cmd, cwd=ROOT, text=True, capture_output=True)
        report["compile"] = {"exit": run.returncode, "output": run.stdout + run.stderr}; print(report["compile"]["output"], end="")
        result = run
        if not run.returncode:
            result = subprocess.run([java, "-cp", str(classes) + ":" + cp, "com.yourname.radaraddon.ai.ground.core.GuardCasualtyChecks"], cwd=ROOT, text=True, capture_output=True)
            report["behavior"] = {"exit": result.returncode, "output": result.stdout + result.stderr}; print(report["behavior"]["output"], end="")
    output = args.output or HERE / "evidence" / ("baseline-core.json" if args.baseline_ref else "baseline-reset.json" if args.baseline_reset_ref else "result.json")
    output.parent.mkdir(parents=True, exist_ok=True); output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    return result.returncode


if __name__ == "__main__":
    raise SystemExit(main())
