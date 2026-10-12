package com.yourname.radaraddon.ew;

import net.minecraft.world.phys.Vec3;

/** EA 受害区：球罩或从吊舱打出的压制束。顶层类，禁止 JammingRegistry 内部 record。 */
public final class EwJamSpot {
    public final long jammerShipId;
    public final double x;
    public final double y;
    public final double z;
    public final double radius;
    public final float power;
    public final long expireTick;
    public final double ox;
    public final double oy;
    public final double oz;
    public final double halfDeg;
    public final double length;

    public EwJamSpot(long jammerShipId, double x, double y, double z, double radius, float power, long expireTick) {
        this(jammerShipId, x, y, z, radius, power, expireTick, x, y, z, 0, radius);
    }

    public EwJamSpot(long jammerShipId, double x, double y, double z, double radius, float power, long expireTick,
                     double ox, double oy, double oz, double halfDeg, double length) {
        this.jammerShipId = jammerShipId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = Math.max(1.0, radius);
        this.power = Math.max(0f, power);
        this.expireTick = expireTick;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.halfDeg = Math.max(0.0, halfDeg);
        this.length = Math.max(1.0, length);
    }

    public boolean isBeam() {
        return halfDeg >= 0.5;
    }

    public boolean covers(Vec3 worldPos, long now) {
        if (worldPos == null || now > expireTick) return false;
        if (!isBeam()) {
            double dx = worldPos.x - x;
            double dy = worldPos.y - y;
            double dz = worldPos.z - z;
            return dx * dx + dy * dy + dz * dz <= radius * radius;
        }
        double dx = worldPos.x - ox;
        double dy = worldPos.y - oy;
        double dz = worldPos.z - oz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 4.0) return true;
        if (dist > length) return false;
        double ax = x - ox;
        double ay = y - oy;
        double az = z - oz;
        double alen = Math.sqrt(ax * ax + ay * ay + az * az);
        if (alen < 1e-4) return dist <= radius;
        double cos = (dx * ax + dy * ay + dz * az) / (dist * alen);
        double need = Math.cos(Math.toRadians(halfDeg));
        return cos >= need;
    }
}
