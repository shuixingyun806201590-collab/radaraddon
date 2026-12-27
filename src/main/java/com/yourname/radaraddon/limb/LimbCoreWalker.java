package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreCommand;
import com.yourname.radaraddon.limb.core.CoreHull;
import com.yourname.radaraddon.limb.core.CoreLeg;
import com.yourname.radaraddon.limb.core.CorePlanner;
import com.yourname.radaraddon.limb.core.CorePose;
import com.yourname.radaraddon.limb.core.GaitProfile;
import com.yourname.radaraddon.limb.core.CoreState;
import com.yourname.radaraddon.limb.core.CoreTargets;
import com.yourname.radaraddon.vs2.VsFootInducer;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-7b (PL-026): one walker on the new core, server main thread. Every server tick it reads the ship's pose and
 * velocity, plans with {@link CorePlanner} over {@link LimbCoreGround}, hands the targets to the ship's physics thread
 * ({@link VsFootInducer#putCore}: the hull controller there puts the force on the planted feet) and each leg's joint
 * angles to its base ({@link LimbBaseBlockEntity#coreDrive}) and to the clients ({@link LimbJointsPacket}). Its legs are
 * the usable legs on the ship (LimbWalk#legs), in base-position order; when that set changes it plans afresh. A leg
 * broken (LIMB-4) or with a segment out (LIMB-8) is lost to the planner. Top-level class.
 */
public final class LimbCoreWalker {
	/** Ticks a leg keeps the joint angles last given (then it is its own again). */
	static final long HOLD_TICKS = 2;

	public final long ship;
	public final ResourceKey<Level> dim;
	private BlockPos anchor;
	private int layout;
	private long[] keys = new long[0];
	private int[] joints = new int[0];
	boolean unsupported;
	private long retryAt;
	private long nextSlipReport, nextStepSound;
	private long nextPadDust;

	private double fallSpeed;
	private static final net.minecraft.resources.ResourceLocation BUNKER_STEP =
			new net.minecraft.resources.ResourceLocation("mianbaos_modernwarfare","drone_walking2");

	private void impact(ServerLevel level, CoreState s, double speed) {
		double size=Math.max(0.25,Math.min(1.5,Math.sqrt(s.mass/40000.0)));
		double radius=15+19*size;
		double power=Math.min(1.6,(speed-3)*0.075*size);
		for (var player:level.players()) {
			if (player.isSpectator()) continue;
			double d=Math.sqrt(player.distanceToSqr(s.p[0],s.p[1],s.p[2]));
			double shake=power*Math.max(0,1-d/radius);
			if (shake>0.035) com.yourname.radaraddon.network.RadarAddonNetwork.sendToClient(player,
					new com.yourname.radaraddon.network.ScreenShakePacket((float)shake,6+(int)(shake*5)));
		}
	}

	// A group landing in the same stride makes one impact at a real support point.
	private void footfall(ServerLevel level, CoreState s, CoreTargets tg, CoreHull hull) {
		if (tg.mode==CoreTargets.AIR) fallSpeed=Math.max(fallSpeed,-s.v[1]);
		boolean landing=last!=null && last.mode==CoreTargets.AIR && (tg.mode==CoreTargets.LAND || tg.mode==CoreTargets.NORMAL);
		if (landing && last.flight==null && fallSpeed>4) impact(level,s,fallSpeed);
		if (tg.mode!=CoreTargets.AIR) fallSpeed=0;
		if (landing && last.flight!=null) return; // S50 emits its debris and pressure once from planted pads
		boolean heavyStep=stalkerForward!=null && !landing && tg.mode==CoreTargets.NORMAL && !tg.compress;
		if (last==null || last.foot.length!=tg.foot.length || !landing && !heavyStep && level.getGameTime()<nextStepSound
				|| (tg.mode!=CoreTargets.NORMAL && tg.mode!=CoreTargets.LAND)) return;
		double speed=Math.hypot(s.v[0],s.v[2]);

		if (!landing && speed<(heavyStep ? .12 : .7) && Math.abs(s.w[1])<(heavyStep ? .04 : .25)) return;
		long now = level.getGameTime();
		boolean dust = heavyStep && now >= nextPadDust;
		Vec3 nearest = null;
		double distance = 48 * 48;
		for (int i=0;i<tg.foot.length;i++) {
			if (tg.foot[i]!=CoreTargets.FOOT_PLANTED || last.foot[i]==CoreTargets.FOOT_PLANTED
					|| last.foot[i]==CoreTargets.FOOT_LOST || tg.anchor[i]==null
					|| tg.normal!=null && tg.normal[i]!=null && tg.normal[i][1]<0.75) continue;
			double[] at=tg.anchor[i];
			double y=at[1]-plan.legs[i].footR;
			BlockPos floor=BlockPos.containing(at[0],y-0.05,at[2]);
			var state=LoadedBlocks.state(level,floor);
			if (state!=null && state.isAir()) state=LoadedBlocks.state(level,floor.below());
			if (state==null || state.isAir()) continue;
			if (heavyStep) {
				Vec3 pad=new Vec3(at[0],y,at[2]);
				double d = Double.POSITIVE_INFINITY;
				for (var player : level.players()) d = Math.min(d, player.distanceToSqr(pad));
				if (d < distance) { distance = d; nearest = pad; }
				if (dust && d < 32 * 32) {
					S50PadFx.land(level,ship,state,pad,d < 18 * 18 ? 7 : 3);
					nextPadDust = now + 3;
				}
				continue;
			}
			double weight=Math.min(1,Math.max(0,(plan.legs[i].length-4)/10.0)+(1-hull.mobility));
			double power=Math.min(1,0.18+0.48*weight+speed*0.035+(landing?0.4:0));
			var step=net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(BUNKER_STEP);
			level.playSound(null,at[0],y,at[2],step!=null ? step : net.minecraft.sounds.SoundEvents.IRON_GOLEM_STEP,net.minecraft.sounds.SoundSource.BLOCKS,
					(float)(0.25+power*0.85),(float)(1.03-weight*0.4+level.random.nextFloat()*0.07));
			if (landing) {
				level.playSound(null,at[0],y,at[2],net.minecraft.sounds.SoundEvents.ANVIL_LAND,
						net.minecraft.sounds.SoundSource.BLOCKS,(float)(0.5+weight),0.62F);
				for(int j=0;j<12;j++) {
					double angle=j*Math.PI/6;
					level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,state),
							at[0]+Math.cos(angle),y+0.14,at[2]+Math.sin(angle),0,Math.cos(angle),0.45,Math.sin(angle),0.24);
				}
			}
			if (power>0.42) level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
					net.minecraft.core.particles.ParticleTypes.BLOCK,state),at[0],y+0.08,at[2],(int)(power*9),0.32,0.07,0.32,0.055*power);
			nextStepSound=level.getGameTime()+4;
			break;
		}
		// One spatial hit per diagonal, even when the opposite pad lands a tick late.
		if (nearest != null && now >= nextStepSound) {
			BionicSounds.play(level,nearest,"servo_step");
			if (distance < 12 * 12) S50Impact.shake(level,nearest,12,.085f,3);
			nextStepSound = now + (distance < 28 * 28 ? 5 : 9);
		}
	}
	// Requested pose assistance is accumulated once per arm, then consumed by the next walker tick.
    private double leftCost, rightCost, straightCost;
    private long requestTick=Long.MIN_VALUE;
    void assistReach(long tick,Vec3 mount,Vec3 grip,Vec3 target,CoreState s,double reach){
        if(mount==null || grip==null || target==null || s==null || !Double.isFinite(reach) || reach<.1)return;
        if(tick!=requestTick){leftCost=rightCost=straightCost=0;requestTick=tick;}
        double dx=mount.x-s.p[0],dz=mount.z-s.p[2];
        for(int sign=-1;sign<=1;sign++){
            double a=sign*.14,cos=Math.cos(a),sin=Math.sin(a);
            double d=target.distanceTo(new Vec3(s.p[0]+dx*cos-dz*sin,mount.y,s.p[2]+dx*sin+dz*cos));
            double cost=Math.max(0,d-reach*.90);
            if(grip.distanceTo(target)<.5 && d>reach*.95)cost+=reach;
            if(sign==0)straightCost+=cost;
            else if(sign<0)leftCost+=cost;
            else rightCost+=cost;
        }
    }
    final LimbClimbAssist assist=new LimbClimbAssist();
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
	private static final boolean TRACE_S50 = Boolean.getBoolean("radaraddon.s50.trace");

	/** Actual server poses and contacts, not the commanded velocity or planned swing amplitude. */
	private void traceS50(long now, CoreState s, CoreTargets tg, CoreHull hull) {
		double[] forward = plan.direction(), nose = s.dirToWorld(forward);
		double[] side = s.dirToWorld(new double[]{-forward[2], 0, forward[0]});
		double pitch = Math.toDegrees(Math.atan2(nose[1], Math.hypot(nose[0], nose[2])));
		double roll = Math.toDegrees(Math.atan2(side[1], s.up()[1]));
		StringBuilder line = new StringBuilder(540);
		try (java.util.Formatter log = new java.util.Formatter(line, java.util.Locale.ROOT)) {
			log.format("[S50Gait] ship=%d tick=%d pos=%.3f,%.3f,%.3f speed=%.3f support=%d mode=%d phase=%.3f yRef=%.3f roll=%.3f pitch=%.3f",
					ship, now, s.p[0], s.p[1], s.p[2], Math.hypot(s.v[0], s.v[2]), hull.lastUsed,
					tg.mode, plan.phase, tg.yRef, roll, pitch);
			for (int i = 0; i < plan.n; i++) {
				CorePose pose = plan.poses[i];
				log.format(" | leg=%d group=%d mode=%d", i, plan.group[i], tg.foot[i]);
				if (pose == null) continue;
				double[] foot = s.toWorld(pose.foot), start = plan.from[i], end = tg.anchor[i];
				boolean planted = tg.foot[i] == CoreTargets.FOOT_PLANTED && end != null;
				boolean land = planted && start != null && last != null && last.foot.length == plan.n
						&& (last.foot[i] == CoreTargets.FOOT_SWING || last.foot[i] == CoreTargets.FOOT_READY);
				double stride = land ? Math.hypot(end[0] - start[0], end[2] - start[2]) : 0;
				double lift = start != null && tg.foot[i] == CoreTargets.FOOT_SWING ? foot[1] - start[1] : 0;
				double slip = planted ? Math.hypot(foot[0] - end[0], foot[2] - end[2]) : 0;
				log.format(" hip=%.2f lift=%.3f land=%d stride=%.3f slip=%.3f foot=%.3f,%.3f,%.3f",
						pose.yaw, lift, land ? 1 : 0, stride, slip, foot[0], foot[1], foot[2]);
			}
		}
		LOG.info("{}", line);
	}
	private int retries;
	private boolean[] lost = new boolean[0];
	@Nullable
	private CorePlanner plan;
	private boolean started;
	/** What the driver (or nobody: standing) asks; the game time it was last asked. */
	public final CoreCommand cmd = new CoreCommand();
	LimbPilot pilot;
	StalkerDrive stalker;
	int supports;
	/** S50 blueprint's horizontal front in ship coordinates. Unset for normal walkers. */
	double[] stalkerForward;
	void stopPilot() {
		pilot=null;
		cmd.speed=cmd.turn=cmd.side=0;
		cmd.manual=cmd.dash=cmd.low=cmd.brake=false;
		cmd.jump=cmd.lie=false;
	}
	public long cmdTick = Long.MIN_VALUE;
	/** The game time a walker got up from lying is left to rise until (LimbCoreWalkers#drive). */
	long riseUntil = Long.MIN_VALUE;
	/** The walk's speed chosen when W was pressed (LimbCoreWalkers#drive: the cruise, with sprint the top gear). */
	double gear = LimbDriveLogic.CRUISE;
	/** The last planner tick's targets (tests, logs). */
	@Nullable
	public CoreTargets last;

	LimbCoreWalker(long ship, ResourceKey<Level> dim, BlockPos anchor) {
		this.ship = ship;
		this.dim = dim;
		this.anchor = anchor.immutable();
	}

	int index(long key){
        return java.util.Arrays.binarySearch(keys,key);
    }
    @Nullable
    public CorePlanner planner() {
		return plan;
	}

	public BlockPos anchor() {
		return anchor;
	}

	/** One server tick; false when the walker is gone (no ship, no legs). */
	boolean tick(ServerLevel level) {
		Object shipObj = VsPhysics.shipAt(level, anchor);
		if (shipObj == null || VsPhysics.shipId(shipObj) != ship) {
			return false;
		}
		List<LimbBaseBlockEntity> legs = LimbWalk.legs(level, anchor);
		List<LimbBaseBlockEntity> all = new ArrayList<>(legs);
		for (LimbBaseBlockEntity b : LimbWalk.stubs(level, anchor)) {
			if (!all.contains(b)) {
				all.add(b);
			}
		}
		all.removeIf(b -> b.leg() == null || b.footCell() == null);
		if (all.isEmpty()) {
			return false;
		}
		all.sort((a, b) -> Long.compare(a.getBlockPos().asLong(), b.getBlockPos().asLong()));
		anchor = all.get(0).getBlockPos().immutable();
		long[] now = new long[all.size()];
		for (int i = 0; i < now.length; i++) {
			now[i] = all.get(i).getBlockPos().asLong();
		}
		CoreState s = state(shipObj);
		if (s == null) {
			return true;   // not readable this tick: the physics drops the stale targets on its own
		}
		int shape = 1;
		for (var b : all) shape = 31 * shape + b.geometryKey();
		if (plan == null || layout != shape || !Arrays.equals(now, keys)) {
			if (level.getGameTime() < retryAt) return true;
			boolean standing = plan != null && !plan.lying();
			CorePlanner previous=plan;
			int built = build(level, shipObj, all);
			if (built != BUILT) {
				unsupported = built == CANNOT || ++retries >= 5;
				retryAt = level.getGameTime() + 5;
				return !unsupported;   // its blocks not readable yet: again next tick; legs it cannot plan: gone
			}
			retries = 0;
			layout = shape;
			keys = now;
			if (standing) {
				var surface=new LimbCoreGround(level,s.p[1]);
				if (!plan.resumeFlight(previous,s,surface)) plan.plantAll(s,surface);
				started = true;
			}
		}
		LimbCoreGround ground = new LimbCoreGround(level, s.p[1]);
		if (!started) {
			plan.plantAll(s, ground);
			if (all.get(0).gait() == LimbGait.OFF) {
				plan.lie();   // it was lying (or never stood): it gets up when asked
			}
			started = true;
		}
		for (int i = 0; i < all.size(); i++) {
			LimbBaseBlockEntity b = all.get(i);
			boolean gone = !b.legUsable() || b.anyOut();
			if (!gone && lost[i]) {
				lost[i] = false;
				plan.restore(i, s, ground);
			}
			if (gone && !lost[i]) {
				lost[i] = true;
				plan.lose(i, s);
			}
		}
		VsFootInducer ind = VsPhysics.footController(shipObj);
		CoreHull hull = ind == null ? null : ind.coreHull(all.size());
		supports=hull==null ? 0 : hull.lastUsed;
		cmd.flight=null;
		cmd.compress=false;
		cmd.pitchDeg=cmd.chargeX=cmd.chargeZ=0;
		double t = level.getGameTime() / 20.0;
		plan.stalkerGait = stalker != null && pilot == null && plan.n <= 4;
		if (pilot != null) pilot.step(this,level,shipObj,s,ground);
		else if (stalker != null) stalker.step(level, shipObj, s, ground, hull);
		for (int i=0;i<all.size();i++) {
			var b=all.get(i);
			b.discoverSlide();
			if (b.slide.sections==0 || lost[i]) continue;
			var old=plan.legs[i];
			double[] hip=s.toWorld(old.hip);
			double[] pad=plan.anchor[i]!=null && plan.mode[i]==CoreTargets.FOOT_PLANTED ? plan.anchor[i] : s.toWorld(plan.home(i));
			double floor=ground.top((int)Math.floor(pad[0]),(int)Math.floor(pad[2]));
			double rest=old.length-b.slide.extension();
			double wanted=0;
			if (Double.isFinite(floor) && !plan.lying()) {
				double vertical=hip[1]-floor-old.footR;
				double distance=Math.hypot(vertical,Math.hypot(hip[0]-pad[0],hip[2]-pad[2]));
				wanted=LimbSlide.legTravel(vertical,old.standH,distance,rest,b.slide.extension());
			}
			double speed=Math.hypot(plan.vCmd,plan.sideCmd);
			double[] forward=s.dirToWorld(plan.direction());
			double outer=plan.wCmd*((hip[2]-s.p[2])*forward[0]-(hip[0]-s.p[0])*forward[2]);
			double stride=Math.min(rest*0.14,Math.max(0,speed-4)*0.045+Math.max(0,-outer)*0.09);
			if(plan.jump==CorePlanner.JUMP_AIR){
                stride=0;
                wanted=s.v[1]>0?0:Math.max(wanted,b.slide.sections*.55);
            }
            if(plan.jump==CorePlanner.JUMP_LAND || cmd.low || plan.lying()) {
				stride=0;
				wanted*=0.6;
			}
			b.adjustSlide(wanted,stride);
			if (b.slide.changed()) {
				BlockPos p=b.getBlockPos();
				plan.legs[i]=new CoreLeg(new double[]{p.getX(),p.getY(),p.getZ()},b.facing().get2DDataValue(),b.hinges(),b.footCell(),false);
			}
		}
		for(int i=0;i<all.size();i++){
            var orders=plan.orders;
            if(orders.goal[i]==null || orders.player[i]==null)continue;
            var user=level.getServer().getPlayerList().getPlayer(orders.player[i]);
            var seat=user==null || !user.isAlive() || user.serverLevel()!=level?null:LimbSeat.authorized(user);
            if(seat==null || VsPhysics.shipAt(level,seat)!=shipObj || !all.get(i).controlledBy(user)){
                orders.cancel(i);
                orders.reason[i]="操作已交接";
            }
        }
        double originalTurn=cmd.turn,originalSpeed=cmd.speed,originalSide=cmd.side;
        if(requestTick!=Long.MIN_VALUE && level.getGameTime()-requestTick>=0 && level.getGameTime()-requestTick<=1 && !cmd.brake && cmd.manual
            && Math.hypot(cmd.speed,cmd.side)>.15 && straightCost>Math.min(leftCost,rightCost)+.12
            && plan.jump==CorePlanner.JUMP_NONE && s.tilt()<16){
            double nudge=Math.copySign(Math.min(14,(straightCost-Math.min(leftCost,rightCost))*10),leftCost-rightCost);
            if(Math.abs(cmd.turn)<20){
                cmd.turn+=nudge;
                double k=1-Math.min(.18,straightCost*.035);cmd.speed*=k;cmd.side*=k;
            }
        }
        CoreTargets tg = plan.tick(t, s, cmd, ground, hull);
        cmd.turn=originalTurn;cmd.speed=originalSpeed;cmd.side=originalSide;
		if (stalker!=null && StalkerCore.locking(ship)) {
			// The tail belongs to the launch even if the tripod would normally seek an extra grip.
			assist.clear();
			plan.brace=null;
		} else assist.tick(level,anchor,plan,s,ground,cmd);
		if (cmd.manual && hull!=null) footfall(level,s,tg,hull);
		if (TRACE_S50 && stalkerForward != null && hull != null) traceS50(level.getGameTime(), s, tg, hull);
		if (hull!=null && tg.mode==CoreTargets.NORMAL && level.getGameTime()>=nextSlipReport) {
			double miss=0;
			for (CorePose pose:plan.poses) if (pose!=null) miss=Math.max(miss,pose.miss);
			if (s.tilt()>31 || miss>1.5 || (hull.lastUsed<2 && Math.hypot(s.v[0],s.v[2])>1)) {
				nextSlipReport=level.getGameTime()+40;
				LOG.info("[limb-slip] ship={} tick={} tilt={} support={} modes={} reach={} speed={} brake={} turn={} velocity={} omega={} miss={}",
						ship,level.getGameTime(),s.tilt(),hull.lastUsed,Arrays.toString(tg.foot),Arrays.toString(tg.reach),
						cmd.speed,tg.brakeAccel,cmd.turn,Arrays.toString(s.v),Arrays.toString(s.w),miss);
			}
		}
		cmd.jump = false;
		cmd.lie = false;
		last = tg;
		if (ind != null) {
			ind.putCore(new LimbCoreSnapshot(tg, t, System.nanoTime()));
		}
		long until = level.getGameTime() + HOLD_TICKS;
		long[] sent = new long[all.size()];
		double[][] angles = new double[all.size()][];
		int k = 0;
		for (int i = 0; i < all.size(); i++) {
			CorePose p = lost[i] ? null : plan.poses[i];
			if (p == null) {
				continue;
			}
			double[] a = angles(p, joints[i]);
			all.get(i).coreDrive(a, until);
			sent[k] = keys[i];
			angles[k++] = a;
		}
		if (k > 0) {
			LimbJointsPacket.send(level, all.get(0).getBlockPos(), Arrays.copyOf(sent, k), Arrays.copyOf(angles, k));
		}
		if (cmd.speed != 0.0 || cmd.side!=0 || cmd.turn != 0.0 || cmd.flight!=null) {
			VsPhysics.wake(shipObj);   // a walker on the move is never frozen idle (QoS)
		}
		return true;
	}

	private static final int BUILT = 1, NOT_YET = 0, CANNOT = -1;

	/** The planner for these legs, the ship's centre of mass and its blocks as the hull: BUILT, NOT_YET (try again) or CANNOT. */
	private int build(ServerLevel level, Object shipObj, List<LimbBaseBlockEntity> all) {
		Vec3 com = VsPhysics.centerOfMassInShip(shipObj);
		AABB box = VsPhysics.localBounds(shipObj);
		double[][] boxes = box == null ? null : hullBoxes(level, box);
		if (com == null || boxes == null || boxes.length == 0) {
			return NOT_YET;
		}
		CoreLeg[] legs = new CoreLeg[all.size()];
		joints = new int[all.size()];
		for (int i = 0; i < legs.length; i++) {
			LimbBaseBlockEntity b = all.get(i);
			BlockPos p = b.getBlockPos();
			int[][] h = b.hinges();
			joints[i] = h.length;
			try {
				legs[i] = new CoreLeg(new double[] {p.getX(), p.getY(), p.getZ()}, b.facing().get2DDataValue(), h, b.footCell(), false);
			} catch (IllegalArgumentException e) {
				return CANNOT;
			}
		}
		CorePlanner fresh = new CorePlanner(legs, new double[] {com.x, com.y, com.z}, boxes, stalkerForward);
		if (stalkerForward != null && pilot == null && !LimbDrive.drives(ship)) {
			cmd.dir = fresh.direction();
		} else if (plan != null) {
			fresh.setDirection(new double[] {com.x, com.y, com.z}, plan.direction());
		}
		if (!(fresh.strideMax > 0.0)) return CANNOT;
		plan = fresh;
        // S50 contains an old single-leg editor preset. Its four legs use the paired gait.
        if (stalkerForward == null) for(var base:all) if(base.gaitDesign.length>0){
            try{
                var g=GaitProfile.capture(fresh);
                g.importFrom(GaitProfile.decode(base.gaitDesign));
                fresh.profile=g;
                break;
            }catch(java.io.IOException e){LOG.warn("Invalid gait at {}",base.getBlockPos(),e);}
        }
		lost = new boolean[legs.length];
		started = false;
		return BUILT;
	}

	/** The most cells of a ship's bounds read for its hull (64 x 64 x 64); a bigger ship is not planned. */
	static final int HULL_CELLS = 64 * 64 * 64;

	/**
	 * The ship's hull as the planner's clip boxes (shipyard, {minX, minY, minZ, maxX, maxY, maxZ}): its blocks with a
	 * collision shape in {@code bounds}, merged into as few boxes as runs allow (rows along x, then equal rows along z, then
	 * equal slabs along y). Not the bounds themselves: a leg swings beside the body inside them (LIMB-7b real client: one
	 * box for the ship left the quadruped no stroke at all - stride 0). The legs' moving parts are entities, not in it.
	 * Shipyard chunks not loaded: null (planned when they are).
	 */
	@Nullable
	static double[][] hullBoxes(ServerLevel level, AABB bounds) {
		int x0 = (int) Math.floor(bounds.minX), y0 = (int) Math.floor(bounds.minY), z0 = (int) Math.floor(bounds.minZ);
		int nx = (int) Math.ceil(bounds.maxX) - x0 + 1, ny = (int) Math.ceil(bounds.maxY) - y0 + 1, nz = (int) Math.ceil(bounds.maxZ) - z0 + 1;
		if (nx <= 0 || ny <= 0 || nz <= 0 || (long) nx * ny * nz > HULL_CELLS) {
			return null;
		}
		boolean[] solid = new boolean[nx * ny * nz];
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = 0; x < nx; x++) {
			for (int z = 0; z < nz; z++) {
				net.minecraft.world.level.chunk.LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, (x0 + x) >> 4, (z0 + z) >> 4);
				if (chunk == null) {
					return null;
				}
				for (int y = 0; y < ny; y++) {
					at.set(x0 + x, y0 + y, z0 + z);
					net.minecraft.world.level.block.state.BlockState st = chunk.getBlockState(at);
					solid[(y * nz + z) * nx + x] = !st.isAir() && !st.getCollisionShape(level, at).isEmpty();
				}
			}
		}
		return mergeBoxes(solid, nx, ny, nz, x0, y0, z0);
	}

	/** Greedy merge of solid cells (index (y * nz + z) * nx + x) into boxes, offset by (x0, y0, z0). Pure. */
	static double[][] mergeBoxes(boolean[] solid, int nx, int ny, int nz, int x0, int y0, int z0) {
		boolean[] used = new boolean[solid.length];
		List<double[]> out = new ArrayList<>();
		for (int y = 0; y < ny; y++) {
			for (int z = 0; z < nz; z++) {
				for (int x = 0; x < nx; x++) {
					if (!solid[(y * nz + z) * nx + x] || used[(y * nz + z) * nx + x]) {
						continue;
					}
					int w = 1;
					while (x + w < nx && free(solid, used, nx, nz, x + w, y, z)) {
						w++;
					}
					int d = 1;
					while (z + d < nz && rowFree(solid, used, nx, nz, x, w, y, z + d)) {
						d++;
					}
					int h = 1;
					while (y + h < ny && slabFree(solid, used, nx, nz, x, w, y + h, z, d)) {
						h++;
					}
					for (int yy = y; yy < y + h; yy++) {
						for (int zz = z; zz < z + d; zz++) {
							for (int xx = x; xx < x + w; xx++) {
								used[(yy * nz + zz) * nx + xx] = true;
							}
						}
					}
					out.add(new double[] {x0 + x, y0 + y, z0 + z, x0 + x + w, y0 + y + h, z0 + z + d});
				}
			}
		}
		return out.toArray(new double[0][]);
	}

	private static boolean free(boolean[] solid, boolean[] used, int nx, int nz, int x, int y, int z) {
		int i = (y * nz + z) * nx + x;
		return solid[i] && !used[i];
	}

	private static boolean rowFree(boolean[] solid, boolean[] used, int nx, int nz, int x, int w, int y, int z) {
		for (int xx = x; xx < x + w; xx++) {
			if (!free(solid, used, nx, nz, xx, y, z)) {
				return false;
			}
		}
		return true;
	}

	private static boolean slabFree(boolean[] solid, boolean[] used, int nx, int nz, int x, int w, int y, int z, int d) {
		for (int zz = z; zz < z + d; zz++) {
			if (!rowFree(solid, used, nx, nz, x, w, y, zz)) {
				return false;
			}
		}
		return true;
	}

	/** The ship as the planner reads it (main thread): centre of mass (world, shipyard), rotation, velocities. */
	@Nullable
	static CoreState state(Object shipObj) {
		Vec3 com = VsPhysics.centerOfMassInShip(shipObj);
		Vec3 w = com == null ? null : VsPhysics.pointToWorld(shipObj, com, false);
		org.joml.Quaterniond q = VsPhysics.rotation(shipObj);
		if (w == null || q == null || !Double.isFinite(w.x + w.y + w.z)) {
			return null;
		}
		CoreState s = new CoreState();
		s.p[0] = w.x;
		s.p[1] = w.y;
		s.p[2] = w.z;
		s.comB[0] = com.x;
		s.comB[1] = com.y;
		s.comB[2] = com.z;
		s.q = new double[] {q.w, q.x, q.y, q.z};
		Vec3 v = VsPhysics.linearVelocity(shipObj), om = VsPhysics.angularVelocity(shipObj);
		s.v[0] = v.x;
		s.v[1] = v.y;
		s.v[2] = v.z;
		s.w[0] = om.x;
		s.w[1] = om.y;
		s.w[2] = om.z;
		return s;
	}

	/** A leg's servo rows (pitch, yaw per joint) for pose {@code p}: hip pitch and yaw, knee pitch, the third joint's pitch (as LimbGait#targets). */
	static double[] angles(CorePose p, int joints) {
		double[] out = new double[2 * Math.max(1, joints)];
		out[0] = p.pitch[0];
		out[1] = p.yaw;
		for(int i=1;i<Math.min(joints,p.pitch.length);i++) out[2*i]=p.pitch[i];
		return out;
	}
}
