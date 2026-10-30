package com.yourname.radaraddon.guidance;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * JDAM 坐标制导：抵消箭矢重力滞后，末端再压向落点，避免提前接地几十格。
 */
public final class JdamGpsSteer {

    private static final double CMD_SPEED = 2.6;
    /** AbstractArrow 下一 tick 先重力再位移，指令要预加。 */
    private static final double ARROW_GRAVITY = 0.05;
    private static final double FOV_DEG = 95.0;

    private JdamGpsSteer() {}

    public static boolean coordMode(Entity bomb) {
        return bomb != null && bomb.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F");
    }

    public static void steer(Entity bomb) {
        if (bomb == null) return;
        var nbt = bomb.getPersistentData();
        steerTo(bomb, nbt.getDouble("target_x"), nbt.getDouble("target_y"), nbt.getDouble("target_z"));
    }

    public static void steerTo(Entity bomb, double tx, double ty, double tz) {
        if (bomb == null) return;
        // Only virtual AI JDAM2: BombAero interprets this as fin-limited direction,
        // not the old fixed-speed pursuit (which spoils an otherwise correct toss).
        if (bomb instanceof com.yourname.radaraddon.bread.entity.Jdam2TansheEntity
                && bomb.getPersistentData().getBoolean("ai_controlled")) {
            Vec3 p = bomb.position(), v = bomb.getDeltaMovement();
            var d = com.yourname.radaraddon.ai.tac.GaBombGuide.direction(
                    new com.yourname.radaraddon.ai.tac.TacV(p.x,p.y,p.z),
                    new com.yourname.radaraddon.ai.tac.TacV(v.x,v.y,v.z),
                    new com.yourname.radaraddon.ai.tac.TacV(tx,ty,tz));
            if (d != null) bomb.setDeltaMovement(d.x*v.length(), d.y*v.length(), d.z*v.length());
            return;
        }
        double dx = tx - bomb.getX();
        double dz = tz - bomb.getZ();
        double horiz = Math.hypot(dx, dz);
        double dy = ty - bomb.getY();
        if (horiz > 10.0) {
            dy += Math.min(12.0, horiz * 0.08);
        }
        double dis = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dis < 0.4) return;

        Vec3 vel = bomb.getDeltaMovement();
        double speed = vel.length();
        Vec3 dir = new Vec3(dx / dis, dy / dis, dz / dis);
        Vec3 desired = dir.scale(CMD_SPEED).add(0.0, ARROW_GRAVITY, 0.0);

        if (speed <= 1.0E-3) {
            bomb.setDeltaMovement(desired);
            return;
        }
        double cos = Mth.clamp(vel.normalize().dot(dir), -1.0, 1.0);
        double angle = Math.toDegrees(Math.acos(cos));
        if (angle > FOV_DEG) return;
        double turn = Math.min(900.0 / Math.max(angle, 1.0), 6.0);
        bomb.setDeltaMovement(vel.add(desired.subtract(vel).scale(1.0 / turn)));
    }
}
