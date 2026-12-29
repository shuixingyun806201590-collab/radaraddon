package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** One slot per district and objective kind. The immutable pose also fixes the rebuild footprint. */
final class RoadTargetSite {
    final int slot, x, z, quarter, roadX, roadZ;
    final RoadTargetPlan plan;
    int y;
    // Complete sites wait for damage. A nonzero deadline survives a restart even during rebuild.
    boolean complete;
    long deadline;
    int cursor;
    long retryTick;
    UUID attacker;
    long attackUntil, struck;

    RoadTargetSite(int slot, int x, int y, int z, int quarter, int roadX, int roadZ) {
        this.slot = slot;
        this.x = x;
        this.y = y;
        this.z = z;
        this.quarter = quarter;
        this.roadX = roadX;
        this.roadZ = roadZ;
        plan = RoadTargetPlan.TYPES.get(slot % RoadTargetPlan.KINDS);
    }

    int district() { return slot / RoadTargetPlan.KINDS; }
    int zone() { return district() % CampaignCityData.ZONES; }

    boolean excludes(int px, int pz, int margin) {
        long dx = Math.abs((long) px - x), dz = Math.abs((long) pz - z);
        return dx <= ((quarter & 1) == 0 ? 4 : 3) + (long) margin
                && dz <= ((quarter & 1) == 0 ? 3 : 4) + (long) margin;
    }

    BlockPos pos(RoadTargetCell cell) {
        int dx = cell.x(), dz = cell.z();
        return switch (quarter) {
            case 1 -> new BlockPos(x - dz, y + cell.y(), z + dx);
            case 2 -> new BlockPos(x - dx, y + cell.y(), z - dz);
            case 3 -> new BlockPos(x + dz, y + cell.y(), z - dx);
            default -> new BlockPos(x + dx, y + cell.y(), z + dz);
        };
    }

    boolean near(Vec3 p) {
        return RoadTargetPlan.covered(x, z, p.x, p.z, RoadTargetPlan.KEEP_CLEAR);
    }

    boolean destroyed(int remaining, long wallTime) {
        if (!complete || !RoadTargetPlan.cleared(remaining, plan.vital.size())) return false;
        complete = false;
        deadline = wallTime + RoadTargetPlan.COOLDOWN_MS;
        cursor = 0;
        return true;
    }

    // Only a core that existed at impact and is actually missing now can credit a player.
    void hit(int index, UUID player, long tick) {
        if (tick > attackUntil || !java.util.Objects.equals(player, attacker)) struck = 0;
        attacker = player;
        attackUntil = tick + 100;
        struck |= 1L << index;
    }

    UUID credit(long missing, long tick) {
        return tick <= attackUntil && (struck & missing) != 0 ? attacker : null;
    }

    void finished() {
        complete = true;
        deadline = 0;
        cursor = 0;
        attacker = null;
        struck = 0;
        attackUntil = 0;
    }

    CompoundTag save() {
        var out = new CompoundTag();
        out.putInt("slot", slot);
        out.putLong("origin", BlockPos.asLong(x, y, z));
        out.putLong("road", BlockPos.asLong(roadX, 0, roadZ));
        out.putInt("quarter", quarter);
        out.putBoolean("complete", complete);
        out.putLong("deadlineMs", deadline);
        out.putInt("cursor", cursor);
        return out;
    }

    static RoadTargetSite load(CompoundTag tag) {
        int slot = tag.getInt("slot"), quarter = tag.getInt("quarter");
        if (!tag.contains("slot") || slot < 0 || slot >= CampaignCityData.SLOTS * RoadTargetPlan.KINDS
                || !tag.contains("origin") || !tag.contains("road") || quarter < 0 || quarter > 3) return null;
        BlockPos base = BlockPos.of(tag.getLong("origin")), road = BlockPos.of(tag.getLong("road"));
        double offset = Math.hypot(base.getX() - road.getX(), base.getZ() - road.getZ());
        if (offset < 10 || offset > 32) return null;
        var site = new RoadTargetSite(slot, base.getX(), base.getY(), base.getZ(), quarter, road.getX(), road.getZ());
        site.deadline = Math.max(0, tag.getLong("deadlineMs"));
        site.complete = tag.getBoolean("complete") && site.deadline == 0;
        int cursor = tag.getInt("cursor");
        if (!site.complete && cursor > 0 && cursor < site.plan.cells.size()) site.cursor = cursor;
        return site;
    }
}
