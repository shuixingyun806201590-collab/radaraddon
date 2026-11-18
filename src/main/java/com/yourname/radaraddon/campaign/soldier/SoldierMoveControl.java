package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.Vec3;

/**
 * SOLDIER-ANIM-P (card 3.2-5): the soldier's move control - vanilla, plus a straight slide for peeks: each tick the step
 * (SoldierSlide.step) is set as the horizontal motion itself (no walk input, the facing untouched - the soldier keeps its aim
 * while it steps aside), the last step is what is left, and the tick after arriving the horizontal motion is cleared (no glide on
 * vanilla friction). Anything else asked of it (a path's move-to) ends the slide. Top-level class (tick path).
 */
public final class SoldierMoveControl extends MoveControl {
    private double slideX, slideZ, slideSpeed;
    private boolean sliding, stopNext;

    public SoldierMoveControl(Mob mob) {
        super(mob);
    }

    /** Slide toward (x, z) at speed blocks a tick; called every tick it should go on. */
    public void slideTo(double x, double z, double speed) {
        slideX = x;
        slideZ = z;
        slideSpeed = speed;
        sliding = true;
    }

    public boolean sliding() {
        return sliding;
    }

    public void stopSlide() {
        if (sliding) stopNext = true;
        sliding = false;
    }

    @Override
    public void setWantedPosition(double x, double y, double z, double speed) {
        sliding = false;
        super.setWantedPosition(x, y, z, speed);
    }

    @Override
    public void tick() {
        if (stopNext) {
            stopNext = false;
            Vec3 v = mob.getDeltaMovement();
            mob.setDeltaMovement(0, v.y, 0);
        }
        if (!sliding) { super.tick(); return; }
        double[] st = SoldierSlide.step(mob.getX(), mob.getZ(), slideX, slideZ, slideSpeed);
        operation = Operation.WAIT;
        mob.setZza(0);
        mob.setXxa(0);
        mob.setSpeed(0);
        Vec3 v = mob.getDeltaMovement();
        mob.setDeltaMovement(st[0], v.y, st[1]);
        mob.hasImpulse = true;
        if (st[2] > 0) { sliding = false; stopNext = true; }
    }
}
