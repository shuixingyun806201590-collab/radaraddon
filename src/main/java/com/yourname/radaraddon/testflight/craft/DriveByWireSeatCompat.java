package com.yourname.radaraddon.testflight.craft;

import edn.stratodonut.drivebywire.items.WireCutterItem;
import edn.stratodonut.drivebywire.items.WireItem;
import edn.stratodonut.drivebywire.wire.ShipWireNetworkManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

import java.util.List;

public final class DriveByWireSeatCompat {
    public static final List<String> CHANNELS = List.of("ch1", "ch2", "ch3", "ch4");

    private DriveByWireSeatCompat() {}

    public static boolean loaded() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded("drivebywire");
    }

    public static boolean tool(ItemStack stack) {
        return loaded() && stack != null && !stack.isEmpty() && Api.tool(stack.getItem());
    }

    /** Use the original shipyard position. The network manager locates the ship from it. */
    public static void signal(Level level, BlockPos seatPos, int index, boolean active) {
        if (!(level instanceof ServerLevel) || seatPos == null || index < 0 || index >= CHANNELS.size() || !loaded()) return;
        Api.signal(level, seatPos, CHANNELS.get(index), active ? 15 : 0);
    }

    /** Disconnect only on seat removal. Leaving releases only momentary outputs. */
    public static void remove(Level level, BlockPos seatPos) {
        if (level instanceof ServerLevel && seatPos != null && loaded()) Api.remove(level, seatPos);
    }

    // Keep all optional bytecode references out of the class loaded by common seat code.
    private static final class Api {
        static boolean tool(Item item) {
            return item instanceof WireItem || item instanceof WireCutterItem;
        }

        static void signal(Level level, BlockPos pos, String channel, int strength) {
            ShipWireNetworkManager.trySetSignalAt(level, pos, channel, strength);
        }

        static void remove(Level level, BlockPos pos) {
            ShipWireNetworkManager.removeAllFromSource(level, pos);
        }
    }
}
