package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;

/** Complete list per viewer. Stationary vessels also renew without resending a pose. */
public record VesselLease(long[] ships) {
    static void encode(VesselLease p,FriendlyByteBuf b) { b.writeLongArray(p.ships); }
    static VesselLease decode(FriendlyByteBuf b) { return new VesselLease(b.readLongArray(null,64)); }
}
