package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.firecontrol.FireControlSolution;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 艾布拉姆斯 GPS-LOS：准星/镜头走视线，R 测距后只给炮管叠加超仰。
 */
public final class CannonScopeGps {

    private static final Map<UUID, CannonScopeGpsHold> BY_PLAYER = new ConcurrentHashMap<>();

    private CannonScopeGps() {}

    public static void noteSight(UUID player, @Nullable BlockPos mount, float yaw, float pitch) {
        if (player == null) return;
        CannonScopeGpsHold h = BY_PLAYER.computeIfAbsent(player, k -> new CannonScopeGpsHold());
        h.mount = mount == null ? null : mount.immutable();
        h.sightYaw = yaw;
        h.sightPitch = pitch;
        h.hasSight = true;
    }

    public static float gunPitch(UUID player, float sightPitch) {
        CannonScopeGpsHold h = player == null ? null : BY_PLAYER.get(player);
        float extra = h == null ? 0f : h.superElev;
        return Mth.clamp(sightPitch + extra, -85f, 60f);
    }

    public static float superElevOf(UUID player) {
        CannonScopeGpsHold h = player == null ? null : BY_PLAYER.get(player);
        return h == null ? 0f : h.superElev;
    }

    @Nullable
    public static CannonScopeGpsHold get(UUID player) {
        return player == null ? null : BY_PLAYER.get(player);
    }

    public static void clear(UUID player) {
        if (player != null) BY_PLAYER.remove(player);
    }

    /**
     * 用测距落点算超仰（弹道俯仰 − 几何俯仰），写回该玩家。
     */
    public static float layFromHit(ServerLevel level, UUID player, BlockPos mount, Vec3 gun, Vec3 hit) {
        if (player == null || level == null || mount == null || gun == null || hit == null) return 0f;
        CannonScopeGpsHold h = BY_PLAYER.computeIfAbsent(player, k -> new CannonScopeGpsHold());
        h.mount = mount.immutable();
        float elev = computeSuperElev(level, mount, gun, hit);
        h.superElev = Mth.clamp(elev, -25f, 45f);
        return h.superElev;
    }

    public static float computeSuperElev(ServerLevel level, BlockPos mount, Vec3 gun, Vec3 hit) {
        if (level == null || gun == null || hit == null) return 0f;
        Vec3 delta = hit.subtract(gun);
        double horiz = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        if (horiz < 1.0) horiz = 1.0;
        double geom = Math.toDegrees(Math.atan2(delta.y, horiz));
        MunitionLoadout load = null;
        try {
            load = MunitionProbe.probeMount(level, mount);
        } catch (Throwable ignored) {
        }
        double charge = load == null ? FireControlSolver.DEFAULT_CHARGE : load.charge();
        double gravity = load == null ? FireControlSolver.DEFAULT_GRAVITY : load.gravity();
        double drag = load == null ? FireControlSolver.DEFAULT_DRAG : load.cd();
        boolean quad = load != null && load.quadraticDrag();
        try {
            FireControlSolution sol = FireControlSolver.solveCbc(
                    Vec3.ZERO, Vec3.ZERO, new Vec3(0, delta.y, horiz), Vec3.ZERO,
                    charge, gravity, drag, quad);
            if (sol == null || !sol.ok()) return 0f;
            return (float) (sol.pitchDeg() - geom);
        } catch (Throwable ignored) {
            return 0f;
        }
    }
}
