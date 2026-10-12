package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Debug-mode NDJSON for /myship store→retrieve buoyancy. */
public final class MyshipPhysDebugLog {

    private MyshipPhysDebugLog() {}

    public static void log(String hypothesisId, String location, String message, String dataJson) {
        try {
            String inner = dataJson == null || dataJson.isBlank() ? "{}" : dataJson;
            String data = "{\"hyp\":\"" + com.yourname.radaraddon.debug.AgentDebugLog.esc(hypothesisId)
                    + "\",\"inner\":" + inner + "}";
            com.yourname.radaraddon.debug.AgentDebugLog.event(
                    com.yourname.radaraddon.debug.AgentDebugLog.CAT_PHYS,
                    "INFO", "OK", location, message, data, null);
        } catch (Throwable ignored) {
        }
    }

    static double mass(Object ship) {
        try {
            return VsPhysics.mass(ship);
        } catch (Throwable t) {
            return Double.NaN;
        }
    }

    static int floaterAttCount(Object ship) {
        try {
            Class<?> attClz = Class.forName("com.verr1.taov.foundation.vs.attachments.FloaterAttachment");
            Object att = ship.getClass().getMethod("getAttachment", Class.class).invoke(ship, attClz);
            if (att == null) return -1;
            Object n = attClz.getMethod("getFloaterCount").invoke(att);
            return n instanceof Number num ? num.intValue() : -2;
        } catch (Throwable t) {
            return -9;
        }
    }

    static int lastFloaterCount(Object ship) {
        try {
            Class<?> attClz = Class.forName("com.verr1.taov.foundation.vs.attachments.FloaterAttachment");
            Object att = ship.getClass().getMethod("getAttachment", Class.class).invoke(ship, attClz);
            if (att == null) return -1;
            var f = attClz.getDeclaredField("lastFloaterCount");
            f.setAccessible(true);
            return f.getInt(att);
        } catch (Throwable t) {
            return -9;
        }
    }

    static double buoyantFactor(double mass, int floaterCount) {
        double m = mass / 1000.0;
        if (m == 0.0) return Double.NaN;
        if (floaterCount < m / 19.0) return 1.0;
        return 1.0 + Math.max(0.0, floaterCount - m / 50.0) / m;
    }

    static String aabbJson(AABB box) {
        if (box == null) return "null";
        return String.format(java.util.Locale.ROOT,
                "{\"min\":[%.2f,%.2f,%.2f],\"max\":[%.2f,%.2f,%.2f],\"dx\":%.1f,\"dy\":%.1f,\"dz\":%.1f}",
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                box.getXsize(), box.getYsize(), box.getZsize());
    }

    static String vecJson(Vec3 v) {
        if (v == null) return "null";
        return String.format(java.util.Locale.ROOT, "[%.3f,%.3f,%.3f]", v.x, v.y, v.z);
    }

    public static String shipSnap(Object ship) {
        long id = VS2ReflectionHelper.getShipId(ship);
        double m = mass(ship);
        int fc = floaterAttCount(ship);
        int last = lastFloaterCount(ship);
        AABB world = VS2ReflectionHelper.getShipAABB(ship);
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
        double yaw = VS2ReflectionHelper.getShipYawRadians(ship);
        return "{\"id\":" + id
                + ",\"mass\":" + fmt(m)
                + ",\"floaterAtt\":" + fc
                + ",\"lastFloater\":" + last
                + ",\"factorEst\":" + fmt(buoyantFactor(m, Math.max(0, fc)))
                + ",\"yaw\":" + fmt(yaw)
                + ",\"pos\":" + vecJson(pos)
                + ",\"vel\":" + vecJson(vel)
                + ",\"worldAabb\":" + aabbJson(world)
                + ",\"yardAabb\":" + aabbJson(yard) + "}";
    }

    public static void logHover(String hypothesisId, String location, String message,
                                Object ship, int sea, int originY, int lowestSolidY, int delay) {
        AABB world = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
        double aabbMinY = world == null ? Double.NaN : world.minY;
        log(hypothesisId, location, message,
                "{\"delay\":" + delay
                        + ",\"sea\":" + sea
                        + ",\"originY\":" + originY
                        + ",\"lowestSolidY\":" + lowestSolidY
                        + ",\"aabbMinY\":" + fmt(aabbMinY)
                        + ",\"hoverAboveSea\":" + fmt(aabbMinY - sea)
                        + ",\"keelAboveSea\":" + fmt((double) lowestSolidY - sea)
                        + ",\"snap\":" + shipSnap(ship) + "}");
    }

    public static String fmt(double v) {
        if (Double.isNaN(v)) return "null";
        if (Double.isInfinite(v)) return (v > 0 ? "1e999" : "-1e999");
        return String.format(java.util.Locale.ROOT, "%.6f", v);
    }
}
