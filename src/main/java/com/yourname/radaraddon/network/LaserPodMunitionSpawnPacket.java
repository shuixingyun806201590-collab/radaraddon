package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** S2C：吊舱/本机刚射出的弹药；entityId<0 表示该 uuid 已炸，从花名册删除。 */
public class LaserPodMunitionSpawnPacket {
    public final int entityId;
    public final UUID entityUuid;

    public LaserPodMunitionSpawnPacket(int entityId, UUID entityUuid) {
        this.entityId = entityId;
        this.entityUuid = entityUuid;
    }

    public static void encode(LaserPodMunitionSpawnPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeUUID(p.entityUuid);
    }

    public static LaserPodMunitionSpawnPacket decode(FriendlyByteBuf buf) {
        return new LaserPodMunitionSpawnPacket(buf.readVarInt(), buf.readUUID());
    }

    public static void handle(LaserPodMunitionSpawnPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("laserPodMunitionSpawn", LaserPodMunitionSpawnPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
