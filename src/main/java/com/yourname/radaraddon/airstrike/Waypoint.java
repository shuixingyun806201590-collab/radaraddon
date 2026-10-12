package com.yourname.radaraddon.airstrike;

import net.minecraft.world.phys.Vec3;

/**
 * 航点——中队的移动目标
 *
 * 设计借鉴MC RTS Carrier：
 * - 中队携带最多5个航点，依次执行
 * - 到达一个航点后remove，自动去下一个
 * - 到达最后一个航点后原地盘旋
 * - 可以标记为攻击航点（预留）
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/airstrike/Waypoint.java
 */
public final class Waypoint {

    public final double x, y, z;
    public final boolean attack;

    public Waypoint(double x, double y, double z, boolean attack) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.attack = attack;
    }

    public Waypoint(double x, double y, double z) {
        this(x, y, z, false);
    }

    public Vec3 toVec3() {
        return new Vec3(x, y, z);
    }

    public double distanceTo(double px, double py, double pz) {
        double dx = x - px;
        double dy = y - py;
        double dz = z - pz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override
    public String toString() {
        return String.format("WP[%.0f,%.0f,%.0f%s]", x, y, z, attack ? ",A" : "");
    }
}
