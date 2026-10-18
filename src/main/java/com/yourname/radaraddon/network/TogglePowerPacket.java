package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class TogglePowerPacket {
    public final BlockPos pos;
    public final boolean powered;

    public TogglePowerPacket(BlockPos pos, boolean powered) {
        this.pos = pos;
        this.powered = powered;
    }

    public static void encode(TogglePowerPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeBoolean(pkt.powered);
    }

    public static TogglePowerPacket decode(FriendlyByteBuf buf) {
        return new TogglePowerPacket(buf.readBlockPos(), buf.readBoolean());
    }

    public static void handle(TogglePowerPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.serverLevel();
            if (!NetworkGuards.allowSensorC2S(sender, pkt.pos)) return;
            if (com.yourname.radaraddon.world.ExistingBlockEntities.sensorFor(sender, pkt.pos)
                    instanceof MissileWarningBlockEntity ecs) {
                ecs.setPowered(pkt.powered);
                return;
            }
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(level, pkt.pos);
            if (be == null) {
                try {
                    be = level.getBlockEntity(pkt.pos);
                } catch (Throwable t) {
                    return;
                }
            }
            if (be == null) return;
            if (be instanceof SearchRadarBlockEntity radar) {
                radar.setPowered(pkt.powered);
            } else if (be instanceof TrackingRadarBlockEntity radar) {
                radar.setPowered(pkt.powered);
            } else if (be instanceof CoordinateDesignatorBlockEntity designator) {
                designator.setPowered(pkt.powered);
            } else if (be instanceof ESMBlockEntity esm) {
                esm.setPowered(pkt.powered);
            } else if (be instanceof com.yourname.radaraddon.block.entity.MissileWarningBlockEntity mwr) {
                mwr.setPowered(pkt.powered);
            } else if (be instanceof com.yourname.radaraddon.block.entity.CounterBatteryRadarBlockEntity cbr) {
                cbr.setPowered(pkt.powered);
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity radar) {
                    radar.setPowered(pkt.powered, true);
                    if (!pkt.powered) radar.unlockAll(level);
                    radar.forceSync();
                    radar.syncToPlayer(sender, pkt.pos);
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr) {
                    fcr.setPowered(pkt.powered, true);
                    fcr.forceSync();
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
