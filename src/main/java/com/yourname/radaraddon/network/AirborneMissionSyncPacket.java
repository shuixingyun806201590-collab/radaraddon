package com.yourname.radaraddon.network;

import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.airborne.AirbornePgMission;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 精确制导任务 S2C。 */
public class AirborneMissionSyncPacket {
    public final BlockPos fcrPos;
    public final byte selectedId;
    public final boolean hasBind;
    public final BlockPos bindRack;
    public final float ownAlt;
    public final float maxRange;
    public final List<AirbornePgMission> missions;

    public AirborneMissionSyncPacket(BlockPos fcrPos, byte selectedId, BlockPos bindRack,
                                     float ownAlt, float maxRange, List<AirbornePgMission> missions) {
        this.fcrPos = fcrPos;
        this.selectedId = selectedId;
        this.hasBind = bindRack != null;
        this.bindRack = bindRack != null ? bindRack : BlockPos.ZERO;
        this.ownAlt = ownAlt;
        this.maxRange = maxRange;
        this.missions = missions != null ? missions : List.of();
    }

    public static AirborneMissionSyncPacket from(BlockPos fcrPos, AirbornePgBoard board) {
        return new AirborneMissionSyncPacket(fcrPos, board.selectedId, board.bindRack,
                board.ownAlt, board.maxRange, new ArrayList<>(board.missions));
    }

    public static void encode(AirborneMissionSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeByte(p.selectedId);
        buf.writeBoolean(p.hasBind);
        if (p.hasBind) buf.writeBlockPos(p.bindRack);
        buf.writeFloat(p.ownAlt);
        buf.writeFloat(p.maxRange);
        buf.writeByte(Math.min(AirbornePgMission.MAX_MISSIONS, p.missions.size()));
        int n = Math.min(AirbornePgMission.MAX_MISSIONS, p.missions.size());
        for (int i = 0; i < n; i++) p.missions.get(i).encode(buf);
    }

    public static AirborneMissionSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos fcr = buf.readBlockPos();
        byte sel = buf.readByte();
        boolean hb = buf.readBoolean();
        BlockPos bind = hb ? buf.readBlockPos() : null;
        float alt = buf.readFloat();
        float range = buf.readFloat();
        int n = buf.readUnsignedByte();
        List<AirbornePgMission> list = new ArrayList<>(n);
        for (int i = 0; i < n && i < AirbornePgMission.MAX_MISSIONS; i++) {
            list.add(AirbornePgMission.decode(buf));
        }
        return new AirborneMissionSyncPacket(fcr, sel, bind, alt, range, list);
    }

    public static void handle(AirborneMissionSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("airborneMissionSync", AirborneMissionSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
