package com.yourname.radaraddon.carrier;

import net.minecraft.world.phys.Vec3;

/** 起飞航迹；着舰改为 Session 内运动学，不再造五边折线。 */
public final class CarrierPattern {

    public final Vec3 origin;
    public final Vec3 F;
    public final Vec3 R;
    public final float deckYaw;
    public final double deckY;

    public CarrierPattern(Vec3 origin, Vec3 forward, Vec3 right, float deckYaw) {
        this.origin = origin;
        this.F = forward.normalize();
        this.R = right.normalize();
        this.deckYaw = deckYaw;
        this.deckY = origin.y;
    }

    public Vec3 local(double along, double right, double up) {
        return origin.add(F.scale(along)).add(R.scale(right)).add(0, up, 0);
    }

    public double alongOf(Vec3 world) {
        Vec3 d = world.subtract(origin);
        return d.x * F.x + d.z * F.z;
    }

    public double rightOf(Vec3 world) {
        Vec3 d = world.subtract(origin);
        return d.x * R.x + d.z * R.z;
    }

    public CarrierPath buildLaunchPath(Vec3 slotPos, double bowAlong) {
        double deckUp = Math.max(0.05, slotPos.y - deckY);
        double climbH = CarrierConfig.CLIMB_HEIGHT;
        double orbitUp = CarrierConfig.ORBIT_ALT;

        double c0 = bowAlong + CarrierConfig.GROUND_ROLL_DIST;
        Vec3 merge = local(bowAlong, 0, deckUp);
        Vec3 rollEnd = local(c0, 0, deckUp);
        Vec3 c1 = local(c0 + CarrierConfig.CLIMB_DIST * 0.25, 0, deckUp + climbH * 0.06);
        Vec3 c2 = local(c0 + CarrierConfig.CLIMB_DIST * 0.50, 0, deckUp + climbH * 0.25);
        Vec3 c3 = local(c0 + CarrierConfig.CLIMB_DIST * 0.75, 0, deckUp + climbH * 0.55);
        Vec3 c4 = local(c0 + CarrierConfig.CLIMB_DIST, 0, deckUp + climbH);
        Vec3 levelEnd = local(c0 + CarrierConfig.CLIMB_DIST + CarrierConfig.LEVEL_DIST, 0,
                Math.max(deckUp + climbH, orbitUp * 0.9));

        return CarrierPath.builder()
                .moveTo(slotPos)
                .lineTo(merge)
                .lineTo(rollEnd)
                .lineTo(c1)
                .lineTo(c2)
                .lineTo(c3)
                .lineTo(c4)
                .lineTo(levelEnd)
                .turn(CarrierConfig.JOIN_ARC_R, CarrierConfig.JOIN_SWEEP_DEG, deckY + orbitUp, F)
                .build();
    }
}
