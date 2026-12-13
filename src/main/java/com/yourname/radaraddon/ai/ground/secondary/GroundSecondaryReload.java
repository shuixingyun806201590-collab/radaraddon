package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** User-requested AI-only cooldown replenishment. Actual weapons still own the magazine and fire each round. */
public final class GroundSecondaryReload {
    /** Same five-second box change used by the existing ground RCWS AI, with unlimited AI resupply. */
    public static final int MG_RELOAD_TICKS = 100;
    private static final String START = "RadarAiSecondaryReloadStart", UNTIL = "RadarAiSecondaryReloadUntil";
    private GroundSecondaryReload() {}

    /** Called only after exact ownership and the player's manual control have been checked. */
    public static void service(BlockEntity be, long now) {
        service(be, now, 0);
    }

    /** A positive override belongs to the owning vehicle profile; zero preserves the existing weapon defaults. */
    public static void service(BlockEntity be, long now, int reloadTicks) {
        if (be instanceof BreadHmgGun gun) {
            if (gun.belt() > 0) { reset(be); return; }
            // A player-initiated native reload keeps its own timer and inventory rules.
            if (gun.reloadUntil() != Long.MIN_VALUE) return;
            if (ready(be, now, reloadTicks > 0 ? reloadTicks : BreadHmgRules.RELOAD_TICKS)) {
                gun.setBelt(BreadHmgRules.BELT);
                reset(be);
            }
        } else if (be instanceof RcwsStationBlockEntity station && !station.heavy()) {
            if (station.gunAmmo() > 0) { reset(be); return; }
            if (ready(be, now, reloadTicks > 0 ? reloadTicks : MG_RELOAD_TICKS) && station.loadGun(RcwsStationBlockEntity.MG_BOX)) reset(be);
        }
    }

    /** Forge persistent data travels with the actual BE, so rescans and structure save/disassembly cannot reset the timer. */
    public static boolean ready(BlockEntity be, long now, int duration) {
        var tag = be.getPersistentData();
        long start = tag.getLong(START), until = tag.getLong(UNTIL);
        if (!tag.contains(UNTIL) || !tag.contains(START) || now < start || until < start) {
            tag.putLong(START, now);
            tag.putLong(UNTIL, now + Math.max(1, duration));
            changed(be);
            return false;
        }
        return now >= until;
    }

    public static void reset(BlockEntity be) {
        var tag = be.getPersistentData();
        if (!tag.contains(UNTIL) && !tag.contains(START)) return;
        tag.remove(START);
        tag.remove(UNTIL);
        changed(be);
    }

    private static void changed(BlockEntity be) {
        be.setChanged();
        if (!ContraptionWeapons.changed(be) && be.getLevel() instanceof ServerLevel level
                && ExistingBlockEntities.get(level, be.getBlockPos()) == be)
            level.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 3);
    }
}
