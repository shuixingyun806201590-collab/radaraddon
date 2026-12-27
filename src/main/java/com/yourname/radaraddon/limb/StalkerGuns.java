package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.ai.ground.secondary.GroundSecondaryBallistics;
import com.yourname.radaraddon.ai.ground.secondary.GroundSecondaryGuns;
import com.yourname.radaraddon.ai.ground.secondary.GroundSecondaryReload;
import com.yourname.radaraddon.ai.ground.secondary.GroundSecondaryRules;
import com.yourname.radaraddon.bread.block.BreadHmgAccess;
import com.yourname.radaraddon.bread.block.BreadHmgAim;
import com.yourname.radaraddon.bread.block.BreadHmgBlock;
import com.yourname.radaraddon.bread.block.BreadHmgCbcRound;
import com.yourname.radaraddon.bread.block.BreadHmgFire;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;
import com.yourname.radaraddon.turret.TurretSignals;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Only the three original, hull-mounted S50 guns. No global registration or latched trigger. */
final class StalkerGuns {
    private static final int ATTEMPTS=2;
    private static final double MIN_DOT=Math.cos(Math.toRadians(GroundSecondaryRules.AIM_TOLERANCE));
    private final BlockPos core;
    private final BlockPos[] mounts;
    private final int[] cursor=new int[3];
    private final Vec3[] localTargets=new Vec3[24];
    private final StalkerGunLine sight=new StalkerGunLine();
    private long lowerUntil=Long.MIN_VALUE;
    private long lastHull;
    private int hullShots;

    int hullShots(long target) { return lastHull==target ? hullShots : 0; }

    StalkerGuns(BlockPos core) {
        this.core=core.immutable();
        mounts=new BlockPos[]{core.offset(-3,0,0),core.offset(7,0,-5),core.offset(7,0,5)};
    }

    void stop() {
        lowerUntil=Long.MIN_VALUE;
        java.util.Arrays.fill(cursor,0);
        // Ammo, reload timing, last shot and player controls all belong to the real BE.
    }

    // Allow for the staggered firing clocks. Only the bow gun benefits from pitching the hull forward.
    boolean needsDepression(long now) { return now<=lowerUntil; }

    void tick(ServerLevel level,Object ship,boolean friendly,StalkerGunTargets targets) {
        long id=VsPhysics.shipId(ship);
        StalkerCore owner=StalkerCore.bound(id);
        if (owner==null || !core.equals(owner.position()) || owner.friendly()!=friendly
                || !VsPhysics.isLiveLevel(level) || !owner.owns(level,ship)) return;
        long now=level.getGameTime();
        int count=targets.size();
        long hull=targets.armor();
        if (count>0) java.util.Arrays.fill(localTargets,null);
        for (int i=0;i<mounts.length;i++) {
            BlockPos p=mounts[i];
            BlockEntity be=ExistingBlockEntities.get(level,p);
            if (!(be instanceof BreadHmgGun gun) || count==0 && hull==0 && gun.belt()>0
                    || !automatic(level,id,p,be,gun,now)) continue;
            // The original VMod guns are empty and have never fired. A spent gun retains HmgShot
            // across unloads, so reattaching an AI cannot bypass a belt change.
            if (gun.belt()==0 && gun.lastShotTick()==0) {
                gun.setBelt(BreadHmgRules.BELT);
                BreadHmgAccess.changed(be);
            } else if (gun.belt()==0) {
                GroundSecondaryReload.service(be,now);
            }
            if (count==0 && hull==0 || gun.belt()<=0 || !GroundSecondaryRules.cooled(now,gun.lastShotTick(),gun.fireIntervalTicks())) continue;
            Direction face=be.getBlockState().getValue(BreadHmgBlock.FACING);
            Vec3 origin=Vec3.atCenterOf(p), center=VsPhysics.pointToWorld(ship,origin,false);
            if (!finite(center)) continue;
            int tried=0;
            if (hull>0 && targets.inRange(center,hull)) {
                Vec3 local=VsPhysics.pointToLocal(ship,targets.surface(),false);
                if (finite(local)) {
                    Vec3 delta=local.subtract(origin);
                    double forward=delta.x*face.getStepX()+delta.z*face.getStepZ();
                    if (StalkerGunAim.possible(delta.x,delta.y,delta.z,forward)) {
                        tried++;
                        if (fire(level,ship,id,p,be,gun,face,center,targets,null,hull,now,i==0)) continue;
                    }
                }
            }
            if (count==0) continue;
            // One cursor per gun. Move past concealed candidates even when the ray budget is exhausted.
            int start=cursor[i]%count;
            boolean priority=targets.priority();
            for (int c=0;c<count && tried<ATTEMPTS;c++) {
                int index=StalkerSensorRules.gunIndex(start,c,count,priority);
                LivingEntity target=targets.get(index);
                if (!targets.inRange(center,target)) continue;
                Vec3 local=index<localTargets.length ? localTargets[index] : null;
                if (local==null) {
                    local=VsPhysics.pointToLocal(ship,target.getBoundingBox().getCenter(),false);
                    if (index<localTargets.length) localTargets[index]=local;
                }
                if (local==null) continue;
                Vec3 delta=local.subtract(origin);
                double forward=delta.x*face.getStepX()+delta.z*face.getStepZ();
                if (!StalkerGunAim.possible(delta.x,delta.y,delta.z,forward)) {
                    // A very steep shot falls outside even the lead search. Do not spend a ray slot on it.
                    if (i==0 && StalkerGunAim.belowArc(delta.horizontalDistanceSqr(),delta.y,forward)
                            && targets.allowed(target)) lowerUntil=now+6;
                    continue;
                }
                if (!targets.allowed(target)) continue;
                if (!priority || c>0) cursor[i]=index+1;
                tried++;
                if (fire(level,ship,id,p,be,gun,face,center,targets,target,0,now,i==0)) {
                    cursor[i]=index;
                    break;
                }
            }
        }
    }

