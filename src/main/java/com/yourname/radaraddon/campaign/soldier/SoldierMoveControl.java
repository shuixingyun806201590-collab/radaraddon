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
    private double slideX, slideZ, slideSpeed, lastStep;
    private boolean sliding, stopNext;
    private int checkVault, checkHop;

    /** Assist a normal path jump over a one-block lip. No change to gravity or position. */
    private void vault(){
        if(operation!=Operation.MOVE_TO || !(mob instanceof SoldierMob s)
                || s.tickCount<checkVault || !s.onGround() || s.isPassenger()
                || (!s.horizontalCollision && wantedY-s.getY()<.6)
                || s.isInWater() || s.isInLava() || s.grenadeThrowActive())return;
        int pose=s.pose();
        if(pose!=SoldierPose.WALK && pose!=SoldierPose.RUSH && pose!=SoldierPose.HOLD)return;
        checkVault=s.tickCount+3;
        Vec3 dir=new Vec3(wantedX-s.getX(),0,wantedZ-s.getZ()).normalize();
        if(dir.lengthSqr()<.9)return;
        var level=s.level();
        var land=s.position().add(dir.scale(1.72));
        if(!SoldierGrenadeWorld.loaded(level,s.position(),land,1))return;
        var box=s.getBoundingBox();
        var lip=box.move(dir.scale(.73));
        var exit=box.move(dir.scale(1.72));
        var clearance=box.move(0,1.02,0).expandTowards(dir.scale(1.72));
        if(!level.getWorldBorder().isWithinBounds(exit)
                || level.noCollision(s,lip.move(0,.76,0)) || !level.noCollision(s,clearance)
                || !level.noCollision(s,exit) || level.containsAnyLiquid(clearance)
                || level.containsAnyLiquid(exit) || level.noCollision(s,exit.move(0,-.14,0)))return;
        checkVault=s.tickCount+18;
        s.getJumpControl().jump();
        s.cue(SoldierField.VAULT);
    }

    /** Short ledges on a continuous slope need no clear landing beyond the next step. */
    private void stepHop() {
        if (operation != Operation.MOVE_TO || !(mob instanceof SoldierMob s)
                || s.tickCount < checkHop || !s.horizontalCollision || !s.onGround()
                || s.isPassenger() || s.isInWater() || s.isInLava()
                || s.grenadeThrowActive() || SoldierPose.flat(s.pose())) return;
        checkHop = s.tickCount + 2;
        Vec3 dir = new Vec3(wantedX - s.getX(), 0, wantedZ - s.getZ()).normalize();
        if (dir.lengthSqr() < .9) return;
        Vec3 step = dir.scale(.40);
        var level = s.level();
        if (!SoldierGrenadeWorld.loaded(level, s.position(), s.position().add(step), 1)) return;
        var box = s.getBoundingBox();
        var probe = box.move(step);
        var sweep = box.expandTowards(step).expandTowards(0, 1.05, 0);
        var border = level.getWorldBorder();
        if (sweep.minX < border.getMinX() || sweep.maxX > border.getMaxX()
                || sweep.minZ < border.getMinZ() || sweep.maxZ > border.getMaxZ()
                || level.noCollision(s, probe)
                || !level.noCollision(s, box.move(0, 1.05, 0))
                || !level.noCollision(s, probe.move(0, 1.05, 0))
                || level.containsAnyLiquid(sweep)) return;
        s.getJumpControl().jump();
        checkHop = s.tickCount + 8;
    }

    public SoldierMoveControl(Mob mob) {
        super(mob);
    }

    /** Slide toward (x, z) at speed blocks a tick; called every tick it should go on. */
    public void slideTo(double x, double z, double speed) {
        // review M1: at the point already - no new slide (re-arming it every tick at the spot made every shot a "moving" one)
        if (Math.hypot(mob.getX() - x, mob.getZ() - z) <= SoldierSlide.ARRIVE) { if (sliding) stopSlide(); return; }
        slideX = x;
        slideZ = z;
        slideSpeed = speed;
        sliding = true;
    }

    public boolean sliding() {
        return sliding;
    }

    /** The horizontal step the slide set last tick (blocks; 0 when it did not move the soldier). */
    public double lastStep() {
        return lastStep;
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
            // card 4.2 (debug): how far past / short of the point the soldier stands once stopped (no glide on friction)
            if (SoldierMob.DEBUG) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Soldier] slide {} stop dist {}", mob.getId(),
                    Math.round(Math.hypot(mob.getX() - slideX, mob.getZ() - slideZ) * 1000) / 1000.0);
        }
        if (!sliding) { lastStep = 0; vault(); stepHop(); super.tick(); return; }
        double[] st = SoldierSlide.step(mob.getX(), mob.getZ(), slideX, slideZ, slideSpeed);
        operation = Operation.WAIT;
        mob.setZza(0);
        mob.setXxa(0);
        mob.setSpeed(0);
        Vec3 v = mob.getDeltaMovement();
        mob.setDeltaMovement(st[0], v.y, st[1]);
        lastStep = Math.hypot(st[0], st[1]);
        if (lastStep > 0) mob.hasImpulse = true;   // the position goes out at once only while it moves
        if (st[2] > 0) { sliding = false; stopNext = true; }
    }
}
