package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** One 42-byte, nearby-only visual cue. No target or shooter IDs, no C2S, no authoritative round. */
public record SiegeFxPacket(int type, int detail, Vec3 from, Vec3 to, int seed) {
    public static final int SHOT = 0, MORTAR = 1, DISTANT = 2, WHISTLE = 3, BED = 4, VOICE = 5, DUST = 6;
    public static final int MG = 1, WALL = 2, DELEGATED = 4, HIT = 8;

    public SiegeFxPacket {
        if (type < SHOT || type > DUST || detail < 0 || detail > 15
                || !Double.isFinite(from.lengthSqr() + to.lengthSqr()) || from.distanceToSqr(to) > 256 * 256
                || Math.abs(from.x) > 30_000_000 || Math.abs(from.z) > 30_000_000 || Math.abs(from.y) > 1_000_000)
            throw new IllegalArgumentException("invalid battle effect");
    }

    public static void encode(SiegeFxPacket p, FriendlyByteBuf b) {
        b.writeByte(p.type);
        b.writeByte(p.detail);
        b.writeDouble(p.from.x);
        b.writeDouble(p.from.y);
        b.writeDouble(p.from.z);
        b.writeFloat((float)(p.to.x - p.from.x));
        b.writeFloat((float)(p.to.y - p.from.y));
        b.writeFloat((float)(p.to.z - p.from.z));
        b.writeInt(p.seed);
    }

    public static SiegeFxPacket decode(FriendlyByteBuf b) {
        int type = b.readUnsignedByte(), detail = b.readUnsignedByte();
        Vec3 from = new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
        return new SiegeFxPacket(type, detail, from, from.add(b.readFloat(), b.readFloat(), b.readFloat()), b.readInt());
    }

    public static void handle(SiegeFxPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "com.yourname.radaraddon.campaign.soldier.client.BattleEffects", "accept", SiegeFxPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
