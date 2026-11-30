package com.yourname.radaraddon.network;

import com.yourname.radaraddon.munition.MunitionLoadHud;
import net.minecraft.core.BlockPos;

/**
 * 火控武器清单一行。必须顶层类：Forge {@code ModuleClassLoader} 找不到
 * {@code FcrWeaponListPacket$Entry}，开着火控 GUI 时 tick 会崩服。
 */
public record FcrWeaponListEntry(BlockPos rackPos, String label, boolean loaded, byte kind,
                                 byte armingPct, byte readyCount, byte tubeMax, byte fuelPct, byte fuelTgt,
                                 String call, com.yourname.radaraddon.fleet.FleetCellState cells, int rail) {
    public FcrWeaponListEntry(BlockPos rackPos, String label, boolean loaded, byte kind, byte armingPct,
                              byte readyCount, byte tubeMax, byte fuelPct, byte fuelTgt, String call,
                              com.yourname.radaraddon.fleet.FleetCellState cells) {
        this(rackPos, label, loaded, kind, armingPct, readyCount, tubeMax, fuelPct, fuelTgt, call, cells, 0);
    }

    public FcrWeaponListEntry {
        if (cells == null) cells = com.yourname.radaraddon.fleet.FleetCellState.NONE;
    }

    public boolean fireReady() {
        return new MunitionLoadHud(armingPct, readyCount, tubeMax, fuelPct, fuelTgt).fireReady(kind, loaded);
    }
}
