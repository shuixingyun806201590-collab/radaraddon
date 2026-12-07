"""Migration, transfer, package fork, editor acknowledgements, and the ten schematics."""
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
import java.util.zip.*;
import java.io.*;
public class DsFinishHarness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  public static void main(String[] args) throws Exception {
    for (var kinds : List.of(List.of("FIRE_CLOSE"), List.of("FIRE_GUN"), List.of("CFG_SPEED", "FIRE_CLOSE"),
            List.of("FIRE_FAR", "FIRE_CLOSE", "FIRE_GUN"), List.of("NOT_A_NODE"))) {
        DsMigrationReport report = DsLegacyMigration.convert(kinds, List.of("flag:nose"));
        check("LEGACY".equals(report.code) && report.spec == null, "node kinds cannot preserve graph control flow");
    }
    DsMigrationReport racks = DsLegacyMigration.convert(List.of(), List.of("block:radaraddon:bvr_air_brain", "block:radaraddon:far_missile_1rack"));
    check("AMBIGUOUS".equals(racks.code) && racks.spec == null, "racks do not choose FOX2 or FOX3");
    Path schematics = Path.of(args[0]);
    Map<String, String> codes = new LinkedHashMap<>();
    Map<String, String> modules = new LinkedHashMap<>();
    for (String name : List.of("default-il-28AGM.nbt", "default-il-28bomb.nbt", "default-krwqm.nbt",
        "default-noxes-FOX2.nbt", "default-noxes-FOX3.nbt", "default-noxes.nbt", "default-noxes2.nbt",
        "default-rseji-AGM.nbt", "default-rseji.nbt", "default-xgetl.nbt")) {
      DsMigrationReport report = DsLegacyMigration.convert(List.of(), DsNbtTokens.read(Files.readAllBytes(schematics.resolve(name))));
      codes.put(name, report.code);
      modules.put(name, report.spec == null ? "" : String.join(",", report.spec.arbitrationOrder));
    }
    check("MIGRATED".equals(codes.get("default-il-28AGM.nbt")) && modules.get("default-il-28AGM.nbt").contains("agm"), "il-28 AGM flag now has an executor");
    check("MIGRATED".equals(codes.get("default-il-28bomb.nbt")) && !modules.get("default-il-28bomb.nbt").contains("agm"), "il-28 bomb flag");
    check("AMBIGUOUS".equals(codes.get("default-krwqm.nbt")), "krwqm has no saved program");
    check(codes.get("default-noxes-FOX2.nbt").equals(codes.get("default-noxes-FOX3.nbt"))
        && codes.get("default-noxes.nbt").equals("AMBIGUOUS") && codes.get("default-noxes2.nbt").equals("AMBIGUOUS"), "noxes names do not choose a missile");
    check("MIGRATED".equals(codes.get("default-rseji-AGM.nbt")) && codes.get("default-rseji-AGM.nbt").equals(codes.get("default-rseji.nbt"))
        && modules.get("default-rseji-AGM.nbt").equals(modules.get("default-rseji.nbt"))
        && modules.get("default-rseji.nbt").contains("heli_gun"), "both rseji hulls use the same heli executor");
    check("LEGACY".equals(codes.get("default-xgetl.nbt")), "xgetl stays a ship");
    byte[] hull = new byte[] {1, 2, 3, 4};
    DsAiAsset asset = new DsAiAsset(2, new DsAssetRef("radaraddon:one", 1), "one", DsBrainSpec.bomber(), List.of(), "", "FULL", DsBlueprintService.sha(hull));
    byte[] zip = DsAiPackage.write(asset, hull);
    Path root = Files.createTempDirectory("ds-finish");
    DsForkLedger forks = new DsForkLedger(root.resolve("forks.properties"));
    DsAssetResult first = DsAiPackage.read(new DsAssetRepository(root.resolve("repo")), forks, "actor", "world", zip, "req-1", false);
    DsAssetResult second = DsAiPackage.read(new DsAssetRepository(root.resolve("repo")), new DsForkLedger(root.resolve("forks.properties")), "actor", "world", zip, "req-2", false);
    DsAssetResult copy = DsAiPackage.read(new DsAssetRepository(root.resolve("repo")), forks, "actor", "world", zip, "req-3", true);
    check(first.ok() && second.ok() && first.asset.ref.assetId.equals(second.asset.ref.assetId), "same package imports once");
    check(copy.ok() && !copy.asset.ref.assetId.equals(first.asset.ref.assetId), "explicit copy gets a new id");
    check(DsAiPackage.read(new DsAssetRepository(Files.createTempDirectory("ds-bad")), null, "actor", "world", new byte[] {1, 2, 3, 4}, "req-b", false).asset == null, "damaged zip is refused");
    ByteArrayOutputStream slip = new ByteArrayOutputStream();
    try (ZipOutputStream zipOut = new ZipOutputStream(slip)) {
      zipOut.putNextEntry(new ZipEntry("../manifest.txt"));
      zipOut.write("nope".getBytes(java.nio.charset.StandardCharsets.UTF_8));
      zipOut.closeEntry();
    }
    check(DsAiPackage.read(new DsAssetRepository(Files.createTempDirectory("ds-slip")), null, "actor", "world", slip.toByteArray(), "req-s", false).asset == null, "path escape refused");
    byte[] body = "hello-transfer".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    String hash = DsBlueprintService.sha(body);
    DsAssetTransfer transfer = new DsAssetTransfer();
    check("OK".equals(transfer.begin("a", "t1", body.length, 2, hash, 1)), "begin");
    check("OK".equals(transfer.begin("b", "t1", body.length, 2, hash, 1)), "other actor isolated");
    byte[] left = Arrays.copyOf(body, 5);
    byte[] right = Arrays.copyOfRange(body, 5, body.length);
    check("OK".equals(transfer.chunk("a", "t1", 0, left)), "chunk");
    check("OK".equals(transfer.chunk("a", "t1", 0, left)), "same chunk replays");
    check("REJECTED".equals(transfer.chunk("a", "t1", 0, new byte[] {9, 9, 9, 9, 9})), "different chunk rejected");
    transfer.begin("a", "t2", body.length, 2, hash, 1);
    transfer.chunk("a", "t2", 1, right);
    transfer.chunk("a", "t2", 0, left);
    check("OK".equals(transfer.end("a", "t2", hash)) && Arrays.equals(body, transfer.take("a", "t2")), "out of order chunks reassemble");
    check("REJECTED".equals(transfer.begin("a", "big", DsAssetLimits.MAX_BYTES + 1, 1, hash, 1)), "oversize rejected before storage");
    for (int i = 0; i < 6; i++) {
      String id = "success" + i;
      check("OK".equals(transfer.begin("uploader", id, body.length, 1, hash, 2)), "completed uploads release quota " + i);
      transfer.chunk("uploader", id, 0, body);
      transfer.end("uploader", id, hash);
      transfer.take("uploader", id);
    }
    check("REJECTED".equals(transfer.begin("bad\0actor", "t", 1, 1, hash, 2)), "delimiter in identity refused");
    transfer.begin("budget", "t", 1, 1, hash, 2);
    check("REJECTED".equals(transfer.chunk("budget", "t", 0, body)), "declared byte budget enforced during upload");
    DsAssetResult retryCopy = DsAiPackage.read(new DsAssetRepository(root.resolve("repo")), forks, "actor", "world", zip, "req-3", true);
    check(retryCopy.ok() && retryCopy.asset.ref.revision == copy.asset.ref.revision, "copy request replays original revision");
    DsAssetResult conflict = DsAiPackage.read(new DsAssetRepository(root.resolve("repo")), forks, "actor", "world", zip, "req-3", false);
    check("REJECTED".equals(conflict.code), "same request cannot change copy mode");
    DsAssetResult other = DsAiPackage.read(new DsAssetRepository(root.resolve("repo")), forks, "other", "world", zip, "req-1", false);
    check(other.ok() && !other.asset.ref.assetId.equals(first.asset.ref.assetId), "imports belong to actor namespace");
    transfer.clear();
    for (int i = 0; i < 32; i++) check("OK".equals(transfer.begin("actor"+i,"t",1,1,hash,0)), "global session slot "+i);
    check("REJECTED".equals(transfer.begin("overflow","t",1,1,hash,0)), "global quota enforced");
    transfer.expire(201);
    check("OK".equals(transfer.begin("overflow","t",1,1,hash,201)), "expired sessions release global quota");
    transfer.disconnect("overflow");
    check("REJECTED".equals(transfer.chunk("overflow","t",0,new byte[]{1})), "disconnect discards partial upload");
    transfer.clear();
    transfer.begin("a","done",body.length,1,hash,1);transfer.chunk("a","done",0,body);transfer.end("a","done",hash);
    transfer.expire(202);
    check(transfer.take("a","done")==null, "unconsumed completed body expires too");
    var repo = new DsAssetRepository(root.resolve("repo"));
    var newer = new DsAiAsset(2,new DsAssetRef(first.asset.ref.assetId,2),"new name",first.asset.brain,
            first.asset.dependencies,"",first.asset.kind,first.asset.hullHash);
    check(repo.save(newer,1,"edit-import").ok(), "later edit of import");
    var original = DsAiPackage.read(repo,null,"actor","world",zip,"req-later",false);
    check(original.ok() && original.asset.ref.revision==1, "reimport returns immutable original rather than latest edit");
    check(DsAiPackage.replayImport(repo,"actor","world","req-1",DsBlueprintService.sha(zip)).ok(), "duplicate END reads durable receipt after body release");
    check("REJECTED".equals(DsAiPackage.replayImport(repo,"actor","world","req-1",hash).code), "duplicate END cannot change hash");
    var invalidRepo = new DsAssetRepository(Files.createTempDirectory("invalid-hull"));
    check(!DsAiPackage.read(invalidRepo,null,"a","world",zip,"r",false,h -> false).ok()
            && invalidRepo.list().isEmpty(), "world hull validation fails before publishing asset");
    DsEditorDocument doc = new DsEditorDocument(DsBrainSpec.bomber());
    check(doc.addGun(true).created && "DIRTY".equals(doc.phase), "install dirties the draft");
    String save = doc.beginSave("r1");
    check("SAVING".equals(doc.phase) && !doc.addGun(true).created, "save blocks a second edit");
    doc.ack("old", "OK");
    check("SAVING".equals(doc.phase), "old acknowledgement is ignored");
    doc.ack(save, "OK");
    check("CLEAN".equals(doc.phase) && doc.spec().instance("gun_attack") != null, "matching acknowledgement clears dirty");
    List<String> preview = DsLogicPreview.run(doc.spec(), DsSituationSnapshot.cruise(3));
    check("逻辑预演".equals(preview.get(0)) && preview.size() > 1, "preview uses the scheduler");
    DsStagingGate.hold(7L);
    check(DsStagingGate.blocks(7L) && !DsStagingGate.blocks(8L), "staging holds one ship");
    DsStagingGate.release(7L);
    check(!DsStagingGate.blocks(7L), "ready releases the ship");
    DsStagingGate.clear();
    List<DsLegacyNode> graph = List.of(
        new DsLegacyNode(0, "START", 1, -1, 0),
        new DsLegacyNode(1, "CFG_SPEED", 2, -1, 999),
        new DsLegacyNode(2, "IF_TARGET", 3, 4, 0),
        new DsLegacyNode(3, "FIRE_CLOSE", -1, -1, 5),
        new DsLegacyNode(4, "HOLD", -1, -1, 0));
    DsMigrationReport migrated = DsLegacyMigration.convertNodes(graph, List.of());
    check("MIGRATED".equals(migrated.code) && migrated.spec != null && migrated.spec.airframe.maxSpeedMps == 48,
            "stateful graph keeps the bomber envelope");
    DsBrainRuntime migratedRuntime = new DsBrainRuntime(DsModuleCompiler.compile(migrated.spec).brain);
    var firstDrop = migratedRuntime.tick(DsSituationSnapshot.cruise(0), (proposal, unused) -> DsExecutionReceipt.accepted(proposal));
    check(firstDrop.granted.size() == 1 && firstDrop.granted.get(0).kind == DsActionKind.BOMB_RELEASE, "saved graph drops once");
    String runtimeText = migratedRuntime.saveState();
    DsBrainRuntime restored = new DsBrainRuntime(DsModuleCompiler.compile(migrated.spec).brain);
    restored.restoreState(runtimeText);
    var secondDrop = restored.tick(DsSituationSnapshot.cruise(1), (proposal, unused) -> DsExecutionReceipt.accepted(proposal));
    check(secondDrop.granted.isEmpty(), "restored cursor does not drop again");
    List<DsLegacyNode> waited = List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "WAIT", 2, -1, 0.1f),
            new DsLegacyNode(2, "FIRE_CLOSE", -1, -1, 5));
    DsGraphStep hold = DsLegacyGraph.step(waited, DsSituationSnapshot.cruise(0), false, -1, Long.MIN_VALUE, "");
    check(hold.action == DsActionKind.GRAPH_WAIT && hold.cursor == 1, "wait does not emit the bomb");
    DsGraphStep holding = DsLegacyGraph.step(waited, DsSituationSnapshot.cruise(1), false, hold.cursor, hold.waitUntil, hold.memory);
    check(holding.action == null, "wait stays held");
    DsGraphStep after = DsLegacyGraph.step(waited, DsSituationSnapshot.cruise(2), false, holding.cursor, holding.waitUntil, holding.memory);
    check(after.action == DsActionKind.BOMB_RELEASE, "bomb follows the wait");
    DsGraphStep set = DsLegacyGraph.step(List.of(new DsLegacyNode(0, "START", 1, -1, 0),
            new DsLegacyNode(1, "SET_VAR", 2, -1, 4, 1, 0), new DsLegacyNode(2, "HOLD", -1, -1, 0)),
            DsSituationSnapshot.cruise(1), false, -1, Long.MIN_VALUE, "");
    check(set.action == DsActionKind.FLIGHT_MANEUVER && "1=4.0".equals(set.memory), "set var stays in memory");
    DsGraphStep turn = DsLegacyGraph.step(List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "TURN_LEFT", -1, -1, 90)),
            DsSituationSnapshot.cruise(1), false, -1, Long.MIN_VALUE, "");
    DsGraphStep climb = DsLegacyGraph.step(List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "CLIMB", -1, -1, 0)),
            DsSituationSnapshot.cruise(1), false, -1, Long.MIN_VALUE, "");
    check(turn.action == DsActionKind.GRAPH_TURN && climb.action == DsActionKind.GRAPH_CLIMB, "turn is not climb");
    check("LEGACY".equals(DsLegacyMigration.convertNodes(List.of(new DsLegacyNode(0, "START", 1, -1, 0),
            new DsLegacyNode(1, "IF", 2, 3, 0)), List.of()).code), "expression if stays on V1");
    Path moduleFile = Files.createTempDirectory("ds-user").resolve("modules.properties");
    DsUserCatalog catalog = new DsUserCatalog(moduleFile);
    DsUserModule savedModule = catalog.save("gunnery", List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "HOLD", -1, -1, 0)));
    DsBrainSpec host = DsBrainSpec.bomber();
    DsBrainSpec installed = catalog.install(host, savedModule.id, savedModule.revision, "u1");
    check(installed.airframe.maxSpeedMps == host.airframe.maxSpeedMps && installed.instance("u1").params.get("graph").equals(savedModule.graph),
            "install pins the revision and keeps the airframe");
    catalog.save("gunnery", List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "RTB", -1, -1, 0)));
    check(savedModule.graph.equals(new DsUserCatalog(moduleFile).find("gunnery", 1).graph), "old revision stays readable");
    DsModuleInstance rewritten = installed.instance("u1").withParams(Map.of("graph", "changed", "ref", "gunnery@1", "frame", "WING"));
    check(!rewritten.params.get("graph").equals(catalog.find("gunnery", 1).graph), "instance params do not rewrite the catalog");
    DsGraphEditor editor = new DsGraphEditor();
    editor.add(new DsLegacyNode(0, "START", 1, -1, 0));
    editor.add(new DsLegacyNode(1, "HOLD", 2, -1, 0));
    check(editor.excerpt(Set.of(0, 1)) == null, "an edge leaving the selection is rejected");
    editor.connect(1, -1, false);
    check(editor.excerpt(Set.of(0, 1)) != null && editor.undo(), "closed selection can be saved and undone");
    Path payFile = Files.createTempDirectory("ds-pay").resolve("pay.properties");
    DsPaymentJournal journal = new DsPaymentJournal(payFile);
    check("NEW".equals(DsPaymentJournal.decide("", "ABSENT")), "new payment has no record");
    journal.put("r", "RESERVED", 12);
    check("HOLD".equals(DsPaymentJournal.decide(journal.phase("r"), "ABSENT")), "reserved take is not refunded");
    journal.put("r", "TAKEN", 12);
    check("REFUND".equals(DsPaymentJournal.decide(journal.phase("r"), "ABSENT"))
            && "HOLD".equals(DsPaymentJournal.decide("TAKEN", "PENDING"))
            && "DONE".equals(DsPaymentJournal.decide("TAKEN", "READY")), "taken refunds only a missing spawn");
    journal.put("r", "REFUNDING", 12);
    check("HOLD".equals(DsPaymentJournal.decide(new DsPaymentJournal(payFile).phase("r"), "ABSENT")), "refund in progress is not repeated");
    String stored = DsLegacyGraph.encode(graph);
    check(stored.equals(DsLegacyGraph.encode(DsLegacyGraph.parse(stored))), "graph round trip");
    check(DsLegacyGraph.walk(graph, DsSituationSnapshot.cruise(1), false) == DsActionKind.BOMB_RELEASE, "drop argument 5 stays a bomb");
    DsSituationSnapshot empty = new DsSituationSnapshot(1, "minecraft:overworld", null, null, false, false, false, false, true, -1, 0, 0, 0);
    check(DsLegacyGraph.walk(graph, empty, false) == DsActionKind.FLIGHT_MANEUVER, "missing target takes the other branch");
    List<DsLegacyNode> fox = List.of(new DsLegacyNode(0, "START", 1, -1, 0), new DsLegacyNode(1, "FIRE_CLOSE", -1, -1, 1));
    check(DsLegacyGraph.walk(fox, DsSituationSnapshot.cruise(1), false) == DsActionKind.AAM_CLOSE, "drop argument 1 stays a fox");
    check("LEGACY".equals(DsLegacyMigration.convertNodes(List.of(new DsLegacyNode(0, "NOT_A_NODE", -1, -1, 0)), List.of()).code), "unknown node stays on V1");
    DsMigrationReport foxFlag = DsLegacyMigration.convert(List.of(), List.of("flag:dsFox2"));
    check("MIGRATED".equals(foxFlag.code) && foxFlag.spec.arbitrationOrder.contains("fox2"), "fox2 executor is accepted");
    check(!DsSpawnDecision.mayDeploy(false, false) && DsSpawnDecision.mayDeploy(false, true) && DsSpawnDecision.mayDeploy(true, false), "survival deploy waits for payment");
    System.out.println("PASS " + n + " ds finish");
  }
}
'''


def main():
    work = Path(tempfile.mkdtemp(prefix="ds-finish-"))
    java = work / "DsFinishHarness.java"
    java.write_text(HARNESS, encoding="utf-8")
    files = list(SRC.glob("*.java")) + list((SRC / "blocks").glob("*.java"))
    files.append(SRC.parents[1] / 'ai/acm/maneuver/FighterCombatEnvelope.java')
    subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(java), *map(str, files)], check=True)
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsFinishHarness",
                    str(ROOT / "src" / "main" / "resources" / "data" / "radaraddon" / "ai_schematics")], check=True)


if __name__ == "__main__":
    main()
