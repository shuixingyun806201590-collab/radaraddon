"""Deployment claim: one marker, one ship, restart keeps the result."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src" / "main" / "java" / "com" / "yourname" / "radaraddon" / "deadlystrike" / "v2"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.v2.*;
import java.nio.file.*;
public class DsDeployHarness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  public static void main(String[] args) throws Exception {
    Path file = Files.createTempDirectory("ds-deploy").resolve("ds-deploy-v2.txt");
    DsDeploymentLedger ledger = new DsDeploymentLedger(file);
    DsDeployment row = ledger.open("op-1", "marker-1", 10L, "radaraddon:bomber", 2);
    check(row != null && "VALIDATED".equals(row.phase), "open");
    check("REJECTED".equals(ledger.claim("missing", 11L)), "unknown marker rejected");
    check("OK".equals(ledger.claim("marker-1", 11L)), "first ship claims");
    check("OK".equals(new DsDeploymentLedger(file).claim("marker-1", 11L)), "same ship replays after reload");
    check("REJECTED".equals(new DsDeploymentLedger(file).claim("marker-1", 12L)), "second ship rejected");
    DsDeployment loaded = new DsDeploymentLedger(file).findMarker("marker-1");
    check(loaded != null && loaded.claimedShipId == 11L && "BINDING".equals(loaded.phase), "claim persisted");
    ledger.phase("op-1", "CREATING");
    DsDeployment again = new DsDeploymentLedger(file).findOldShip(10L);
    check(again != null && "CREATING".equals(again.phase), "phase survives reload");
    check(ledger.open("op-1", "different-marker", 10L, "radaraddon:bomber", 2) == null, "operation cannot change marker");
    check(ledger.open("other-op", "marker-1", 10L, "radaraddon:bomber", 2) == null, "marker cannot name two operations");
    check("REJECTED".equals(ledger.claim("marker-1", 10L)), "old ship cannot claim as new");
    DsDeployment durable = ledger.open("op-brain", "brain", 20L, "radaraddon:test", 1);
    durable.brain = "schema=2\nname=中文\n";durable.hostPos=123L;durable.keepOld=true;ledger.flush();
    DsDeployment recovered = new DsDeploymentLedger(file).findMarker("brain");
    check(recovered.brain.equals(durable.brain) && recovered.hostPos==123L, "multiline brain and exact host survive restart");
    check(new DsDeploymentLedger(file).findOldShip(20L)==null, "spawn is separate from RTB ledger lookup");
    Path idle=file.resolveSibling("idle.txt");
    var recovery=new DsDeploymentLedger(idle);
    check(recovery.prepareRecovery().isEmpty(), "cold empty recovery");
    var writer=new DsDeploymentLedger(idle);
    writer.open("resume","check",27L,"radaraddon:test",1);
    writer.claim("check",31L);
    var snapshot=recovery.recoveryRows();
    check(snapshot.size()==1 && "BINDING".equals(snapshot.get(0).phase), "independent commit wakes recovery");
    Path hidden=idle.resolveSibling("hidden.txt");
    Files.move(idle,hidden);
    for(int i=0;i<3600;i++) if(recovery.recoveryRows()!=snapshot) throw new AssertionError("reread");
    Files.move(hidden,idle);
    writer.phase("resume","SWITCHING");
    check("SWITCHING".equals(recovery.recoveryRows().get(0).phase),"phase refreshed");
    writer.phase("resume","READY");
    check(recovery.recoveryRows().isEmpty(),"finished row stops ticking");
    writer.phase("resume","BINDING");
    check(new DsDeploymentLedger(idle).recoveryRows().size()==1,"restart recovers pending");
    Path damaged = file.resolveSibling("damaged.txt");Files.writeString(damaged,"truncated-row");
    boolean refused=false;try {new DsDeploymentLedger(damaged).open("new","new-marker",30,"radaraddon:test",1);}catch(java.io.IOException ex){refused=true;}
    check(refused && Files.readString(damaged).equals("truncated-row"), "damaged ledger is not silently replaced or retried as a new spawn");
    System.out.println("PASS " + n + " ds deploy");
  }
}
'''

def main():
    work = Path(tempfile.mkdtemp(prefix="ds-deploy-"))
    java = work / "DsDeployHarness.java"
    java.write_text(HARNESS, encoding="utf-8")
    files = [SRC / "DsDeployment.java", SRC / "DsDeploymentLedger.java"]
    subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(java), *map(str, files)], check=True)
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsDeployHarness"], check=True)

if __name__ == "__main__":
    main()
