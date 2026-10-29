package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.display.SensorFeedWatchRegistry;
import com.yourname.radaraddon.radar.SensorIdlePower;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：玩家正在看墙屏绑定的传感器，登记观众并立刻推一帧。 */
public class WatchSensorFeedPacket {
    public final BlockPos sourcePos;

    public WatchSensorFeedPacket(BlockPos sourcePos) {
        this.sourcePos = sourcePos;
    }

    public static void encode(WatchSensorFeedPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.sourcePos);
    }

    public static WatchSensorFeedPacket decode(FriendlyByteBuf buf) {
        return new WatchSensorFeedPacket(buf.readBlockPos());
    }

    public static void handle(WatchSensorFeedPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || p.sourcePos == null) return;
            if (!NetworkGuards.requireNearBlock(player, p.sourcePos, NetworkGuards.SENSOR_WATCH_RANGE)) return;
            SensorIdlePower.wake(player.level(), p.sourcePos);
            SensorFeedWatchRegistry.watch(player, p.sourcePos);
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(player.level(), p.sourcePos);
            if (be instanceof SearchRadarBlockEntity radar) {
                radar.syncToPlayer(player);
            } else if (be instanceof SonarBlockEntity sonar) {
                sonar.syncToPlayer(player);
            } else if (be instanceof TrackingRadarBlockEntity track) {
                track.syncToPlayer(player);
            } else if (be instanceof AirborneRadarBlockEntity air) {
                air.syncToPlayer(player);
            } else if (be instanceof com.yourname.radaraddon.console.ConsoleCoreBlockEntity core) {
                // PL-008 D3b：操作台 CRT 观众（键 = 核心坐标）
                core.radar().syncToPlayer(player);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
