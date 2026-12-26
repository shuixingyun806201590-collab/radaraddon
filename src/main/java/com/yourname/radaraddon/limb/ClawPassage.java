package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.GameRules;

/** One task, server only. Plans in world space, checks moving hulls anew before each step. */
final class ClawPassage {
	private final ArrayDeque<Vec3> path=new ArrayDeque<>();
	private Vec3 goal,checkpoint,previous;
	private long lastProgress;
	private long nextPlan,nextBreak;
	private int broken;
	boolean failed;
	private final boolean breach;
	double radius=0.44;
	private boolean exiting;
	ClawPassage(boolean breach) {this.breach=breach;}

	static BlockPos blocked(ServerLevel level,List<LimbSpace> spaces,Vec3 p,double r,double h) {
		AABB box=new AABB(p.x-r,p.y-h,p.z-r,p.x+r,p.y+h,p.z+r);
		BlockPos hit=solid(level,box);
		if (hit!=null) return hit;
		for (var frame:spaces) {
			if (!frame.bounds.intersects(box)) continue;
			Vec3 mid=frame.local(p.x,p.y,p.z);
			double x=0,y=0,z=0;
			for (int i=0;i<4;i++) {
				Vec3 d=frame.local(p.x+r,p.y+((i&1)==0?h:-h),p.z+((i&2)==0?r:-r)).subtract(mid);
				x=Math.max(x,Math.abs(d.x)); y=Math.max(y,Math.abs(d.y)); z=Math.max(z,Math.abs(d.z));
			}
			hit=solid(level,new AABB(mid,mid).inflate(x,y,z));
			if (hit!=null) return hit;
		}
		return null;
	}
	private static BlockPos solid(ServerLevel sl,AABB box) {
		for (BlockPos b:BlockPos.betweenClosed(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))) {
			if (!sl.isLoaded(b)) return b.immutable();
			var state=sl.getBlockState(b);
			if (state.isAir()) continue;
			for (AABB part:state.getCollisionShape(sl,b).toAabbs())
				if (part.move(b).intersects(box)) return b.immutable();
		}
		return null;
	}
	private static boolean canBreak(ServerLevel sl,ServerPlayer player,BlockPos pos,Object own) {
		if (player==null || !player.isAlive() || player.serverLevel()!=sl || !player.mayBuild()
				|| !sl.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
				|| !sl.isLoaded(pos) || !sl.mayInteract(player,pos)) return false;
		var seat=LimbSeat.authorized(player);
		if (seat==null || VsPhysics.shipId(VsPhysics.shipAt(sl,seat))!=VsPhysics.shipId(own)) return false;
		Object target=VsPhysics.shipAt(sl,pos);
		if (target!=null && VsPhysics.shipId(target)==VsPhysics.shipId(own)) return false;
		var state=sl.getBlockState(pos);
		float hardness=state.getDestroySpeed(sl,pos);
		return !state.hasBlockEntity() && hardness>=0 && hardness<=8 && state.getFluidState().isEmpty();
	}
	static BlockPos sweep(ServerLevel sl,List<LimbSpace> spaces,Vec3 a,Vec3 b,double r,double h) {
		int n=Math.max(1,(int)Math.ceil(a.distanceTo(b)*3));
		for (int i=1;i<=n;i++) {
			BlockPos hit=blocked(sl,spaces,a.lerp(b,(double)i/n),r,h);
			if (hit!=null) return hit;
		}
		return null;
	}

    // A target under the hull needs an outside column followed by a short horizontal reach.
    // At most one bounded search per hunt. Terrain, our own ship and other ships all participate.
    private static Vec3 entrance(ServerLevel level,Vec3 top,Vec3 target) {
        if (top.y-target.y>32) return Vec3.ZERO;
        var spaces=LimbSpace.near(level,target,top.y-target.y+8,null);
        if (ClawPassage.sweep(level,spaces,top,target,.40,.40)==null) return Vec3.ZERO;
        for (int r=2;r<=6;r+=2) for (int i=0;i<4;i++) {
            Vec3 offset=new Vec3(i==0?r:i==1?-r:0,0,i==2?r:i==3?-r:0);
            Vec3 bottom=target.add(offset);
            if (ClawPassage.sweep(level,spaces,top.add(offset),bottom,.50,.50)==null
                    && ClawPassage.sweep(level,spaces,bottom,target,.42,.42)==null) return offset;
        }
        return Vec3.ZERO;
    }

    boolean route(ServerLevel level,S50Claw dive,Vec3 base,Vec3 tip,Entity e,double reach) {
        Vec3 target=intercept(e);
        double apex=S50Claw.apex(base.y,target.y,reach);
        if (dive.survey(tip.subtract(target).horizontalDistanceSqr(),tip.y-target.y)) {
            Vec3 offset=entrance(level,new Vec3(target.x,apex,target.z),target);
            dive.entrance(offset.x,offset.z);
        }
        return dive.advance(tip.x,tip.y,tip.z,target.x,target.y,target.z,apex);
    }

    Vec3 intercept(Entity entity) {
        Vec3 current=entity.getBoundingBox().getCenter();
        Vec3 velocity=previous==null ? entity.getDeltaMovement() : current.subtract(previous);
        previous=current;
        // A teleport or a dimension change is not a velocity sample.
        if (!Double.isFinite(velocity.lengthSqr()) || velocity.lengthSqr()>4) return current;
        double t=S50Claw.leadTicks(velocity.horizontalDistance());
        return current.add(velocity.x*t,Math.max(0,Math.min(.9,velocity.y*t)),velocity.z*t);
    }

    Vec3 next(ServerLevel sl,Object own,BlockPos base,ServerPlayer player,Vec3 grip,Entity entity,double reach,Vec3 carry) {
		boolean returning=carry!=null;
		double r=Math.max(radius,entity.getBbWidth()/2+0.005), h=Math.max(radius,entity.getBbHeight()/2-0.005);
		if (exiting!=returning) {exiting=returning;path.clear();goal=null;checkpoint=null;nextPlan=0;}
		if (r>2 || h>3 || !Double.isFinite(reach)) {failed=true;return grip;}
		Vec3 dest=returning?carry:intercept(entity);
		// A wide claw must not dig the floor under a short target.
		if (!returning) dest=dest.add(0,Math.max(0,h-entity.getBbHeight()/2),0);
		if (returning && grip.distanceTo(dest)<0.85) return null;
		Vec3 root=VsPhysics.pointToWorld(own,Vec3.atCenterOf(base),false);
		if (!returning && root!=null && root.distanceTo(dest)>reach+2) dest=entity.getBoundingBox().getCenter();
        if (root==null || root.distanceTo(dest)>reach+2) {failed=true;return grip;}
		long now=sl.getGameTime();
		if (checkpoint==null || checkpoint.distanceTo(grip)>0.32) {
			checkpoint=grip; lastProgress=now;
		} else if (now-lastProgress>24) {
			// The wrist or elbow can pin behind a jamb even when the tip has clearance.
			path.clear(); nextPlan=0; lastProgress=now;
			// Retry with the measured envelope. Growing it on every stall sealed narrow exits.
		}
		var spaces=LimbSpace.near(sl,root,reach+4,null);
		if (goal==null || goal.distanceTo(dest)>0.85) {path.clear();goal=dest;nextPlan=0;}
		while (!path.isEmpty() && grip.distanceTo(path.peek())<0.48) path.remove();
		if ((returning || path.isEmpty()) && sweep(sl,spaces,grip,dest,r,h)==null) return returning ? null : dest;
		boolean replanned=path.isEmpty() && now>=nextPlan;
		if (replanned) {
			nextPlan=now+10;
			BlockPos a=BlockPos.containing(grip.x,grip.y-h+0.1,grip.z);
			BlockPos b=BlockPos.containing(dest.x,dest.y-h+0.1,dest.z);
			Map<BlockPos,Integer> costs=new HashMap<>();
			ClawRoute.Cost cost=(x,y,z)->costs.computeIfAbsent(new BlockPos(x,y,z),cell->{
				Vec3 point=new Vec3(x+0.5,y+h+0.025,z+0.5);
				if (point.distanceTo(root)>reach+0.25) return -1;
				BlockPos hit=blocked(sl,spaces,point,r,h);
				if (hit==null) return 0;
				return breach && canBreak(sl,player,hit,own)?1:-1;
			});
			for (int[] v:ClawRoute.find(a.getX(),a.getY(),a.getZ(),b.getX(),b.getY(),b.getZ(),cost,breach))
				path.add(new Vec3(v[0]+0.5,v[1]+h+0.025,v[2]+0.5));
		}
		if (path.isEmpty()) {
			// A small entrance may occupy the same grid cell as the target.
			if (breach && replanned && dest.distanceTo(grip)<1.5) path.add(dest);
			else return grip;
		}
		Vec3 point=path.peek();
		BlockPos obstacle=sweep(sl,spaces,grip,point,r,h);
		if (obstacle==null) {
			// Consume straight runs but never skip the turn through a doorway.
			for (Vec3 candidate:path) {
				if (candidate.distanceTo(grip)>2.6 || sweep(sl,spaces,grip,candidate,r,h)!=null) break;
				point=candidate;
			}
			while (path.peek()!=point) path.remove();
			return point;
		}
		if (!breach || !canBreak(sl,player,obstacle,own)) {
			if (now>=nextPlan) path.clear();
			return grip;
		}
		Vec3 center=Vec3.atCenterOf(obstacle);
		Object target=VsPhysics.shipAt(sl,obstacle);
		if (target!=null) center=VsPhysics.pointToWorld(target,center,false);
		if (center==null || center.distanceTo(grip)>Math.max(1.85,r+0.9)) return point;
		if (now>=nextBreak) {
			if (broken>=16 || !player.gameMode.destroyBlock(obstacle)) {failed=true;return grip;}
			broken++; nextBreak=now+3;
		}
		return grip;
	}
}
