package com.yourname.radaraddon.cannon;

import net.minecraft.network.FriendlyByteBuf;

/** Pages from a single server thread are consecutive on the ordered S2C channel. */
public record CannonRadarPage(int offset, boolean last, CannonRadarSnapshot data) {
    static CannonRadarPage of(CannonRadarSnapshot all, int offset) {
        int size = all.cannons().size();
        if (size <= CannonRadarSnapshot.PAGE_SIZE) return new CannonRadarPage(0, true, all);
        int end = Math.min(size, offset + CannonRadarSnapshot.PAGE_SIZE);
        return new CannonRadarPage(offset, end == size, new CannonRadarSnapshot(all.radarPos(), all.shipId(),
                all.center(), all.cannons().subList(offset, end)));
    }

    static void write(CannonRadarPage page, FriendlyByteBuf buf) {
        buf.writeVarInt(page.offset);
        buf.writeBoolean(page.last);
        CannonRadarSnapshot.write(page.data, buf);
    }

    static CannonRadarPage read(FriendlyByteBuf buf) {
        return new CannonRadarPage(buf.readVarInt(), buf.readBoolean(), CannonRadarSnapshot.read(buf));
    }
}