    private static boolean automatic(ServerLevel level,long id,BlockPos p,BlockEntity be,BreadHmgGun gun,long now) {
        if (be.isRemoved() || be.getLevel()!=level || !be.getBlockState().is(MianbaosModernwarfareModBlocks.HEAVYMACHINEGUN.get())
                || !be.getBlockState().hasProperty(BreadHmgBlock.FACING) || VsPhysics.shipId(VsPhysics.shipAt(level,p))!=id
                || gun.triggerUntil()>now || gun.reloadUntil()!=Long.MIN_VALUE || GroundSecondaryGuns.manual(level,be,p)) return false;
        // TurretSignals reads the six neighbouring cells. Never ask it to bring in a missing column.
        for (int x=(p.getX()-1)>>4;x<=(p.getX()+1)>>4;x++)
            for (int z=(p.getZ()-1)>>4;z<=(p.getZ()+1)>>4;z++)
                if (level.getChunkSource().getChunkNow(x,z)==null) return false;
        return !TurretSignals.powered(level,p);
    }

    private boolean fire(ServerLevel level,Object ship,long id,BlockPos p,BlockEntity be,BreadHmgGun gun,Direction face,
                         Vec3 center,StalkerGunTargets targets,LivingEntity target,long hull,long now,boolean bow) {
        Vec3 at,motion;
        if (hull>0) {
            Object victim=VsPhysics.loadedShipById(level,hull);
            if (victim==null || !VsPhysics.isShipInDimension(level,victim) || !targets.authorizedHull(level,hull)) return false;
            at=targets.surface();
            Vec3 velocity=VsPhysics.pointVelocity(victim,at);
            if (!finite(velocity)) return false;
            motion=velocity.scale(1.0/20);
        } else {
            at=target.getBoundingBox().getCenter();
            motion=target.getDeltaMovement();
        }
        Vec3 dir=at.subtract(center).normalize();
        if (!finite(motion) || !finite(dir)) return false;
        for (int attempt=0;attempt<3;attempt++) {
            Vec3 built=BreadHmgAim.toBuilt(level,p,dir);
            if (!finite(built) || built.lengthSqr()<1.e-8) return false;
            double[] aim=BreadHmgRules.relAim(built.x,built.y,built.z,face.toYRot());
            // The first provisional pose can point outside the arc. Only a valid final pose may be applied.
            Vec3[] pose=BreadHmgAim.pose(level,p,face,aim[0],aim[1]);
            Vec3 muzzle=pose[0], axis=pose[1];
            if (!finite(muzzle) || !finite(axis) || axis.lengthSqr()<.99 || muzzle.distanceToSqr(center)>16) return false;
            Vec3 spawn=muzzle.add(axis.scale(BreadHmgCbcRound.SPAWN_AHEAD));
            Vec3 own=VsPhysics.pointVelocity(ship,muzzle);
            if (!finite(own)) return false;
            own=own.scale(1.0/20);
            var shot=GroundSecondaryBallistics.hmg(v(spawn),v(at),v(motion),v(own),BreadHmgCbcRound.SPEED,StalkerGunAim.FLIGHT_TICKS);
            if (shot==null) return false;
            double dot=v(axis).dot(shot.direction());
            if (attempt<2 && dot<.9999995) {
                double arm=spawn.subtract(center).dot(axis);
                dir=mc(StalkerGunAim.correct(v(axis),shot.direction(),shot.ticks()*BreadHmgCbcRound.SPEED,arm));
                continue;
            }
            if (bow && StalkerGunAim.needsDepression(aim[0],aim[1])) lowerUntil=now+6;
            if (!(dot>=MIN_DOT) || !StalkerGunAim.inside(aim[0],aim[1])) return false;
            Vec3 start=center.lerp(muzzle,StalkerGunAim.exit(face.toYRot(),aim[0],aim[1]));
            Vec3 launch=axis.scale(BreadHmgCbcRound.SPEED).add(own);
            if (!sight.clear(level,ship,start,muzzle,spawn,launch,shot.ticks(),target,targets,at,hull)
                    || (hull>0 ? !targets.inRange(center,hull) : !targets.allowed(target) || !targets.inRange(center,target))
                    || ExistingBlockEntities.get(level,p)!=be || !automatic(level,id,p,be,gun,now)) return false;
            // BreadHmgControl applies a new pose directly. Native fire rechecks the muzzle against the
            // ship, the actual belt and the gun's last-shot tick. No trigger is left behind on handoff.
            gun.setAim(aim[0],aim[1]);
            int belt=gun.belt();
            boolean fired=hull>0 ? BreadHmgFire.fireS50Hull(level,p,be.getBlockState(),be,hull)
                    : BreadHmgFire.fireS50(level,p,be.getBlockState(),be,target);
            if (hull>0 && fired && gun.belt()==belt-1 && gun.lastShotTick()==now) {
                if (lastHull!=hull) hullShots=0;
                lastHull=hull;
                hullShots++;
            }
            if (fired && gun.belt()==0) GroundSecondaryReload.service(be,now);
            return fired;
        }
        return false;
    }

    static boolean finite(Vec3 p) { return p!=null && Double.isFinite(p.lengthSqr()); }
    static Vec3d v(Vec3 p) { return new Vec3d(p.x,p.y,p.z); }
    static Vec3 mc(Vec3d p) { return new Vec3(p.x(),p.y(),p.z()); }
}
