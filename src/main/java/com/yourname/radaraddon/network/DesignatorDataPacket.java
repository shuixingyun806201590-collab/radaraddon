package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.DesignatorTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class DesignatorDataPacket {
    public final BlockPos pos;
    public final List<DesignatorTarget> targets;
    public final long designatedShipId;
    public final Vec3 designatedPos;
    public final Vec3 radarWorldPos;
    public final boolean isManualTarget;

    public DesignatorDataPacket(BlockPos pos, List<DesignatorTarget> targets,
                                long designatedShipId, Vec3 designatedPos, Vec3 radarWorldPos, boolean isManualTarget) {
        this.pos = pos;
        this.targets = targets;
        this.designatedShipId = designatedShipId;
        this.designatedPos = designatedPos;
        this.radarWorldPos = radarWorldPos;
        this.isManualTarget = isManualTarget;
    }

    public static void encode(DesignatorDataPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeLong(pkt.designatedShipId);
        buf.writeDouble(pkt.designatedPos.x);
        buf.writeDouble(pkt.designatedPos.y);
        buf.writeDouble(pkt.designatedPos.z);
        buf.writeDouble(pkt.radarWorldPos.x);
        buf.writeDouble(pkt.radarWorldPos.y);
        buf.writeDouble(pkt.radarWorldPos.z);
        buf.writeBoolean(pkt.isManualTarget);
        buf.writeInt(pkt.targets.size());
        for (var t : pkt.targets) {
            buf.writeLong(t.shipId());
            buf.writeDouble(t.pos().x); buf.writeDouble(t.pos().y()); buf.writeDouble(t.pos().z());
            buf.writeDouble(t.vel().x()); buf.writeDouble(t.vel().y()); buf.writeDouble(t.vel().z());
            buf.writeDouble(t.maxDim());
            buf.writeDouble(t.distance());
        }
    }

    public static DesignatorDataPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        long designatedShipId = buf.readLong();
        Vec3 designatedPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 radarWorldPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        boolean isManualTarget = buf.readBoolean();
        int count = buf.readInt();
        List<DesignatorTarget> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long shipId = buf.readLong();
            Vec3 p = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 v = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double maxDim = buf.readDouble();
            double distance = buf.readDouble();
            list.add(new DesignatorTarget(shipId, p, v, maxDim, distance));
        }
        return new DesignatorDataPacket(pos, list, designatedShipId, designatedPos, radarWorldPos, isManualTarget);
    }

    public static void handle(DesignatorDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("designatorData", DesignatorDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}