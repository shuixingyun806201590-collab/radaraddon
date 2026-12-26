package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;

/** Lend up to two idle claws to slow climbing. The existing grip controller supplies force only after contact. */
final class LimbClimbAssist {
	private record Hold(LimbBaseBlockEntity base,LimbTentacle arm,Vec3 at,Vec3 normal,long expiry) {}
	private final ArrayList<Hold> holds=new ArrayList<>(2);
	private long scan;
	void clear() {
		for(Hold h:holds) h.arm.crawlLetGo();
		holds.clear();
	}
	void tick(ServerLevel level,BlockPos anchor,CorePlanner plan,CoreState s,CoreGround ground,CoreCommand cmd) {
		plan.brace=null;
        if(!cmd.manual || plan.lying() || plan.jump!=CorePlanner.JUMP_NONE || (cmd.brake && !plan.impaired())
				|| Math.hypot(s.v[0],s.v[2])>4 || !plan.needsGrip()) {
			if(!holds.isEmpty()) clear();
			return;
		}
		long now=level.getGameTime();
		if(LimbCrawl.of(level,anchor)!=null) {holds.clear();return;}
		double[] forward=s.dirToWorld(plan.direction()), normal=plan.surfaceNormal();
		Vec3 motion=new Vec3(forward[0],forward[1],forward[2]).scale(Math.signum(plan.vCmd));
		Vec3 up=new Vec3(normal[0],normal[1],normal[2]);
		for(int i=holds.size()-1;i>=0;i--) {
			Hold h=holds.get(i);
			if(h.arm.task()!=LimbTentacle.TASK_GRIP) { holds.remove(i); continue; }
			Vec3 block=h.at.subtract(h.normal.scale(0.05));
			if(!h.base.legUsable() || h.base.isRemoved() || h.expiry<=now || !ground.solid((int)Math.floor(block.x),(int)Math.floor(block.y),(int)Math.floor(block.z))) {
				h.arm.crawlLetGo();holds.remove(i);continue;
			}
			Vec3 base=world(s,h.base);
			if(base.distanceTo(h.at)>h.arm.reach()*0.98) {
				h.arm.crawlLetGo();holds.remove(i);continue;
			}
			if(h.arm.crawlShut()) {
                if(plan.impaired() && h.arm.grip()!=null && h.arm.grip().distanceTo(h.at)<.65)
                    plan.brace=new double[]{h.at.x,h.at.y,h.at.z};
				// Feed forward base velocity to avoid damping the walker to a halt.
				Vec3 goal=base.add(new Vec3(s.v[0],s.v[1],s.v[2]).scale(0.178)).add(up.scale(0.14)).add(motion.scale(0.08));
				h.arm.crawlGrip(h.at,h.normal,goal,plan.impaired()?5:12);
			}
		}
		if(now<scan || holds.size()>=2) return;
		scan=now+6;
		for(var b:LimbTentacleOps.tentacles(level,anchor)) {
			LimbTentacle arm=b.tentacleControl();
			if(!b.legUsable() || b.operator!=null || arm==null || arm.task()!=LimbTentacle.TASK_NONE || arm.mode()!=LimbTentacle.REST || !(arm.reach()>1)) continue;
			Vec3 v=world(s,b);
			double[] p={v.x,v.y,v.z};
			for(double lead:new double[]{0.65,0.1,1.4}) {
				Vec3 d=motion.scale(lead).subtract(up).normalize();
				double[] hit=ground.cast(p,new double[]{d.x,d.y,d.z},Math.min(32,arm.reach()*0.88));
				if(hit==null || hit[6]<1) continue;
				Vec3 at=new Vec3(hit[0],hit[1],hit[2]),face=new Vec3(hit[3],hit[4],hit[5]);
				if(holds.stream().anyMatch(h->h.at.distanceToSqr(at)<1)) continue;
				arm.crawlReach(at,face);
				holds.add(new Hold(b,arm,at,face,now+36));
				break;
			}
			if(holds.size()>=2) break;
		}
	}
	private static Vec3 world(CoreState s,LimbBaseBlockEntity b) {
		BlockPos p=b.getBlockPos();
		double[] v=s.toWorld(new double[]{p.getX()+0.5,p.getY()+0.5,p.getZ()+0.5});
		return new Vec3(v[0],v[1],v[2]);
	}
}
