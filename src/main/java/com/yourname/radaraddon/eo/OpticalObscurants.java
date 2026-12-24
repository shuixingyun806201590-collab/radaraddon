package com.yourname.radaraddon.eo;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class OpticalObscurants {
    private static final String BORN = "radaraddonEoSmokeBorn";
    private static final Map<ServerLevel, OpticalSmokeField> LEVELS = new IdentityHashMap<>();
    private OpticalObscurants() {}
    public static void smoke(Entity cloud, int age) {
        if (!(cloud.level() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)) return;
        int elapsed = age(cloud, age);
        long now = level.getGameTime(), born = cloud.getPersistentData().getLong(BORN);
        if (elapsed >= 320) { OpticalSmokeField f=LEVELS.get(level);if(f!=null)f.remove(cloud.getUUID());return; }
        field(level).put(new OpticalSmokeVolume(cloud.getUUID(), cloud.position().add(0, 2, 0), 8, born, born + 320, false));
    }
    /** Persist birth once; unloading/reloading the cloud cannot restart optical or visual life. */
    public static int age(Entity cloud, int legacyAge) {
        if (!(cloud.level() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)) return legacyAge;
        long now=level.getGameTime();var tag=cloud.getPersistentData();
        if (!tag.contains(BORN) || tag.getLong(BORN)>now) tag.putLong(BORN,now-Math.max(0,legacyAge));
        return (int)Math.min(320,Math.max(legacyAge,now-tag.getLong(BORN)));
    }
    /** Reinstall the original expiry when loading an infantry smoke screen. */
    public static void screen(ServerLevel level, UUID id, Vec3 at, long born, long expires) {
        if (VsPhysics.isLiveLevel(level)) field(level).put(new OpticalSmokeVolume(id, at, 6, born, expires, false));
    }
    public static void fire(ServerLevel level, BlockPos pos) {
        if (!VsPhysics.isLiveLevel(level)) return;
        long now = level.getGameTime(); Vec3 point = Vec3.atCenterOf(pos);
        Object ship = VsPhysics.shipAt(level, pos);
        if (ship != null) point = VsPhysics.pointToWorld(ship, point, false);
        if (point != null) field(level).put(new OpticalSmokeVolume(new UUID(0, pos.asLong()), point.add(0, 2, 0), 3, now - 60, now + 30, true));
    }
    public static double transmission(ServerLevel level, Vec3 a, Vec3 b, OpticalChannel channel) {
        OpticalSmokeField f = LEVELS.get(level); return f == null ? 1 : f.transmission(a, b, channel, level.getGameTime());
    }
    public static void tick(ServerLevel level) { OpticalSmokeField f = LEVELS.get(level); if (f != null) f.expire(level.getGameTime()); }
    public static void clear(ServerLevel level) { LEVELS.remove(level); }
    public static void clearAll() { LEVELS.clear(); }
    private static OpticalSmokeField field(ServerLevel level) { return LEVELS.computeIfAbsent(level, unused -> new OpticalSmokeField()); }
}
