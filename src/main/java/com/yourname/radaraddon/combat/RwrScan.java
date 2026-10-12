package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.guidance.aam.MissDistance;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * RWR 统一判定：只报敌方来袭弹药 / 敌方雷达照射，不报玩家、烟花、本舰外向弹。
 */
public final class RwrScan {

    public record Contact(Entity entity, int sector8) {}

    private RwrScan() {}

    /** 索引/告警都排除：玩家、烟花助推、箔条、拦截弹。 */
    public static boolean isClutter(Entity e) {
        if (e == null || !e.isAlive() || e.isRemoved()) return true;
        if (BreadMissileVsSafety.isFlameProjectile(e) || BreadMissileVsSafety.isDecoyProjectile(e)) return true;
        if (e instanceof Player || e instanceof FireworkRocketEntity) return true;
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        String path = key != null ? key.getPath().toLowerCase() : "";
        String cn = e.getClass().getSimpleName().toLowerCase();
        if (path.contains("firework") || cn.contains("firework")) return true;
        if (path.contains("countermeasure") || cn.contains("countermeasure")) return true;
        if (path.contains("chaff") || cn.contains("chaff")) return true;
        return IncomingMunitionFilter.isInterceptor(e);
    }

    /** 是否应当进入 {@link ActiveMissileIndex}（出生时）。 */
    public static boolean shouldIndex(Entity e) {
        return isMunition(e);
    }

    public static boolean isMunition(Entity e) {
        if (isClutter(e)) return false;
        if (ApsInterceptorGuidance.isValidThreat(e)) return true;
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        String path = key != null ? key.toString().toLowerCase() : "";
        String cn = e.getClass().getName().toLowerCase();
        String combined = path + " " + cn;
        if (combined.contains("shrapnel") || combined.contains("fragment") || combined.contains("debris")
                || combined.contains("foil") || combined.contains("wariumfrag") || combined.contains("warium_frag")) {
            return false;
        }
        return combined.contains("missile") || combined.contains("tanshe")
                || combined.contains("agm") || combined.contains("cruise")
                || combined.contains("jdam") || combined.contains("torpedo")
                || combined.contains("nuke") || combined.contains("nuclear")
                || combined.contains("guidedshell") || combined.contains("antitank")
                || combined.contains("antiair") || combined.contains("bombitem")
                || combined.contains("clusterbomb") || (combined.contains("rocket") && !combined.contains("firework"));
    }

    public static double hullHalf(ServerLevel level, long ownShipId) {
        if (level != null && ownShipId != 0L) {
            var opt = VsShipCache.get(level, ownShipId);
            if (opt.isPresent()) {
                var s = opt.get();
                return Math.max(s.dx(), Math.max(s.dz(), s.dy())) * 0.55 + 16.0;
            }
        }
        return 48.0;
    }

    public static Vec3 ownVel(ServerLevel level, long ownShipId) {
        if (level == null || ownShipId == 0L) return Vec3.ZERO;
        return VsShipCache.get(level, ownShipId)
                .map(s -> s.vel() != null ? s.vel() : Vec3.ZERO)
                .orElse(Vec3.ZERO);
    }

    /**
     * 锁定本舰、或几何上朝本舰飞来（CPA 进船体包络）。爬升段仍认 {@code target_ship}。
     */
    public static boolean inboundToSelf(ServerLevel level, long ownShipId, Vec3 ownPos, Vec3 ownVel,
                                        double hullHalf, Entity e) {
        if (e == null || ownPos == null) return false;
        long tid = e.getPersistentData().getLong("target_ship");
        if (tid == 0L) tid = e.getPersistentData().getLong("ai_target_ship");
        if (ownShipId != 0L && tid == ownShipId) return true;

        Vec3 ev = e.getDeltaMovement();
        if (ownVel == null) ownVel = Vec3.ZERO;
        MissDistance.Cpa cpa = MissDistance.compute(e.position(), ev, ownPos, ownVel);
        double dist = e.position().distanceTo(ownPos);
        Vec3 toOwn = ownPos.subtract(e.position());
        double closingSpd = 0.0;
        if (toOwn.lengthSqr() > 1.0 && ev != null) {
            closingSpd = -ev.dot(toOwn.normalize());
        }
        boolean geometry = cpa.closing() && Double.isFinite(cpa.missMeters()) && cpa.missMeters() <= hullHalf * 1.4;
        boolean fastAtUs = closingSpd > 0.45 && dist < CombatRangeConfig.ESM_MISSILE
                && Double.isFinite(cpa.missMeters()) && cpa.missMeters() < hullHalf * 1.6;
        return geometry || fastAtUs;
    }

    @Nullable
    public static Contact nearestInbound(ServerLevel level, long ownShipId, Vec3 ownPos, double range) {
        if (level == null || ownPos == null) return null;
        Vec3 vel = ownVel(level, ownShipId);
        double hull = hullHalf(level, ownShipId);
        Entity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (var entry : ActiveMissileIndex.query(level, ownPos, range)) {
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, entry.id());
            if (e == null || !e.isAlive() || e.isRemoved()) continue;
            if (!isMunition(e)) continue;
            if (IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, ownPos, e)) continue;
            if (!inboundToSelf(level, ownShipId, ownPos, vel, hull, e)) continue;
            double d = e.position().distanceToSqr(ownPos);
            if (d >= nearestDist) continue;
            nearestDist = d;
            nearest = e;
        }
        if (nearest == null) return null;
        Vec3 to = nearest.position().subtract(ownPos);
        return new Contact(nearest, sector8(Math.toDegrees(Math.atan2(to.z, to.x))));
    }

    public static int sector8(double bearingDeg) {
        double a = (bearingDeg + 360.0) % 360.0;
        return (int) ((a + 22.5) / 45.0) % 8;
    }
}
