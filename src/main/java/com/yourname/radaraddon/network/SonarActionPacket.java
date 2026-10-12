package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.display.SensorFeedWatchRegistry;
import com.yourname.radaraddon.menu.SonarMenu;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端声纳操作 */
public class SonarActionPacket {
    public static final int MODE = 0;
    public static final int HYDRO = 1;
    public static final int TRACK = 2;
    public static final int UNTRACK = 3;
    public static final int POWER = 4;
    public static final int SYNC = 5;
    public static final int TERRAIN_SLICE = 6;

    public final BlockPos pos;
    public final int action;
    public final int intArg;
    public final float floatArg;
    public final long longArg;

    public SonarActionPacket(BlockPos pos, int action, int intArg, float floatArg, long longArg) {
        this.pos = pos;
        this.action = action;
        this.intArg = intArg;
        this.floatArg = floatArg;
        this.longArg = longArg;
    }

    public static SonarActionPacket mode(BlockPos pos, SonarBlockEntity.Mode mode) {
        return new SonarActionPacket(pos, MODE, mode.ordinal(), 0, 0);
    }

    public static SonarActionPacket hydro(BlockPos pos, float yaw) {
        return new SonarActionPacket(pos, HYDRO, 0, yaw, 0);
    }

    public static SonarActionPacket track(BlockPos pos, long shipId) {
        return new SonarActionPacket(pos, TRACK, 0, 0, shipId);
    }

    public static SonarActionPacket untrack(BlockPos pos, long shipId) {
        return new SonarActionPacket(pos, UNTRACK, 0, 0, shipId);
    }

    public static SonarActionPacket power(BlockPos pos, boolean on) {
        return new SonarActionPacket(pos, POWER, on ? 1 : 0, 0, 0);
    }

    public static SonarActionPacket sync(BlockPos pos) {
        return new SonarActionPacket(pos, SYNC, 0, 0, 0);
    }

    public static SonarActionPacket terrainSlice(BlockPos pos, float sliceY) {
        return new SonarActionPacket(pos, TERRAIN_SLICE, 0, sliceY, 0);
    }

    public static void encode(SonarActionPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos);
        b.writeVarInt(p.action);
        b.writeVarInt(p.intArg);
        b.writeFloat(p.floatArg);
        b.writeLong(p.longArg);
    }

    public static SonarActionPacket decode(FriendlyByteBuf b) {
        return new SonarActionPacket(b.readBlockPos(), b.readVarInt(), b.readVarInt(), b.readFloat(), b.readLong());
    }

    public static void handle(SonarActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            var l = s.serverLevel();
            boolean menuOk = s.containerMenu instanceof SonarMenu menu
                    && p.pos.equals(menu.getBlockPos());
            boolean watchOk = SensorFeedWatchRegistry.isWatching(s, p.pos)
                    && NetworkGuards.requireNearBlock(s, p.pos, NetworkGuards.SENSOR_WATCH_RANGE);
            if (!menuOk && !watchOk && !ShipBlockAccess.isPlayerNear(s, l, p.pos, 48.0)) return;
            BlockEntity be = l.getBlockEntity(p.pos);
            if (!(be instanceof SonarBlockEntity sonar)) return;
            switch (p.action) {
                case MODE -> {
                    SonarBlockEntity.Mode[] modes = SonarBlockEntity.Mode.values();
                    if (p.intArg >= 0 && p.intArg < modes.length) sonar.setMode(modes[p.intArg]);
                }
                case HYDRO -> sonar.setHydrophoneYaw(p.floatArg);
                case TRACK -> sonar.lockOrToggle(p.longArg);
                case UNTRACK -> sonar.unlock();
                case POWER -> sonar.setPowered(p.intArg != 0);
                case SYNC -> sonar.syncToPlayer(s);
                case TERRAIN_SLICE -> sonar.setTerrainSliceY(p.floatArg);
                default -> {}
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
