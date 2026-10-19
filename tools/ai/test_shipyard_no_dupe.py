#!/usr/bin/env python3
"""Shipyard capture-then-delete paths must never keep a copy while the original ship stays in the world.

Source guard (the paths are reflection-heavy and need VS/Minecraft at runtime):
- every captureKeepItems that is followed by a delete is preceded by VS2ShipOps.deleteReady in the same method;
- those deletes go through VS2ShipOps.deleteShipConfirmed;
- no "删船失败备份" record is written anywhere;
- PhysAutoRemediation's exception path stashes the blueprint only after the original ship is gone.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
YARD = SRC / "shipyard/ShipYardOps.java"
PHYS = SRC / "vs2/PhysAutoRemediation.java"
OPS = SRC / "vs2/VS2ShipOps.java"

n = 0


def ok(cond, msg):
    global n
    n += 1
    if not cond:
        raise SystemExit("FAIL " + msg)
    print("PASS " + msg)


def method_body(text, signature):
    i = text.find(signature)
    if i < 0:
        raise SystemExit("FAIL method not found: " + signature)
    j = text.index("{", i)
    depth = 0
    for k in range(j, len(text)):
        if text[k] == "{":
            depth += 1
        elif text[k] == "}":
            depth -= 1
            if depth == 0:
                return text[j:k + 1]
    raise SystemExit("FAIL unbalanced: " + signature)


def guarded(body, name):
    cap = body.find("captureKeepItems(")
    ready = body.find("VS2ShipOps.deleteReady(")
    ok(cap >= 0, name + ": captures")
    ok(0 <= ready < cap, name + ": deleteReady checked before the world-changing capture")
    ok("deleteShipConfirmed(" in body, name + ": delete goes through deleteShipConfirmed")
    ok(re.search(r"VS2ShipOps\.deleteShip\(", body) is None, name + ": no bare deleteShip")


def main():
    yard = YARD.read_text(encoding="utf-8")
    phys = PHYS.read_text(encoding="utf-8")
    ops = OPS.read_text(encoding="utf-8")

    guarded(method_body(yard, "public static String store(ServerPlayer player, long wantShipId)"), "store")
    guarded(method_body(yard, "public static void reclaimWorldShipToOwnerVault("), "offline reclaim to vault")
    guarded(method_body(yard, "public static void reclaimWorldShip("), "reclaim to unclaimed")
    guarded(method_body(phys, "private static boolean remediateOne("), "auto remediation")

    for path in (SRC / "shipyard").glob("*.java"):
        ok("删船失败备份" not in path.read_text(encoding="utf-8"), "no delete-failure backup record in " + path.name)
    ok("删船失败备份" not in phys, "no delete-failure backup record in PhysAutoRemediation")

    store = method_body(yard, "public static String store(ServerPlayer player, long wantShipId)")
    fail = store[store.find("deleteShipConfirmed("):]
    fail = fail[:fail.find("}") + 1]
    ok("vault.vault.add" not in fail and "unclaimed.add" not in fail, "store: failed delete adds no record")

    catch = phys[phys.find("} catch (Throwable t) {"):]
    stash = catch.find("stashBlueprintToUnclaimed(")
    ok(stash > 0 and "shipGone" in catch[:stash], "remediation catch: stash only after the ship is gone")
    after = phys.find("shipGone = true;")
    ok(after > phys.find("deleteShipConfirmed("), "remediation: shipGone set only after a confirmed delete")

    confirmed = method_body(ops, "public static boolean deleteShipConfirmed(")
    ok("ShipPresence.ABSENT" in confirmed, "deleteShipConfirmed: only a ship the VS table no longer has counts as deleted")
    ok("afterDeleted(" in confirmed, "deleteShipConfirmed: gone ship still fires lost + insurance hooks")
    ready = method_body(ops, "public static boolean deleteReady(")
    ok("asLoadedServerShip(" in ready and "getShipObjectWorld(" in ready, "deleteReady: needs ship world and a loaded server ship")

    # Market price cap lifted (user 10-19): payment takes the yard balance first, refunds go back to it (no double pay / free ship).
    cfg = (SRC / "shipyard/ShipYardConfig.java").read_text(encoding="utf-8")
    cur = (SRC / "shipyard/ChequeCurrency.java").read_text(encoding="utf-8")
    ok("MAX_PRICE = 1_000_000_000;" in cfg, "market price cap lifted to the int-safe 1e9")
    pay = method_body(cur, "public static boolean pay(")
    ok(pay.find("payable(") < pay.find("tryTake(") < pay.find("account.pendingBalance -= fromBalance"), "pay: checks the total first, deducts the balance only after the cheques were taken")
    buy = method_body(yard, "public static String buy(ServerPlayer buyer, UUID listingId)")
    ok("ChequeCurrency.pay(account, buyer, m.price)" in buy and "account.pendingBalance += m.price" in buy and "giveChequePoints(buyer, m.price)" not in buy, "market buy: balance-first payment, failed deploy refunds to the balance")

    print("ALL PASS %d shipyard no-dupe source checks" % n)


if __name__ == "__main__":
    main()
