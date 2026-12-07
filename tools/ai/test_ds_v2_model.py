"""Compile and run the production AI workbench V2 kernel."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src" / "main" / "java" / "com" / "yourname" / "radaraddon" / "deadlystrike" / "v2"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.v2.*;
import java.nio.file.*;
import java.util.*;
public class DsV2Harness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  public static void main(String[] args) throws Exception {
    DsMigrationReport fighter = DsLegacyMigration.convert(List.of(), List.of("flag:dsBvr"));
    check(fighter.spec != null && fighter.spec.airframe.fighter(), "BVR migration has fighter controller");
    check(fighter.spec.airframe.maxSpeedMps == 440 && fighter.spec.airframe.cruiseSpeedMps() == 260,
          "new fighter migration uses high-speed envelope");
    DsBrainRuntime fast = new DsBrainRuntime(DsModuleCompiler.compile(fighter.spec).brain);
    DsActionFrame fastCoast = fast.tick(DsSituationSnapshot.cruise(1), (p,s) -> DsExecutionReceipt.accepted(p));
    check(fastCoast.granted.stream().anyMatch(p -> p.speedMps == 260), "runtime no longer clips fighter cruise to 48");
    DsAirframeProfile custom = new DsAirframeProfile(DsAirframeKind.FIXED_WING, 200, 25, "radaraddon:fighter_steer");
    check(custom.cruiseSpeedMps() == 200 && custom.maxSpeedMps == 200, "explicit 200 m/s airframe limit retained");
    DsAirframeProfile slow = new DsAirframeProfile(DsAirframeKind.FIXED_WING, 52, 25, "radaraddon:fighter_steer");
    check(slow.cruiseSpeedMps() == 52 && slow.copy().maxSpeedMps == 52, "saved/custom slow airframe is not silently upgraded");
    DsAirframeProfile rotor = new DsAirframeProfile(DsAirframeKind.ROTORCRAFT, 32, 20, "radaraddon:rotor_steer");
    check(!rotor.fighter() && rotor.cruiseSpeedMps() == 32, "helicopter does not inherit fighter profile");
    DsBrainSpec bomber = DsBrainSpec.bomber();
    check(!bomber.airframe.fighter() && bomber.airframe.cruiseSpeedMps() == 48, "bomber cruise retained");
    double speed = bomber.airframe.maxSpeedMps;
    DsWorkbenchModel desk = new DsWorkbenchModel(bomber);
    DsCompileResult cold = DsModuleCompiler.compile(desk.spec());
    check(cold.ok(), "bomber compiles");
    int[] fires = new int[1];
    DsActionActuator act = (p, s) -> {
      if (p.kind == DsActionKind.NOSE_GUN_BURST) { fires[0]++; return DsExecutionReceipt.fired(p, 1); }
      return DsExecutionReceipt.accepted(p);
    };
    DsBrainRuntime rt = new DsBrainRuntime(cold.brain);
    DsActionFrame coast = rt.tick(DsSituationSnapshot.cruise(1), act);
    check(coast.grants("bomb", DsActionKind.FLIGHT_MANEUVER), "cruise keeps the bombing task");
    check(fires[0] == 0, "cruise does not shoot");
    DsInstallPlan added = desk.addGun(true);
    check(added.created && "gun_attack".equals(added.instanceId), "one install creates the gun");
    DsInstallPlan again = desk.addGun(true);
    check(!again.created && "gun_attack".equals(again.instanceId), "repeat install does not copy");
    check(desk.spec().airframe.maxSpeedMps == speed && "bomb".equals(desk.spec().mainInstanceId), "airframe and main task stay");
    check(desk.spec().instance("bomb").weapon != null, "bomb provider remains");
    DsInstallPlan blocked = new DsWorkbenchModel(DsBrainSpec.bomber()).addGun(false);
    check("NO_NOSE_GUN".equals(blocked.spec.instance("gun_attack").blockedReason), "missing gun is blocked");
    DsBrainRuntime dry = new DsBrainRuntime(DsModuleCompiler.compile(blocked.spec).brain);
    DsTargetRef air = new DsTargetRef("minecraft:overworld", "AIR", "A", 2, true, false);
    DsSituationSnapshot threaten = picture(2, air, false, false, false, true);
    dry.tick(threaten, act);
    check(fires[0] == 0, "blocked gun never fires");
    rt = new DsBrainRuntime(DsModuleCompiler.compile(desk.spec()).brain);
    DsActionFrame defend = rt.tick(picture(3, air, false, false, false, false), act);
    check(defend.grants("gun_attack", DsActionKind.FLIGHT_MANEUVER), "unaligned gun asks to turn");
    check(!defend.grants("bomb", DsActionKind.FLIGHT_MANEUVER), "bomb yields locomotion");
    check("G".equals(rt.state("bomb").targetId) && rt.state("bomb").suspended, "ground target stays while suspended");
    fires[0] = 0;
    DsActionFrame shot = rt.tick(picture(4, air, false, false, false, true), act);
    check(fires[0] == 1 && shot.grants("gun_attack", DsActionKind.NOSE_GUN_BURST), "aligned gun fires once");
    rt.tick(picture(4, air, false, false, false, true), act);
    check(fires[0] == 1, "same tick does not fire again");
    fires[0] = 0;
    rt.tick(picture(5, air, false, false, false, true), act);
    check(fires[0] == 0 && rt.noseCooldown() > 0, "shared cooldown blocks the next shot");
    int salvo = rt.state("bomb").salvoDone;
    DsActionFrame back = rt.tick(DsSituationSnapshot.cruise(6), act);
    check(back.grants("bomb", DsActionKind.FLIGHT_MANEUVER), "threat gone resumes bombing");
    check(rt.state("bomb").salvoDone == salvo, "resume does not repeat a salvo");
    DsActionFrame commit = rt.tick(picture(7, air, true, false, false, true), act);
    check(commit.grants("bomb", DsActionKind.FLIGHT_MANEUVER), "commit keeps the bombing flight");
    check(!commit.grants("gun_attack", DsActionKind.FLIGHT_MANEUVER), "commit does not let the gun turn the nose");
    DsBrainRuntime safe = new DsBrainRuntime(DsModuleCompiler.compile(desk.spec()).brain);
    DsActionFrame interrupt = safe.tick(picture(8, air, true, false, true, false), act);
    check(interrupt.grants("gun_attack", DsActionKind.FLIGHT_MANEUVER), "hard safety can interrupt the drop");
    check(safe.state("bomb").suspended, "interrupted bomb stays suspended");
    desk.undo();
    check(desk.spec().instance("gun_attack") == null, "undo removes the gun");
    desk.redo();
    check(desk.spec().instance("gun_attack") != null, "redo restores one gun");
    DsBrainSpec copied = DsModuleInstaller.copyInstance(desk.spec(), "gun_attack", "gun_2");
    DsBrainRuntime both = new DsBrainRuntime(DsModuleCompiler.compile(copied).brain);
    fires[0] = 0;
    DsActionFrame one = both.tick(picture(9, air, false, false, false, true), act);
    int guns = 0;
    for (DsActionProposal p : one.granted) if (p.kind == DsActionKind.NOSE_GUN_BURST) guns++;
    check(guns == 1 && fires[0] == 1, "two instances share one gun");
    List<DsActionProposal> shuffled = new ArrayList<>();
    shuffled.add(new DsActionProposal("b", "b", DsActionKind.FLIGHT_MANEUVER, "G", List.of("LOCOMOTION"), 40, 1, true, 10));
    shuffled.add(new DsActionProposal("a", "a", DsActionKind.FLIGHT_MANEUVER, "A", List.of("LOCOMOTION"), 60, 0, true, 10));
    Collections.shuffle(shuffled, new Random(1));
    DsActionFrame stable = DsActionArbiter.grant(shuffled);
    check(stable.granted.get(0).instanceId.equals("a") && stable.granted.size() == 1, "arbiter ignores input order");
    DsAiAsset asset = new DsAiAsset(2, new DsAssetRef("radaraddon:bomber_gun", 1), "Bomber", desk.spec(), List.of(), "");
    String text = DsAssetCodec.encode(asset);
    DsAiAsset backAsset = DsAssetCodec.decode(text);
    check(backAsset != null && backAsset.brain.airframe.kind == DsAirframeKind.FIXED_WING, "codec roundtrip");
    check(DsAssetCodec.decode("schema=9\nid=x\nrev=1\n") == null, "future schema rejected");
    String hash = DsAssetCodec.hash(text);
    DsBrainSpec reordered = desk.spec().withInstances(desk.spec().instances, List.of("gun_attack", "bomb"), "bomb");
    String other = DsAssetCodec.encode(new DsAiAsset(2, asset.ref, asset.displayName, reordered, List.of(), ""));
    check(!hash.equals(DsAssetCodec.hash(other)), "arbitration order changes the hash");
    Path dir = Files.createTempDirectory("ds-v2-assets");
    DsAssetRepository repo = new DsAssetRepository(dir);
    DsAssetResult saved = repo.save(asset, 0, "req-1");
    check(saved.ok(), "first save");
    check(repo.save(asset, 0, "req-1").ok(), "same request replays");
    DsAiAsset changed = new DsAiAsset(2, asset.ref, "Other", asset.brain, List.of(), "");
    check("REJECTED".equals(repo.save(changed, 0, "req-1").code), "same request different body rejected");
    check("CONFLICT".equals(repo.save(asset.next(asset.brain), 0, "req-2").code), "stale revision conflicts");
    repo.failNextWrite();
    check("IO".equals(repo.save(asset.next(asset.brain), 1, "req-3").code), "failed write leaves the old asset");
    check(repo.load(asset.ref.assetId).ref.revision == 1, "old revision still loads");
    DsBlueprintService shop = new DsBlueprintService(DsBrainSpec.bomber());
    DsBrainSpec liveBefore = shop.live;
    shop.addGun(true);
    check(shop.live == liveBefore && shop.draft.instance("gun_attack") != null, "draft gun leaves the flying brain alone");
    Path plans = Files.createTempDirectory("ds-v2-plan");
    DsAssetRepository planRepo = new DsAssetRepository(plans);
    DsAssetRef planRef = new DsAssetRef("radaraddon:plan", 1);
    check("PLAN_ONLY".equals(shop.saveFull(planRepo, planRef, "P", new byte[0], "full-empty").code), "missing hull stays a plan");
    byte[] hull = new byte[] {1, 2, 3, 4};
    DsAssetResult full = shop.saveFull(planRepo, planRef, "P", hull, "full-1");
    check(full.ok() && "FULL".equals(full.asset.kind), "hull completes the blueprint");
    int generation = shop.liveGeneration;
    check(shop.apply().ok() && shop.liveGeneration == generation + 1, "apply does not spawn a ship");
    check(!shop.acceptReceipt(generation), "old generation is rejected");
    Path pack = Files.createTempDirectory("ds-v2-pack");
    DsBlueprintService.exportPackage(pack, full.asset, hull);
    DsAiAsset imported = DsBlueprintService.importPackage(pack, new DsAssetRepository(Files.createTempDirectory("ds-v2-empty")), "imp-1");
    check(imported != null && imported.brain.instance("bomb") != null && imported.brain.instance("gun_attack") != null, "empty repo import keeps both");
    check(imported.hullHash.equals(DsBlueprintService.sha(hull)), "import checks the hull");
    DsCompiledBrain queued = DsModuleCompiler.compile(shop.live).brain;
    DsV2Bindings.queue(42L, queued, imported);
    check(DsV2Bindings.get(42L) == null, "queued brain waits for the next tick");
    check(DsV2Bindings.poll(42L) && DsV2Bindings.get(42L) != null, "tick boundary installs the new brain");
    DsV2Bindings.clear();
    DsBrainSpec dup = new DsBrainSpec(bomber.airframe, "bomb", List.of(bomber.instance("bomb"), bomber.instance("bomb")), List.of("bomb"));
    check(!DsModuleCompiler.compile(dup).ok(), "duplicate instance rejected");
    System.out.println("PASS " + n + " ds v2");
  }
  static DsSituationSnapshot picture(long time, DsTargetRef air, boolean commit, boolean release, boolean safety, boolean aligned) {
    DsTargetRef ground = new DsTargetRef("minecraft:overworld", "SURFACE", "G", time, true, false);
    return new DsSituationSnapshot(time, "minecraft:overworld", ground, air, commit, release, safety, aligned, true, -1, 10, 64, 10);
  }
}
'''

def main():
    work = Path(tempfile.mkdtemp(prefix="ds-v2-"))
    java = work / "DsV2Harness.java"
    java.write_text(HARNESS, encoding="utf-8")
    files = list(SRC.glob("*.java")) + list((SRC / "blocks").glob("*.java"))
    files.append(SRC.parents[1] / 'ai/acm/maneuver/FighterCombatEnvelope.java')
    subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(java), *map(str, files)], check=True)
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsV2Harness"], check=True)

if __name__ == "__main__":
    main()
