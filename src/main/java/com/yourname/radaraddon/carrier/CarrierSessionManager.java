package com.yourname.radaraddon.carrier;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 多航母：一方块一会话。命令无方块时走「最近指挥台」或临时会话。
 */
public final class CarrierSessionManager {

    public record Key(ResourceLocation dim, BlockPos pos) {
        public static Key of(ServerLevel level, BlockPos pos) {
            return new Key(level.dimension().location(), pos.immutable());
        }
    }

    private static final Map<Key, CarrierSession> BY_BLOCK = new ConcurrentHashMap<>();
    /** /carrier 命令临时会话（无方块） */
    private static CarrierSession commandEphemeral;
    private static final AtomicInteger NEXT_SESSION_ID = new AtomicInteger(1);

    private CarrierSessionManager() {}

    public static int allocSessionId() {
        return NEXT_SESSION_ID.getAndIncrement();
    }

    public static CarrierSession forBlock(ServerLevel level, BlockPos pos) {
        Key key = Key.of(level, pos);
        return BY_BLOCK.computeIfAbsent(key, k -> new CarrierSession(allocSessionId(), k));
    }

    public static CarrierSession getIfPresent(ServerLevel level, BlockPos pos) {
        return BY_BLOCK.get(Key.of(level, pos));
    }

    public static CarrierSession getIfPresent(Key key) {
        return BY_BLOCK.get(key);
    }

    /** 命令：优先附近指挥台绑定会话，否则临时会话 */
    public static CarrierSession forCommands(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        CarrierSession nearest = findNearestBound(level, player.position(), 64);
        if (nearest != null) return nearest;
        if (commandEphemeral == null) {
            commandEphemeral = new CarrierSession(allocSessionId(), null);
        }
        return commandEphemeral;
    }

    public static CarrierSession findNearestBound(ServerLevel level, Vec3 at, double range) {
        CarrierSession best = null;
        double bestD = range * range;
        ResourceLocation dim = level.dimension().location();
        for (var e : BY_BLOCK.entrySet()) {
            if (!e.getKey().dim().equals(dim)) continue;
            CarrierSession s = e.getValue();
            if (!s.isActive()) continue;
            double d = at.distanceToSqr(Vec3.atCenterOf(e.getKey().pos()));
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    public static void removeBlock(ServerLevel level, BlockPos pos, MinecraftServer server) {
        CarrierSession s = BY_BLOCK.remove(Key.of(level, pos));
        if (s != null) {
            s.clearAndNotify(server);
        }
    }

    public static void tickAll(MinecraftServer server) {
        for (CarrierSession s : BY_BLOCK.values()) {
            s.serverTick(server);
        }
        if (commandEphemeral != null && commandEphemeral.isActive()) {
            commandEphemeral.serverTick(server);
        }
        GhostAircraftRegistry.rebuildFromSessions(allActive(), server);
    }

    public static Collection<CarrierSession> allActive() {
        List<CarrierSession> list = new ArrayList<>(BY_BLOCK.values());
        if (commandEphemeral != null && commandEphemeral.isActive()) {
            list.add(commandEphemeral);
        }
        return list;
    }

    /** 关服：先在各会话自己的维度上释放投弹区块票，再清静态表（集成服换存档会带过去） */
    public static void shutdown(MinecraftServer server) {
        for (CarrierSession s : BY_BLOCK.values()) {
            s.releaseChunkLeases(server);
        }
        if (commandEphemeral != null) {
            commandEphemeral.releaseChunkLeases(server);
        }
        BY_BLOCK.clear();
        commandEphemeral = null;
        GhostAircraftRegistry.rebuildFromSessions(List.of(), server);
    }

    public static void clearCommandEphemeral(MinecraftServer server) {
        if (commandEphemeral != null) {
            commandEphemeral.clearAndNotify(server);
            commandEphemeral = null;
        }
    }
}
