package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AIArtilleryBlockEntity;
import com.yourname.radaraddon.block.entity.AIMissileBlockEntity;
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

public class RequestSyncPacket {
    public final BlockPos pos;

    public RequestSyncPacket(BlockPos pos) {
        this.pos = pos;
    }

    public static void encode(RequestSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
    }

    public static RequestSyncPacket decode(FriendlyByteBuf buf) {
        return new RequestSyncPacket(buf.readBlockPos());
    }

    public static void handle(RequestSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.serverLevel();
            // 先节流，再做任何世界访问
            if (!NetworkPacketThrottle.allowRequestSync(sender, pkt.pos, level.getGameTime(), 10L)) return;
            BlockEntity be = lookupSensor(sender, pkt.pos);
            if (be == null && sender.containerMenu instanceof com.yourname.radaraddon.menu.AirborneRadarMenu openMenu) {
                BlockPos real = openMenu.getBlockPos();
                if (real != null && !real.equals(pkt.pos)) be = lookupSensor(sender, real);
            }
            // 兜底 getBlockEntity：只在已加载区块、且坐标本身在玩家可操作距离内（不远程拉块）
            if (be == null && Math.abs(pkt.pos.getX()) < 100_000 && Math.abs(pkt.pos.getZ()) < 100_000
                    && level.hasChunkAt(pkt.pos)
                    && NetworkGuards.allowSensorC2S(sender, pkt.pos)) {
                try {
                    be = level.getBlockEntity(pkt.pos);
                } catch (Throwable t) {
                    return;
                }
            }
            if (be == null) {
                noteMiss(pkt.pos);
                return;
            }
            net.minecraft.world.level.Level owner = be.getLevel() != null ? be.getLevel() : level;
            boolean menuThis = sender.containerMenu instanceof com.yourname.radaraddon.menu.AirborneRadarMenu radarMenu
                    && (pkt.pos.equals(radarMenu.getBlockPos())
                    || be instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity);
            boolean near = menuThis
                    || com.yourname.radaraddon.vs2.ShipBlockAccess.isPlayerNear(
                    sender, owner, be.getBlockPos(), NetworkGuards.SENSOR_WATCH_RANGE)
                    || com.yourname.radaraddon.vs2.ShipBlockAccess.isPlayerNear(
                    sender, sender.level(), be.getBlockPos(), NetworkGuards.SENSOR_WATCH_RANGE)
                    || NetworkGuards.allowSensorC2S(sender, pkt.pos);
            if (!near) return;
            if (be instanceof TrackingRadarBlockEntity radar) {
                radar.syncToPlayer(sender);
            } else if (be instanceof CoordinateDesignatorBlockEntity designator) {
                designator.forceSync();
            } else if (be instanceof ESMBlockEntity esm) {
                esm.forceSync();
            } else if (be instanceof MissileWarningBlockEntity mwr) {
                mwr.forceSync();
            } else if (be instanceof SearchRadarBlockEntity radar) {
                radar.syncToPlayer(sender);
            } else if (be instanceof AIMissileBlockEntity ai) {
                ai.syncToPlayer(sender);
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity radar) {
                radar.notePictureViewer(sender, pkt.pos);
                radar.syncToPlayer(sender, pkt.pos);
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr) {
                fcr.syncToPlayer(sender);
            } else if (be instanceof AIArtilleryBlockEntity artillery) {
                artillery.syncConfigToClient(sender);
            } else if (be instanceof com.yourname.radaraddon.block.entity.SubmersibleControllerBlockEntity sub) {
                // 潜艇控制器：发送同步包给客户端
                SubmarineSyncPacket packet = new SubmarineSyncPacket(
                        pkt.pos, sub.getTargetAltitude(), sub.getCurrentAltitude(), sub.isConnected(),
                        sub.isEnabled(), sub.isForceReady(), sub.getLastForce(), sub.isBeyondOxygenSealedHint());
                RadarAddonNetwork.INSTANCE.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> sender), packet);
            } else if (be instanceof com.yourname.radaraddon.block.entity.SonarBlockEntity sonar) {
                sonar.syncToPlayer(sender);
            } else if (be instanceof com.yourname.radaraddon.block.entity.AIESMBlockEntity aiEsm) {
                aiEsm.forceSync();
            }
        });
        ctx.get().setPacketHandled(true);
    }

    /** 面板坐标在船坞里。人站在主世界的船上时，主世界的 getBlockEntity 找不到这块雷达。只读已加载区块。 */
    private static BlockEntity lookupSensor(net.minecraft.server.level.ServerPlayer sender, BlockPos pos) {
        BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorFor(sender, pos);
        if (be != null || sender == null || pos == null) return be;
        net.minecraft.server.MinecraftServer server = sender.getServer();
        if (server == null) return null;
        for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
            if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) continue;
            be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, pos);
            if (be != null) return be;
        }
        return radarOnPlayerShip(sender, pos);
    }

    /**
     * 面板送来的是船上的世界坐标。船坞方块不在这个格子上。
     * 只读玩家脚下那艘船的已加载船坞，不对远处调用 getBlockEntity。
     */
    private static BlockEntity radarOnPlayerShip(net.minecraft.server.level.ServerPlayer sender, BlockPos asked) {
        if (sender == null || asked == null) return null;
        net.minecraft.server.level.ServerLevel level = sender.serverLevel();
        if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        Object ship = com.yourname.radaraddon.world.ExistingBlockEntities.playerShip(sender); // seat first: two close jets must not swap radars
        if (ship == null) {
            ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getLoadedShipManagingPos(level, sender.blockPosition());
        }
        if (ship == null) return null;
        net.minecraft.server.level.ServerLevel yard =
                com.yourname.radaraddon.vs2.VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yard == null) yard = level;
        BlockPos yardPos = com.yourname.radaraddon.vs2.VS2ReflectionHelper.worldToShipyard(ship, asked);
        BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(yard, yardPos);
        if (be instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity) return be;
        long sid = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship);
        BlockPos known = com.yourname.radaraddon.airborne.AirborneCrewBus.radarOf(sid);
        if (known == null) return null;
        be = com.yourname.radaraddon.world.ExistingBlockEntities.get(yard, known);
        if (be == null && yard != level) {
            be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, known);
        }
        return be instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity ? be : null;
    }

    /** Last log time per missing position: several stale radars alternated and defeated a "same as last" check
     *  (17k lines in two days of server logs, 10-21). Once a minute per position. */
    private static final java.util.Map<BlockPos, Long> MISSES = new java.util.HashMap<>();

    private static void noteMiss(BlockPos pos) {
        if (pos == null) return;
        long now = System.currentTimeMillis();
        synchronized (MISSES) {
            Long last = MISSES.get(pos);
            if (last != null && now - last < 60_000L) return;
            if (MISSES.size() > 256) MISSES.clear();
            MISSES.put(pos.immutable(), now);
        }
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[AirborneRadar] sync found no block at {}", pos.toShortString());
    }
}