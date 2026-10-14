"""Run desired invariants against production Java. Nonzero means review failures."""
import hashlib
import subprocess
import tempfile
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HERE = Path(__file__).resolve().parent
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
    DsBrainSpec custom = base.withInstances(List.of(base.instance("bomb").withParams(Map.of("range", "123"))), base.arbitrationOrder, "bomb");
    DsAiAsset asset = new DsAiAsset(2, new DsAssetRef("review:bomber", 1), "test", custom, List.of(new DsAssetRef("review:dep", 2)), "");
    DsAiAsset decoded = DsAssetCodec.decode(DsAssetCodec.encode(asset));
    want(decoded.brain.instance("bomb").params.equals(custom.instance("bomb").params), "codec retains instance parameters");
    want(decoded.brain.instance("bomb").weapon != null, "codec retains bomb weapon binding");
    want(decoded.dependencies.size() == 1, "codec retains locked dependencies");
    DsModuleCompiler.compile(base);
    want("123".equals(DsModuleCompiler.compile(custom).brain.spec.instance("bomb").params.get("range")), "compiler cache distinguishes changed parameters");

    DsBrainSpec armed = DsModuleInstaller.planInstall(base, "radaraddon:gun_attack", true).spec;
    DsCompiledBrain compiled = DsModuleCompiler.compile(armed).brain;
    DsBrainRuntime runtime = new DsBrainRuntime(compiled);
    DsTargetRef air = new DsTargetRef("minecraft:overworld", "AIR", "A", 1, true, false);
    DsTargetRef ground = new DsTargetRef("minecraft:overworld", "SURFACE", "G", 1, true, false);
    DsSituationSnapshot snap = new DsSituationSnapshot(1, "minecraft:overworld", ground, air, false, false, false, true, true, -1, 1, 2, 3);
    runtime.tick(snap, (p,s) -> DsExecutionReceipt.fired(p,1));
    int cooldown = runtime.noseCooldown();
    DsV2Bindings.bind(42, runtime);
    DsV2Bindings.queue(42, compiled, null);
    DsV2Bindings.poll(42);
    want(cooldown > 0 && DsV2Bindings.get(42).noseCooldown() == cooldown, "unchanged hot apply preserves weapon cooldown");
    DsBrainSpec noGun = DsModuleInstaller.planInstall(base, "radaraddon:gun_attack", false).spec;
    DsActionFrame frame = new DsBrainRuntime(DsModuleCompiler.compile(noGun).brain).tick(snap, (p,s) -> DsExecutionReceipt.accepted(p));
    want(frame.grants("bomb", DsActionKind.FLIGHT_MANEUVER), "unavailable self defense does not suspend main mission");

    Path root = Files.createTempDirectory("ds-review-repo-");
    DsAssetRepository repo = new DsAssetRepository(root);
    repo.save(asset, 0, "request-1");
    want(new DsAssetRepository(root).save(asset, 0, "request-1").ok(), "new repository instance replays committed request");
    DsBlueprintService shop = new DsBlueprintService(base);
    Path fullRoot = Files.createTempDirectory("ds-review-hull-");
    byte[] hull = {1,2,3,4};
    DsAssetResult full = shop.saveFull(new DsAssetRepository(fullRoot), new DsAssetRef("review:full",1), "full", hull, "full-1");
    boolean foundHull = false;
    try (var paths = Files.walk(fullRoot)) {
      for (Path p : paths.filter(Files::isRegularFile).toList()) {
        if (Arrays.equals(hull, Files.readAllBytes(p))) foundHull = true;
      }
    }
    want(full.ok() && foundHull, "successful full save persists supplied hull bytes");
    Path planRoot = Files.createTempDirectory("ds-review-plan-");
    DsAssetRef ref = new DsAssetRef("radaraddon:bomber",1);
    shop.savePlan(new DsAssetRepository(planRoot), ref, "bomber", "save-1");
    shop.addGun(true);
    want(shop.savePlan(new DsAssetRepository(planRoot), ref, "bomber", "save-2").ok(), "UI save sequence can save revised draft");
    System.out.println("TOTAL failures=" + failures);
    System.exit(failures == 0 ? 0 : 1);
  }
}
'''

def main(log_name="gpt-regressions.log"):
    log = ["start=" + datetime.now(timezone.utc).isoformat(), "cwd=" + str(ROOT)]
    log.append("HEAD=" + subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip())
    log.append(subprocess.check_output(["python", "--version"], text=True).strip())
    log.append(subprocess.run([str(JAVA / "java.exe"), "-version"], capture_output=True, text=True).stderr)
    files = sorted((ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/v2").glob("*.java"))
    for path in files:
        log.append(hashlib.sha256(path.read_bytes()).hexdigest() + " " + str(path.relative_to(ROOT)))
    with tempfile.TemporaryDirectory(prefix="gpt-ds-review-") as work:
        source = Path(work) / "GptDsReview.java"
        source.write_text(HARNESS, encoding="utf-8")
        commands = [[str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", work, str(source), *map(str, files)],
                    [str(JAVA / "java.exe"), "-cp", work, "GptDsReview"]]
        for command in commands:
            log.append("command=" + repr(command))
            run = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
            log.extend([run.stdout, run.stderr, "exit=" + str(run.returncode)])
            print(run.stdout, end="")
            if run.returncode:
                break
    log.append("end=" + datetime.now(timezone.utc).isoformat())
    (HERE / log_name).write_text("\n".join(log), encoding="utf-8")
    return run.returncode

if __name__ == "__main__":
    raise SystemExit(main())
