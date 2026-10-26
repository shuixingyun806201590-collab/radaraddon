package com.yourname.radaraddon.network;

import com.yourname.radaraddon.fleet.FleetCellState;
import net.minecraft.network.FriendlyByteBuf;

/** Wire form of {@link FleetCellState} (FCR weapon list and airborne pylon snapshot, main protocol 365). */
public final class FleetCellWire {
    private FleetCellWire() {}

    public static void write(FriendlyByteBuf buf, FleetCellState s) {
        if (s == null) s = FleetCellState.NONE;
        buf.writeByte(s.cells);
        if (s.cells == 0) return;
        buf.writeShort(s.mask);
        buf.writeByte(s.pendingCell);
        buf.writeByte(s.launchPct);
        buf.writeByte(s.inFlight);
    }

    public static FleetCellState read(FriendlyByteBuf buf) {
        int cells = buf.readUnsignedByte();
        if (cells == 0) return FleetCellState.NONE;
        int mask = buf.readUnsignedShort();
        int pending = buf.readByte();
        int pct = buf.readByte();
        int inFlight = buf.readUnsignedByte();
        return new FleetCellState(cells, mask, pending, pct, inFlight);
    }
}
