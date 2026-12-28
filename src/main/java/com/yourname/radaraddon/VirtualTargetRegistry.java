package com.yourname.radaraddon;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class VirtualTargetRegistry {
    private static final Map<ResourceKey<Level>, Map<Long, VirtualTarget>> REGISTRY = new ConcurrentHashMap<>();

    public static final class VirtualTarget {
        public final long id;
        public final BlockPos radarPos;
        public final Vec3 worldPos;
        public final Vec3 vel;
        public final long createTick;

        public VirtualTarget(long id, BlockPos radarPos, Vec3 worldPos, Vec3 vel, long createTick) {
            this.id = id;
            this.radarPos = radarPos;
            this.worldPos = worldPos;
            this.vel = vel != null ? vel : Vec3.ZERO;
            this.createTick = createTick;
        }

        public long id() {
            return id;
        }

        public BlockPos radarPos() {
            return radarPos;
        }

        public Vec3 worldPos() {
            return worldPos;
        }

        public Vec3 vel() {
            return vel;
        }

        public long createTick() {
            return createTick;
        }
    }

    public static long createVirtualTarget(ServerLevel level, BlockPos radarPos, Vec3 worldPos) {
        return createVirtualTarget(level, radarPos, worldPos, Vec3.ZERO);
    }

    public static long createVirtualTarget(ServerLevel level, BlockPos radarPos, Vec3 worldPos, Vec3 vel) {
        Map<Long, VirtualTarget> map = REGISTRY.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        long id;
        do {
            id = generateNaturalId(level);
        } while (map.containsKey(id));
        map.put(id, new VirtualTarget(id, radarPos, worldPos, vel, level.getGameTime()));
        return id;
    }

    // 10~9999 加权随机，三位数 100-999 占 70%
    private static long generateNaturalId(ServerLevel level) {
        int roll = level.random.nextInt(100);
        if (roll < 70) {
            return 100L + level.random.nextInt(900);   // 100~999
        } else if (roll < 90) {
            return 10L + level.random.nextInt(90);     // 10~99
        } else {
            return 1000L + level.random.nextInt(9000);  // 1000~9999
        }
    }

    public static Optional<VirtualTarget> get(ServerLevel level, long id) {
        var proxy=com.yourname.radaraddon.farshell.FarTargets.get(level,id);
        if(proxy!=null)return Optional.of(new VirtualTarget(id,BlockPos.containing(proxy.center),proxy.center,proxy.velocity.scale(20),level.getGameTime()));
        if (id < 10) return Optional.empty();
        Map<Long, VirtualTarget> map = REGISTRY.get(level.dimension());
        if (map == null) return Optional.empty();
        VirtualTarget vt = map.get(id);
        if (vt == null) return Optional.empty();
        if (level.getGameTime() - vt.createTick() > 6000) {
            map.remove(id);
            return Optional.empty();
        }
        return Optional.of(vt);
    }

    public static Optional<Vec3> getPos(ServerLevel level, long id) {
        return get(level, id).map(VirtualTarget::worldPos);
    }

    public static void updatePos(ServerLevel level, long id, Vec3 newPos) {
        Map<Long, VirtualTarget> map = REGISTRY.get(level.dimension());
        if (map == null) return;
        VirtualTarget vt = map.get(id);
        if (vt == null) return;
        map.put(id, new VirtualTarget(id, vt.radarPos(), newPos, vt.vel(), vt.createTick()));
    }

    public static void updateKinematics(ServerLevel level, long id, Vec3 newPos, Vec3 vel) {
        Map<Long, VirtualTarget> map = REGISTRY.get(level.dimension());
        if (map == null) return;
        VirtualTarget vt = map.get(id);
        if (vt == null) return;
        map.put(id, new VirtualTarget(id, vt.radarPos(), newPos, vel, vt.createTick()));
    }

    public static Optional<Vec3> getVel(ServerLevel level, long id) {
        return get(level, id).map(VirtualTarget::vel);
    }

    public static void cleanup(ServerLevel level) {
        Map<Long, VirtualTarget> map = REGISTRY.get(level.dimension());
        if (map == null) return;
        long now = level.getGameTime();
        map.entrySet().removeIf(e -> now - e.getValue().createTick() > 6000);
    }
}