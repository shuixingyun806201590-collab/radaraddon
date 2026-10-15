"""C5 payment: precheck, same-call refund, one charge, bind timeout, price and old-file import."""
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DS = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike"
JDK = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.*;
import java.nio.file.*;
import java.util.Properties;
public class PayTest {
  static int n;
  static void check(boolean v, String m) { n++; if (!v) throw new AssertionError(m); }
  static final class Purse implements DsPaymentTxn.Wallet {
    int value; int taken; int given;
    Purse(int value) { this.value = value; }
    public int balance() { return value; }
    public boolean take(int amount) { if (amount > value) return false; value -= amount; taken++; return true; }
    public void give(int amount) { value += amount; given++; }
  }
  static DsPaymentRecord draft(String id, int price, long time) {
    DsPaymentRecord row = new DsPaymentRecord(id, "p", "SPAWN");
    row.price = price; row.gameTime = time; return row;
  }
  public static void main(String[] args) throws Exception {
    DsPaymentTxn.resetLimits();
    Purse purse = new Purse(50);
    int[] placed = new int[1];
    DsPaymentBook book = new DsPaymentBook();
    DsPaymentTxn.Result blocked = DsPaymentTxn.pay(book, purse, () -> { placed[0]++; return new DsSpawnOutcome(1L, "READY"); }, draft("a", 12, 0), "对战中");
    check("BLOCKED".equals(blocked.code) && purse.value == 50 && purse.taken == 0 && placed[0] == 0 && book.find("a") == null,
        "a failed precheck leaves money, ships and the book alone");
    DsPaymentTxn.Result poor = DsPaymentTxn.pay(book, new Purse(1), () -> new DsSpawnOutcome(1L, "READY"), draft("b", 12, 0), "");
    check("BLOCKED".equals(poor.code) && book.find("b") == null, "short balance does not write a record");
    DsPaymentTxn.Result failed = DsPaymentTxn.pay(book, purse, () -> new DsSpawnOutcome(0L, "FAILED"), draft("c", 12, 100), "");
    check("REFUNDED".equals(failed.code) && purse.value == 50 && purse.given == 1 && book.find("c").price == 0,
        "a failed placement returns the same amount and records a zero price");
    DsPaymentTxn.Result ok = DsPaymentTxn.pay(book, purse, () -> new DsSpawnOutcome(7L, "READY"), draft("d", 12, 200), "");
    DsPaymentTxn.Result again = DsPaymentTxn.pay(book, purse, () -> new DsSpawnOutcome(9L, "READY"), draft("d", 12, 200), "");
    check("OK".equals(ok.code) && "DONE".equals(again.code) && purse.taken == 2 && purse.value == 38 && book.find("d").shipId == 7L,
        "the same request charges and spawns once");
    DsPaymentRecord pending = draft("e", 12, 300);
    pending.shipId = 4L;
    DsPaymentTxn.markPending(book, pending);
    int before = purse.value;
    check(DsPaymentTxn.resume(book, 300 + DsPaymentTxn.BIND_LIMIT, row -> "e".equals(row.requestId)) == 1
        && "SETTLED".equals(book.find("e").phase) && purse.value == before, "finishing a bind does not move money");
    DsPaymentRecord late = draft("f", 12, 300);
    DsPaymentTxn.markPending(book, late);
    DsPaymentTxn.resume(book, 300 + DsPaymentTxn.BIND_LIMIT, row -> false);
    check("STUCK".equals(book.find("f").phase) && purse.value == before, "a bind that times out is stuck and not refunded");
    check(DsPaymentTxn.quotePrice(20, false) < 0 && DsPaymentTxn.quotePrice(20, true) == 20, "cargo that is still aboard is not priced");
    check(DsPaymentTxn.rtbDifference(30, 10) == 20 && DsPaymentTxn.rtbDifference(10, 30) == 0, "a cheaper replacement does not pay the player");
    Path dir = Files.createTempDirectory("ds-pay");
    Properties old = new Properties();
    old.setProperty("r.phase", "TAKEN");
    old.setProperty("r.price", "15");
    old.setProperty("s.phase", "SETTLED");
    old.setProperty("s.price", "4");
    try (var out = Files.newOutputStream(dir.resolve("u.properties"))) { old.store(out, "old"); }
    DsPaymentBook imported = new DsPaymentBook();
    check(DsPaymentFiles.importPayments(dir, imported) == 2, "old rows are imported");
    check("STUCK".equals(imported.find("r").phase) && "SETTLED".equals(imported.find("s").phase), "an open charge becomes stuck");
    check(Files.exists(dir.resolve("u.properties.migrated")) && !Files.exists(dir.resolve("u.properties")), "the old file is renamed");
    check("STUCK".equals(DsPaymentTxn.importPhase("REFUNDING")) && "SETTLED".equals(DsPaymentTxn.importPhase("ABORTED")),
        "every old phase has a home and none of them refund");
    DsPaymentTxn.resetLimits();
    Purse live = new Purse(40);
    DsPaymentBook ships = new DsPaymentBook();
    DsPaymentTxn.Result kept = DsPaymentTxn.pay(ships, live, () -> new DsSpawnOutcome(4L, "BINDING"), draft("ship", 12, 1000), "");
    check("PENDING".equals(kept.code) && live.value == 28 && live.given == 0 && ships.find("ship").shipId == 4L
        && "BIND_PENDING".equals(ships.find("ship").phase), "a ship that still exists is not refunded");
    DsPaymentTxn.Result none = DsPaymentTxn.pay(ships, live, () -> new DsSpawnOutcome(0L, "ABSENT"), draft("gone", 12, 1100), "");
    check("REFUNDED".equals(none.code) && live.value == 28 && ships.find("gone").price == 0, "no ship still refunds the same amount");
    DsPaymentTxn.Result boom = DsPaymentTxn.pay(ships, live, () -> { throw new IllegalStateException("place"); }, draft("boom", 12, 1200), "");
    check("PENDING".equals(boom.code) && live.value == 16 && live.given == 1, "a placement exception is not refunded");
    check("玩家不在，未退".equals(DsPaymentTxn.resolve(ships, live, "ship", "refund", null)) && "BIND_PENDING".equals(ships.find("ship").phase),
        "an offline refund does not change the row");
    check("已退".equals(DsPaymentTxn.resolve(ships, live, "ship", "refund", "p")) && live.value == 28, "refund goes to the recorded player once");
    check("已经退过".equals(DsPaymentTxn.resolve(ships, live, "ship", "refund", "p")) && live.value == 28, "an admin refund cannot be repeated");
    System.out.println("PASS " + n + " payment");
  }
}
"""


def main():
    root = ROOT / "src/main/java"
    hits = []
    for dirpath, dirs, files in os.walk(root / "com/yourname/radaraddon/deadlystrike"):
        for name in files:
            if not name.endswith(".java"):
                continue
            text = (Path(dirpath) / name).read_text(encoding="utf-8")
            if "tryTake(" in text or "giveChequePoints(" in text:
                hits.append(name)
    allowed = {"DsPaymentService.java", "DsPaymentAdmin.java"}
    if set(hits) - allowed:
        raise SystemExit("workbench money call outside the payment service: " + ",".join(sorted(set(hits))))
    work = Path(tempfile.mkdtemp(prefix="ds-pay-"))
    src = work / "PayTest.java"
    src.write_text(HARNESS, encoding="utf-8")
    files = [src, DS / "DsPaymentRecord.java", DS / "DsPaymentBook.java", DS / "DsSpawnOutcome.java", DS / "DsPaymentTxn.java", DS / "DsPaymentFiles.java"]
    subprocess.run([str(JDK / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), *map(str, files)], check=True)
    subprocess.run([str(JDK / "java.exe"), "-cp", str(work), "PayTest"], check=True)


if __name__ == "__main__":
    main()
