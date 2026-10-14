"""Second review: exercise service-level retries, transactions and first release."""
import runpy
from pathlib import Path

HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.v2.*;
import java.nio.file.*;
import java.util.*;
public class GptDsReview {
  static int failures;
  static void want(boolean ok, String name) {
    System.out.println((ok ? "PASS " : "FAIL ") + name);
    if (!ok) failures++;
  }
  public static void main(String[] args) throws Exception {
    DsBrainSpec base = DsBrainSpec.bomber();
    Path root = Files.createTempDirectory("ds-r2-service-");
    DsAssetRef ref = new DsAssetRef("review:plan", 1);
    DsBlueprintService first = new DsBlueprintService(base);
    DsBlueprintService stale = new DsBlueprintService(base);
    DsAssetResult saved = first.savePlan(new DsAssetRepository(root), ref, "plan", "request-1");
    DsAssetResult retry = first.savePlan(new DsAssetRepository(root), ref, "plan", "request-1");
    want(retry.ok() && retry.asset.ref.revision == saved.asset.ref.revision, "service retries same request at original revision");
    first.addGun(true);
    first.savePlan(new DsAssetRepository(root), ref, "plan", "request-2");
    DsAssetResult oldReplay = new DsAssetRepository(root).save(saved.asset, 0, "request-1");
    want(oldReplay.ok() && oldReplay.asset.ref.revision == saved.asset.ref.revision, "repository replay returns original result after later revision");
    DsAssetResult overwrite = stale.savePlan(new DsAssetRepository(root), ref, "plan", "stale-request");
    DsAiAsset after = new DsAssetRepository(root).load(ref.assetId);
    want(!overwrite.ok() && after.brain.instance("gun_attack") != null, "stale editor cannot overwrite newly saved capability");

    Path fullRoot = Files.createTempDirectory("ds-r2-full-");
    DsAssetRef fullRef = new DsAssetRef("review:full",1);
    DsBlueprintService fullShop = new DsBlueprintService(base);
    byte[] oldHull = {1,2,3};
    fullShop.saveFull(new DsAssetRepository(fullRoot), fullRef, "full", oldHull, "full-1");
    Files.createDirectory(fullRoot.resolve("review_full/hull.tmp"));
    boolean failed = false;
    try {
      fullShop.saveFull(new DsAssetRepository(fullRoot), fullRef, "full", new byte[]{4,5,6}, "full-2");
    } catch (java.io.IOException expected) { failed = true; }
    DsAiAsset visible = new DsAssetRepository(fullRoot).load(fullRef.assetId);
    byte[] actual = new DsAssetRepository(fullRoot).loadHull(fullRef.assetId);
    want(failed && visible.hullHash.equals(DsBlueprintService.sha(actual)), "hull write failure leaves a complete visible revision");

    DsBrainRuntime runtime = new DsBrainRuntime(DsModuleCompiler.compile(base).brain);
    int[] releases = {0};
    for (int time=1; time<=5; time++) {
      DsTargetRef ground = new DsTargetRef("minecraft:overworld", "SURFACE", "g42", time, true, false);
      // Production senseComposed sets bombCommit from bombSalvoLeft > 0.
      // No bomb has fired yet, but ballistics already reports a valid release window.
      DsSituationSnapshot snap = new DsSituationSnapshot(time, "minecraft:overworld", ground, null, false, true, false, false, true, -1, 1,2,3);
      runtime.tick(snap, (p,s) -> {
        if (p.kind == DsActionKind.BOMB_RELEASE) { releases[0]++; return DsExecutionReceipt.fired(p,1); }
        return DsExecutionReceipt.accepted(p);
      });
    }
    want(releases[0] > 0, "first valid release window can start a bombing salvo");
    System.out.println("TOTAL failures=" + failures);
    System.exit(failures == 0 ? 0 : 1);
  }
}
'''

if __name__ == "__main__":
    runner = runpy.run_path(str(Path(__file__).with_name("gpt-regressions.py")))
    runner["main"].__globals__["HARNESS"] = HARNESS
    raise SystemExit(runner["main"]("gpt-round2.log"))
