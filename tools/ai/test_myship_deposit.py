"""Myship market payment (10-20): an inventory holds ~20k cheque points, so pricier ships could not be bought.
Fix: /myship deposit moves inventory cheques into the yard balance (paid from first); withdraw only takes
what fits. Source contracts only. Run: python tools/ai/test_myship_deposit.py
"""
from pathlib import Path
import sys

S = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/shipyard"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


ops = (S / "ShipYardOps.java").read_text(encoding="utf-8")
cur = (S / "ChequeCurrency.java").read_text(encoding="utf-8")
cmd = (S / "ShipYardCommands.java").read_text(encoding="utf-8")
dep = ops.split("public static String deposit(ServerPlayer player)")[1].split("\n    }\n")[0]
wd = ops.split("public static String withdraw(ServerPlayer player)")[1].split("\n    }\n")[0]

check("int amt = ChequeCurrency.balanceInInventory(player.getInventory());" in dep, "deposit takes everything in the inventory")
check(dep.index("ChequeCurrency.tryTake(player, amt)") < dep.index("p.pendingBalance += amt;"), "balance credited only after the cheques are taken (no dupe)")
check('if (!ChequeCurrency.tryTake(player, amt)) return' in dep, "failed take credits nothing")
check("data.setDirty();" in dep and 'audit(p, "存入货款"' in dep, "deposit saved and audited")
check("if (payable(account, player) < amount) return false;" in cur and "Math.min(Math.max(0, account.pendingBalance), amount)" in cur, "buy pays from balance first, then inventory")
check("long room = ChequeCurrency.roomInInventory(player.getInventory());" in wd and "Math.min(p.pendingBalance, Math.min(room, Integer.MAX_VALUE))" in wd, "withdraw only what fits")
check(wd.index("p.pendingBalance -= amt;") < wd.index("giveChequePoints(player, (int) amt)"), "balance debited before cheques are handed out")
check("if (amt <= 0) return" in wd, "full inventory: nothing withdrawn, balance kept")
check("for (int i = 0; i < inv.items.size(); i++)" in cur, "room counts the main inventory only (not armour/offhand)")
check('literal("deposit")' in cmd and 'literal("withdraw")' in cmd and "ShipYardOps.deposit(p)" in cmd, "/myship deposit|withdraw")
check("blockedMyship(ctx.getSource())" in cmd.split('literal("deposit")')[1][:200], "deposit respects myship access")
check("/myship deposit" in cur.split("public static String shortfall")[1][:500], "shortfall message tells the player how")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} myship_deposit {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
