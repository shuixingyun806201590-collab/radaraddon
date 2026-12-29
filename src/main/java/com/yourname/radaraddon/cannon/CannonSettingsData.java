package com.yourname.radaraddon.cannon;

import net.minecraft.network.FriendlyByteBuf;

/** Only the server describes the installation. The client edits the distance alone. */
public record CannonSettingsData(int token, boolean opening, AircraftCannonProfile profile, int meters,
                                 int rounds, int next, int heat, int cooling,
                                 boolean mounted, double lateral, double vertical, double forward) {
    public static final String KEY = "ui.radaraddon.cannon.";
    public static final int MIN = 100, MAX = 800, STEP = 50;

    public static boolean accepts(int meters) {
        return meters >= MIN && meters <= MAX && meters % STEP == 0;
    }

    public static CannonSettingsData read(FriendlyByteBuf buf) {
        return new CannonSettingsData(buf.readInt(), buf.readBoolean(), buf.readEnum(AircraftCannonProfile.class),
                buf.readVarInt(), buf.readVarInt(), buf.readUnsignedByte(), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void write(CannonSettingsData d, FriendlyByteBuf buf) {
        buf.writeInt(d.token);
        buf.writeBoolean(d.opening);
        buf.writeEnum(d.profile);
        buf.writeVarInt(d.meters);
        buf.writeVarInt(d.rounds);
        buf.writeByte(d.next);
        buf.writeVarInt(d.heat);
        buf.writeVarInt(d.cooling);
        buf.writeBoolean(d.mounted);
        buf.writeDouble(d.lateral);
        buf.writeDouble(d.vertical);
        buf.writeDouble(d.forward);
    }
}
