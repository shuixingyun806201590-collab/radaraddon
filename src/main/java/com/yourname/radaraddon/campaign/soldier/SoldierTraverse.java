package com.yourname.radaraddon.campaign.soldier;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One short local manoeuvre. No navigation searches or chunk requests. */
final class SoldierTraverse {
    static final EntityDimensions CROUCHED = EntityDimensions.scalable(.6f, 1.5f);
    private static final EntityDimensions PRONE = EntityDimensions.scalable(.6f, .67f);
    private Vec3 start, end;
    private int frame;
    private long retry, armed = -1;
    private boolean climb;

    static EntityDimensions size(int pose, EntityDimensions standing) {
        return SoldierPose.crouching(pose) ? CROUCHED : pose == SoldierPose.PRONE ? PRONE : standing;
    }

    static AABB clearance(EntityDimensions size, Vec3 feet) {
        return size.makeBoundingBox(feet).deflate(.001);
    }

    static boolean climbable(AABB body, Vec3 d, Predicate<AABB> clear) {
        return d.y >= 1.5 && d.y <= 3 && d.horizontalDistanceSqr() <= 2.25
                && clear.test(body.expandTowards(0,d.y,0))
                && clear.test(body.move(0,d.y,0).expandTowards(d.x,0,d.z));
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t*t*(3-2*t);
    }

    static Vec3 position(Vec3 from, Vec3 to, int frame) {
        // Reach, pull vertically outside the wall, then cross above the lip.
        double lift = smooth((frame-2)/10.0), cross = smooth((frame-12)/6.0);
        return from.add((to.x-from.x)*cross, (to.y-from.y)*lift, (to.z-from.z)*cross);
    }

    private static boolean clear(SoldierMob s, AABB box) {
        var l = s.level();
        box = box.deflate(.0001);
        return l.getWorldBorder().isWithinBounds(box) && box.maxY <= l.getMaxBuildHeight()
                && l.noCollision(s, box) && !l.containsAnyLiquid(box)
                && l.getEntities(s, box, e -> e.isAlive() && e.isPickable() && !e.isSpectator()).isEmpty();
    }

    // Require a dry support surface spanning the footprint, not a fence post or a wall corner.
    private static double floor(ServerLevel l, BlockPos p, double x, double z) {
        var state = l.getBlockState(p);
        if (!state.getFluidState().isEmpty() || state.is(BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.POWDER_SNOW)) return Double.NaN;
        var shape = state.getCollisionShape(l,p);
        if (shape.isEmpty()) return Double.NaN;
        double top = shape.max(net.minecraft.core.Direction.Axis.Y);
        for (var b : shape.toAabbs()) {
            if (b.maxY == top && b.minX <= x-p.getX()-.29 && b.maxX >= x-p.getX()+.29
                    && b.minZ <= z-p.getZ()-.29 && b.maxZ >= z-p.getZ()+.29) return p.getY()+top;
        }
        return Double.NaN;
    }

    boolean begin(ServerLevel l, SoldierMob s, long now, double x, double z) {
        if (now < retry || !s.onGround() || s.isPassenger() || s.isInWater() || s.isInLava()
                || s.grenadeThrowActive() || s.smoking() || s.pose() == SoldierPose.PRONE) return false;
        double dx=x-s.getX(), dz=z-s.getZ(), length=Math.hypot(dx,dz);
        if (!(length > .5) || SoldierPathBudget.flood(now,24)<24) return false;
        retry=now+8;
        SoldierPathBudget.usedFlood(now,24);
        Vec3 here=s.position();
        Vec3 ahead=here.add(dx/length,0,dz/length);
        if (!SoldierGrenadeWorld.loaded(l,here,ahead,1.5)) return false;
        var standing=s.getType().getDimensions().makeBoundingBox(here);
        Vec3 step=ahead.subtract(here);
        if (!l.getBlockCollisions(s,standing.expandTowards(step).deflate(.001)).iterator().hasNext()) return false;
        BlockPos cell=BlockPos.containing(ahead);
        Vec3 landing=Vec3.atBottomCenterOf(cell);
        if (Math.abs(floor(l,BlockPos.containing(ahead.x,here.y-.01,ahead.z),landing.x,landing.z)-here.y)<.001
                && clear(s,CROUCHED.makeBoundingBox(here).expandTowards(step))) {
            climb=false;
            end=ahead;
        } else {
            // Only the contiguous obstacle at the feet counts. A roof above a gap is not a ledge.
            double top=here.y;
            for (int i=0;i<=3;i++) {
                double face=floor(l,cell.above(i),landing.x,landing.z);
                if (!Double.isFinite(face)) break;
                top=face;
                if (face<cell.getY()+i+1) break;
            }
            landing=new Vec3(landing.x,top,landing.z);
            if (!climbable(standing,landing.subtract(here),box -> clear(s,box))) return false;
            climb=true;
            end=landing;
        }
        start=here;
        frame=0;
        s.getNavigation().stop();
        s.setYRot((float)Math.toDegrees(Math.atan2(-dx,dz)));
        s.yBodyRot=s.getYRot();
        return true;
    }

    void stop() { start=null; armed=-1; }
    boolean active() { return start!=null; }
    int arm(long now) {
        armed=now;
        return climb ? SoldierPose.CLIMB : SoldierPose.CROUCH_WALK;
    }

    boolean moving(SoldierMob s) {
        if (start==null || armed!=s.level().getGameTime()) return false;
        armed=-1;
        ++frame;
        Vec3 next=climb ? position(start,end,frame) : start.lerp(end,frame/8.);
        Vec3 delta=next.subtract(s.position());
        ServerLevel l=(ServerLevel)s.level();
        if (s.isPassenger() || !s.isAlive() || delta.lengthSqr()>.51*.51
                || !SoldierGrenadeWorld.loaded(l,s.position(),end,1.5)
                || !(Math.abs(floor(l,BlockPos.containing(end.x,end.y-.01,end.z),
                       Math.floor(end.x)+.5,Math.floor(end.z)+.5)-end.y)<.001)
                || !clear(s,s.getBoundingBox().expandTowards(delta))) {
            stop();
            return false;
        }
        s.setDeltaMovement(delta);
        if (frame >= (climb ? SoldierPose.CLIMB_TICKS : 8)) stop();
        return true;
    }
}
