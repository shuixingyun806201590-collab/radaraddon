"""Regressions for the 2026-10-14 review fixes: refund only when the ledger proves no ship, asset ownership."""
from pathlib import Path
import os, shutil, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / 'src/main/java/com/yourname/radaraddon/deadlystrike/v2'
JDK = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')

def tool(name):
    for exe in (JDK / (name + '.exe'), Path(os.environ.get('JAVA_HOME', '')) / 'bin' / name):
        if exe.is_file():
            return str(exe)
    return shutil.which(name) or name

HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.v2.*;
import java.nio.file.*;import java.util.UUID;
public class ReviewFixes {
 static int n;static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 public static void main(String[] a)throws Exception{
  // Payment recovery: FAILED is the only non-absent ledger phase that proves no ship exists.
  check("REFUND".equals(DsPaymentJournal.decide("TAKEN","FAILED")),"taken + failed spawn refunds");
  check("REFUND".equals(DsPaymentJournal.decide("UNKNOWN","FAILED")),"unknown + failed spawn refunds");
  check("HOLD".equals(DsPaymentJournal.decide("UNKNOWN","ABSENT")),"unknown + absent still waits");
  check("HOLD".equals(DsPaymentJournal.decide("TAKEN","PENDING")),"quarantined ship is never refunded");
  check("HOLD".equals(DsPaymentJournal.decide("UNKNOWN","PENDING")),"unknown + pending waits");
  check("DONE".equals(DsPaymentJournal.decide("REFUNDED","FAILED")),"no second refund");
  check("HOLD".equals(DsPaymentJournal.decide("REFUNDING","FAILED")),"interrupted refund is not repeated");
  check("DONE".equals(DsPaymentJournal.decide("TAKEN","READY")),"ready spawn settles");
  // Ownership.
  Path root=Path.of(a[0]);String alice=new UUID(1,1).toString(),bob=new UUID(2,2).toString();
  check(DsAssetOwners.mayWrite(root,"radaraddon:new_9",false,bob,false,5),"new id is writable");
  check(DsAssetOwners.claim(root,"radaraddon:plan_5",UUID.fromString(alice)),"claim");
  check(alice.equals(DsAssetOwners.owner(root,"radaraddon:plan_5")),"owner recorded");
  check(DsAssetOwners.claim(root,"radaraddon:plan_5",UUID.fromString(bob))&&alice.equals(DsAssetOwners.owner(root,"radaraddon:plan_5")),"claim never transfers");
  check(!DsAssetOwners.mayWrite(root,"radaraddon:plan_5",true,bob,false,5),"other player cannot overwrite");
  check(!DsAssetOwners.mayRead(root,"radaraddon:plan_5",bob,false),"other player cannot read/export/spawn");
  check(DsAssetOwners.mayRead(root,"radaraddon:plan_5",bob,true)&&DsAssetOwners.mayWrite(root,"radaraddon:plan_5",true,bob,true,5),"operator bypass");
  check(DsAssetOwners.mayRead(root,"radaraddon:plan_5",alice,false)&&DsAssetOwners.mayWrite(root,"radaraddon:plan_5",true,alice,false,99),"owner keeps access");
  check(DsAssetOwners.mayRead(root,"radaraddon:legacy_7",bob,false),"legacy unowned stays readable");
  check(DsAssetOwners.mayWrite(root,"radaraddon:legacy_7",true,bob,false,7),"legacy writable from its own ship");
  check(!DsAssetOwners.mayWrite(root,"radaraddon:legacy_7",true,bob,false,8),"legacy not writable from another ship");
  check(!DsAssetOwners.mayWrite(root,"radaraddon:legacy_17",true,bob,false,7),"suffix match is exact");
  check(!DsAssetOwners.mayRead(root,"radaraddon:plan_5","",false),"blank player");
  System.out.println("PASS "+n+" review fixes");
 }
}'''

def main():
    with tempfile.TemporaryDirectory(prefix='ds-review-') as t:
        work = Path(t)
        (work / 'ReviewFixes.java').write_text(HARNESS, encoding='utf-8')
        sources = [str(work / 'ReviewFixes.java')] + [str(p) for p in V2.glob('*.java')]
        subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(work / 'out'), *sources], check=True)
        subprocess.run([tool('java'), '-cp', str(work / 'out'), 'ReviewFixes', str(work / 'assets')], check=True)

if __name__ == '__main__':
    main()
