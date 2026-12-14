package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crew.CrewDrive;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.limb.core.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** One transient order per hull. No tickets, no world references, driver keys always win. */
final class LimbPilot {
	final UUID owner;
	final Vec3 goal;
	final boolean escort;
	final long until;
	double offset;
	int stalled;
	double lastX, lastZ;
	boolean started;

	private LimbPilot(ServerPlayer p, Vec3 goal, boolean escort) {
		this.owner = p.getUUID();
		this.goal = goal;
		this.escort = escort;
		this.until = p.serverLevel().getGameTime() + 12000;
	}

	static int order(ServerPlayer p, String order, Vec3 goal) {
		BlockPos at = LimbSeat.authorized(p);
		if (at == null || !(p.getVehicle() instanceof CrewSeatEntity seat)) return tell(p,"请坐在步行机驾驶座上");
		ServerLevel level = p.serverLevel();
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, at));
		var legs = LimbWalk.legs(level, at);
		if (order.equals("inspect")) {
			return tell(p, "可用腿 " + legs.size() + "  机械臂 " + LimbTentacleOps.tentacles(level,at).size()
					+ "  核心 " + (LimbCoreWalkers.enabled(id) ? "仿生" : "待启动或旧版"));
		}
		if (order.equals("halt")) {
			var w = LimbCoreWalkers.walker(id);
			if (w != null) w.stopPilot();
			return tell(p,"导航已取消");
		}
		if (legs.size() < 4 || id < 0) return tell(p,"需要至少四条可用机械腿");
		Vec3 origin = VsPhysics.pointToWorld(VsPhysics.shipAt(level,at),Vec3.atCenterOf(at),false);
		if (goal != null && (origin == null || !Double.isFinite(goal.x+goal.z) || Math.hypot(goal.x-origin.x,goal.z-origin.z)>512))
			return tell(p,"目的地超出 512 格");
		LimbCoreWalkers.auto(level,id,legs);
		var w = LimbCoreWalkers.walker(id);
		if (w == null) return tell(p,"当前结构未启用仿生核心");
		w.stopPilot();
		w.cmd.dir = LimbCoreWalkers.axisNearest(VsPhysics.shipAt(level,at),Vec3.atLowerCornerOf(seat.seatFacing().getNormal()));
		w.pilot = new LimbPilot(p,goal,order.equals("follow"));
		return tell(p, w.pilot.escort ? "跟随已开启，下车后生效" : "导航已开启，方向键接管");
	}

	private static int tell(ServerPlayer p, String text) {
		p.displayClientMessage(Component.literal(text),true);
		return 1;
	}

	void step(LimbCoreWalker w, ServerLevel level, Object ship, CoreState s, CoreGround g) {
		long now = level.getGameTime();
		var p = level.getServer().getPlayerList().getPlayer(owner);
		if (p == null || !p.isAlive() || p.isSpectator() || p.serverLevel()!=level || now>=until || CrewDrive.backend().aiCore(level,ship)) {
			w.stopPilot();
			return;
		}
		w.cmdTick = now;
		w.cmd.brake = false;
		if (escort && p.isPassenger()) { w.cmd.speed=w.cmd.turn=0; return; }
		Vec3 dest = escort ? p.position() : goal;
		double dx = dest.x-s.p[0], dz = dest.z-s.p[2], dist = Math.hypot(dx,dz);
		double stop = escort ? 10 : 2;
		if (dist < stop || dist > 540) {
			w.cmd.speed=w.cmd.turn=0;
			if (!escort || dist > 540) {
				w.stopPilot();
				tell(p,dist>540 ? "导航已超距" : "已到达目的地");
			}
			stalled=0;
			return;
		}
		if (w.planner().lying()) {
			if (started) { w.stopPilot(); tell(p,"支撑不足，导航停止"); return; }
			w.planner().standUp(s,g);
			w.riseUntil=now+20;
		}
		started=true;
		if (now < w.riseUntil || now%5 != 0) return;
		if (Math.hypot(lastX-s.p[0], lastZ-s.p[2]) > 0.5) {
			lastX=s.p[0]; lastZ=s.p[2]; stalled=0;
		} else if (++stalled>40) { w.stopPilot(); tell(p,"前路受阻，导航停止"); return; }
		double width=1;
		for (var leg:w.planner().legs) width=Math.max(width,Math.abs((leg.hip[0]-s.comB[0])*w.cmd.dir[2]-(leg.hip[2]-s.comB[2])*w.cmd.dir[0]));
		double angle=WalkerPath.choose(g,s.p[0],s.p[2],dx,dz,width,Math.min(1,Math.floor(w.planner().strideMax*0.5)),offset);
		if (!Double.isFinite(angle)) { w.cmd.speed=w.cmd.turn=0; return; }
		offset=angle;
		double[] f=s.dirToWorld(w.cmd.dir);
		double err=Math.atan2(f[0]*dz-f[2]*dx,f[0]*dx+f[2]*dz)+angle;
		err=Math.atan2(Math.sin(err),Math.cos(err));
		w.cmd.turn=Math.max(-45,Math.min(45,Math.toDegrees(err)*1.2));
		w.cmd.speed=Math.abs(err)>0.6 ? 0 : Math.min(4,dist-stop+0.3)*Math.cos(err);
	}
}
