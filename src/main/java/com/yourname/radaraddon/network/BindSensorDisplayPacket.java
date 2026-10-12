package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.AirborneRadarBlock;
import com.yourname.radaraddon.block.SearchRadarBlock;
import com.yourname.radaraddon.block.SonarBlock;
import com.yourname.radaraddon.block.TrackingRadarBlock;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：将墙屏绑定到传感器源。 */
public class BindSensorDisplayPacket {
    public final BlockPos displayPos;
    public final BlockPos sourcePos;
    public final SensorDisplayMode mode;

    public BindSensorDisplayPacket(BlockPos displayPos, BlockPos sourcePos, SensorDisplayMode mode) {
        this.displayPos = displayPos;
        this.sourcePos = sourcePos;
        this.mode = mode == null ? SensorDisplayMode.AUTO : mode;
    }

    public static void encode(BindSensorDisplayPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.displayPos);
        buf.writeBlockPos(p.sourcePos);
        buf.writeUtf(p.mode.getSerializedName());
    }

    public static BindSensorDisplayPacket decode(FriendlyByteBuf buf) {
        return new BindSensorDisplayPacket(buf.readBlockPos(), buf.readBlockPos(),
                SensorDisplayMode.fromString(buf.readUtf()));
    }

    public static void handle(BindSensorDisplayPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            Level level = player.level();
            if (level == null) return;

            // VS：船坞坐标 ≠ 玩家世界坐标
            Vec3 displayWorld = worldCenter(level, p.displayPos);
            if (player.distanceToSqr(displayWorld) > 96 * 96) {
                player.displayClientMessage(Component.literal("§c离显示器太远，无法绑定"), true);
                return;
            }

            BlockState src = level.getBlockState(p.sourcePos);
            Block b = src.getBlock();
            if (!(b instanceof SearchRadarBlock || b instanceof SonarBlock
                    || b instanceof TrackingRadarBlock || b instanceof AirborneRadarBlock
                    || b instanceof com.yourname.radaraddon.block.PeriscopeBlock)) {
                player.displayClientMessage(Component.literal("§c只能绑定雷达/声纳/潜望镜"), true);
                return;
            }
            BlockEntity be = level.getBlockEntity(p.displayPos);
            if (!(be instanceof SensorDisplayBlockEntity display)) return;
            SensorDisplayBlockEntity master = display.resolveMaster();
            if (master == null) master = display;
            if (com.yourname.radaraddon.display.SensorDisplayLinker.bindAndPush(player, master, p.sourcePos)) {
                player.displayClientMessage(Component.literal(
                        "§a已绑定 " + com.yourname.radaraddon.display.SensorDisplayLinker.sensorLabel(level, p.sourcePos)), true);
            }
        });
        ctx.get().setPacketHandled(true);
    }

    private static Vec3 worldCenter(Level level, BlockPos pos) {
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                        ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (w != null) return w;
            }
        }
        return Vec3.atCenterOf(pos);
    }
}
