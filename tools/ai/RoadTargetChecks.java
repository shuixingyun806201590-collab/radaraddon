package com.yourname.radaraddon.campaign;

import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Offline, no world, no Forge bootstrap. Uses production geometry, state transitions and NBT. */
public final class RoadTargetChecks {
    private static int checks;
    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
        checks++;
    }
    public static void main(String[] args) {
        for (int i = 0; i < 64; i++) {
            int used = 0;
            for (int n = 0; n < 4; n++) {
                int slot = RoadTargetPlan.freeSlot(i, used, -3 * i);
                check(slot / 4 == i && (used & (1 << (slot % 4))) == 0, "no duplicate type");
                used |= 1 << (slot % 4);
            }
            check(RoadTargetPlan.freeSlot(i, used, 0) == -1, "no fifth site");
        }
        check(RoadTargetPlan.freeSlot(-1, 0, 1) == -1, "no town");
        check(RoadTargetPlan.covered(3000, 0, 0, 0, 3000), "PAC boundary");
        check(RoadTargetPlan.covered(3004, 0, 0, 0, 3000), "outer corner");
        check(!RoadTargetPlan.covered(3100, 0, 0, 0, 3000), "outside default PAC");
        check(RoadTargetPlan.covered(3100, 0, 0, 0, 6500), "custom PAC setting");
        check(RoadTargetPlan.covered(-30, -40, 0, 0, 50), "negative quadrant");
        check(RoadTargetWork.WRITES <= 8, "per-tick write cap");
        check(!RoadTargetPlan.cleared(-1, 10), "missing chunk");
        check(!RoadTargetPlan.cleared(0, 0), "empty core");

        var data = new RoadTargetData();
        long wall = 1_798_199_902_404L;
        for (int q = 0; q < 4; q++) for (int kind = 0; kind < 4; kind++) {
            int n = q * 4 + kind, x = -32 - n * 1024, z = 48 + n * 1024;
            var site = new RoadTargetSite(n, x, 64, z, q, x, z + 20);
            data.add(site);
            check(site.district() == q && site.zone() == q, "legacy zones");
            check(site.plan.vital.size() >= 8 && site.plan.vital.size() <= 64, "distributed core fits mask");
            check(site.plan.cells.size() < 192, "small static structure");
            check(site.plan.cells.subList(0, RoadTargetPlan.COLUMNS).stream().allMatch(c -> c.y() == 0), "platform first");
            int expected = 0;
            for (int col = 0; col < RoadTargetPlan.COLUMNS; col++) {
                var base = site.plan.cells.get(col);
                for (int y = 0; y < RoadTargetPlan.HEIGHT; y++) {
                    var cell = site.plan.at(col, y);
                    if (cell == null) continue;
                    check(site.pos(base).above(y).equals(site.pos(cell)), "preflight sees exact cells in all rotations");
                    expected++;
                }
            }
            check(expected == site.plan.cells.size(), "preflight sees all expected cells");
            var points = new HashSet<BlockPos>();
            for (var cell : site.plan.cells) {
                var pos = site.pos(cell);
                check(points.add(pos), "duplicate cell " + pos);
                check(data.at(pos.getX(), pos.getZ()) == site, "rotation, chunk boundary or index");
                check(!cell.vital() || pos.getY() > 64, "floor not a target");
                check(cell.block().matches("[a-z_]+") && !cell.block().matches(".*(chest|barrel|tnt|launcher|radar).*"),
                        "inert vanilla block");
            }
            check(data.at(x + 5, z) == null && site.excludes(x + 5, z, 2), "margin handling");
            check(site.near(new Vec3(x, 500, z)), "pilot counts even at altitude");
            check(!site.near(new Vec3(x - 300, 64, z)), "remote player");
            check(!site.destroyed(0, wall), "construction cannot be killed");
            site.finished();
            UUID direct = UUID.randomUUID(), other = UUID.randomUUID();
            site.hit(1, direct, 25);
            check(site.credit(1L, 26) == null, "vetoed core not lost");
            check(direct.equals(site.credit(2L, 27)), "delayed physical loss");
            check(site.credit(2L, 126) == null, "stale launch");
            site.hit(0, other, 128);
            check(other.equals(site.credit(1L, 128)) && site.credit(2L, 128) == null, "fresh attacker only");
            site.hit(0, null, 129);
            check(site.credit(1L, 129) == null, "unknown projectile");
            int half = site.plan.vital.size() / 2;
            check(!site.destroyed(half + 1, wall), "superficial damage");
            check(site.destroyed(half, wall), "half core gone");
            check(!site.destroyed(0, wall + 1234), "one clearance per cycle");
            check(site.deadline == wall + 21_600_000L, "wall clock deadline");
            site.attacker = UUID.randomUUID();
            site.cursor = 12;
        }
        CompoundTag disk = data.save(new CompoundTag());
        var after = RoadTargetData.load(disk);
        check(after.sites.size() == 16, "restored count");
        check(disk.equals(after.save(new CompoundTag())), "stable NBT");
        for (var site : after.sites.values()) {
            check(site.cursor == 12 && site.attacker == null && !site.complete, "resume cursor, no duplicate credit");
            check(after.at(site.x, site.z) == site, "restored index");
            long due = wall + 21_600_000L;
            check(!RoadTargetPlan.canBuild(site.deadline, due - 1, false), "one ms early");
            check(!RoadTargetPlan.canBuild(site.deadline, due + 10_000, true), "occupied site");
            check(RoadTargetPlan.canBuild(site.deadline, due, false), "due and clear");
            site.finished();
            check(site.complete && site.cursor == 0 && site.deadline == 0, "fully restored");
            check(site.destroyed(0, due), "next cycle");
        }
        var invalid = data.sites.get(0).save();
        invalid.putInt("slot", 256);
        check(RoadTargetSite.load(invalid) == null, "invalid slot");
        disk.putInt("version", 2);
        var foreign = RoadTargetData.load(disk);
        check(foreign.readOnly() && disk.equals(foreign.save(new CompoundTag())), "future schema unchanged");
        System.out.println("RoadTargetChecks passed " + checks);
    }
}
