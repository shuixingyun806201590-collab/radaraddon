package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * LIMB-11 (server): the control helmet's link to its station (LimbStationRules: worn, bound, the station there, the newest
 * helmet, on a ship, near), giving a helmet out at the station, and the state each wearer's HUD shows (sent every
 * LimbStationRules#SEND_TICKS: the link's status; linked, the walker's legs, gait, speed and heading, and each tentacle's
 * task and hold). Top-level class.
 */
public final class LimbStation {
	static boolean enemyAi(ServerLevel level,long own,long id) {
		return id>0 && own!=id && com.yourname.radaraddon.compat.taov.TaovAllyIff.aiType(level,id)!=null
				&& !com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(level,id)
				&& !com.yourname.radaraddon.compat.taov.TaovAllyIff.isSameTeamOrAlly(level,own,id)
				&& !com.yourname.radaraddon.IffRegistry.isFriend(level,own,id);
	}
	private LimbStation() {}

	/** The station {@code p}'s helmet is bound to, there and loaded (null: none - not checked: token, ship, range). */
	@Nullable
	static LimbStationBlockEntity stationOf(ServerPlayer p) {
		ItemStack h = LimbHelmetItem.worn(p);
		BlockPos at = h.isEmpty() ? null : LimbHelmetItem.station(h);
		if (at == null || !p.level().dimension().location().toString().equals(LimbHelmetItem.dimension(h)) || !p.level().isLoaded(at)) {
			return null;
		}
		return p.level().getBlockEntity(at) instanceof LimbStationBlockEntity be ? be : null;
	}

	/** The link's status for {@code p} now (LimbStationRules). */
	public static int status(ServerPlayer p) {
		ItemStack h = LimbHelmetItem.worn(p);
		UUID token = h.isEmpty() ? null : LimbHelmetItem.token(h);
		LimbStationBlockEntity be = stationOf(p);
		boolean onShip = be != null && be.onShip();
		return LimbStationRules.status(!h.isEmpty(), token != null && LimbHelmetItem.station(h) != null, be != null, be != null && be.accepts(token),
				onShip, onShip ? distance(p, be) : Double.POSITIVE_INFINITY);
	}

	/** The station {@code p} commands now (its helmet's link is good), null none. */
	@Nullable
	public static LimbStationBlockEntity link(ServerPlayer p) {
		return status(p) == LimbStationRules.OK ? stationOf(p) : null;
	}

	/** The wearer's eye to the station's middle (blocks, world: a ship's station where its ship is now). */
	static double distance(ServerPlayer p, LimbStationBlockEntity be) {
		Vec3 c = Vec3.atCenterOf(be.getBlockPos());
		Object ship = VsPhysics.shipAt(be.getLevel(), be.getBlockPos());
		Vec3 w = ship == null ? c : VsPhysics.pointToWorld(ship, c, false);
		return w == null ? Double.POSITIVE_INFINITY : w.distanceTo(p.getEyePosition());
	}

	/**
	 * At the station's screen ({@code p} within LimbStationRules#ISSUE_RANGE): {@link LimbStationPacket#ISSUE} - a new working
	 * helmet (the old ones stop working), only on a ship; a setting - clamped and saved.
	 */
	static void order(ServerPlayer p, int op, BlockPos pos, int value) {
		if (!p.isAlive() || p.isSpectator() || !p.level().isLoaded(pos) || !(p.level().getBlockEntity(pos) instanceof LimbStationBlockEntity be)
				|| !ShipBlockAccess.isPlayerNear(p, p.level(), pos, LimbStationRules.ISSUE_RANGE)) {
			return;
		}
		if (op != LimbStationPacket.ISSUE) {
			be.set(op, value);
			return;
		}
		if (!be.onShip()) {
			say(p, "off_ship");
			return;
		}
		ItemStack helmet = be.issue(p);
		if (!p.getInventory().add(helmet)) {
			p.drop(helmet, false);
		}
		say(p, "issued");
	}

	/** Each ship's station settings (by ship id), as its tentacles read them; emptied when the server stops. */
	private static final java.util.Map<Long, Long> emptyUntil = new java.util.HashMap<>();
	private static final java.util.Map<Long, LimbStationSettings> BY_SHIP = new java.util.concurrent.ConcurrentHashMap<>();

	/** The settings the tentacles on ship {@code shipId} use at game time {@code now} (no fresh station: the defaults). */
	public static LimbStationSettings settings(long shipId, long now) {
		LimbStationSettings s = shipId == 0L ? null : BY_SHIP.get(shipId);
		return s == null || s.until < now ? LimbStationSettings.DEFAULT : s;
	}

	static void clear() {
		BY_SHIP.clear();
		emptyUntil.clear();
	}

	/** A station's tick (every LimbStationRules#INTERCEPT_TICKS): its settings to its ship's tentacles; the automatic grab. */
	static void publish(ServerLevel level, LimbStationBlockEntity be) {
		Object ship = VsPhysics.shipAt(level, be.getBlockPos());
		long id = VsPhysics.shipId(ship);
		if (ship == null || id == 0L) {
			return;
		}
		long now = level.getGameTime();
		BY_SHIP.put(id, new LimbStationSettings(be.swing(), be.attack(), be.standby(), be.auto(), now + 3L * LimbStationRules.INTERCEPT_TICKS));
		if (be.auto() != 0) {
			intercept(level, be, ship, id);
		}
	}

	/**
	 * LIMB-11 (user 11-18 「类似于近防炮的拦截 敌机进了触手范围就能尝试直接抓取敌方飞机」): each free tentacle of the station's ship
	 * (nothing held, no task, not holding the hull up) takes the nearest target in its reach that no other tentacle has:
	 * a living thing the settings allow (LimbStationRules#livingTarget) - grabbed and slammed; another ship that is not a
	 * friend (IffRegistry) moving at LimbStationRules#CRAFT_SPEED or more - grabbed where its box is nearest and held there.
	 */
	static void intercept(ServerLevel level, LimbStationBlockEntity be, Object ship, long ownId) {
		scan(level,be.getBlockPos(),ship,ownId,be.auto(),be.holder().isEmpty()?null:level.getServer().getPlayerList().getPlayerByName(be.holder()));
	}

	private static void scan(ServerLevel level,BlockPos pos,Object ship,long ownId,int auto,ServerPlayer holder) {
		if (ship==null || StalkerUnit.active(ownId) || com.yourname.radaraddon.compat.taov.TaovAllyIff.aiType(level,ownId)!=null) return;
		List<LimbBaseBlockEntity> ts=LimbTentacleOps.allTips(level,pos);
        ts.removeIf(b->b.operator!=null && (holder==null || !b.controlledBy(holder)));
		var emitters=ts.stream().filter(LimbBaseBlockEntity::lance).toList();
        boolean assigned=false;
        java.util.Set<Object> taken = new java.util.HashSet<>();
		for (LimbBaseBlockEntity b : ts) {
			LimbTentacle c = b.tentacleControl();
			if (c != null && c.grabTarget() != null) {
				taken.add(c.grabTarget());
			}
			if (c != null && c.heldId() != null) {
				taken.add(c.heldId());
			}
			if (c != null && c.targetShip() >= 0L) {
				taken.add(c.targetShip());
			}
		}
		for (LimbBaseBlockEntity b : ts) {
			if (b.lance() && assigned) continue;
            if (b.lance()) assigned=true;
            LimbTentacle c = b.tentacleControl();
            Vec3 base = c == null ? null : LimbTentacle.toWorld(ship, b.getBlockPos(), new double[] {0.5, 0.5, 0.5});
			if (c == null || base == null || c.busy() || c.anchoring() || c.holding() != LimbTentacleWheel.HOLD_NONE || !Double.isFinite(c.reach())) {
				continue;
			}
			double reach = b.lance() ? 64 : c.reach();
			net.minecraft.world.phys.AABB around = new net.minecraft.world.phys.AABB(base, base).inflate(reach);
			net.minecraft.world.entity.LivingEntity mob = null;
			double best = reach * reach;
			if ((auto & (LimbStationRules.AUTO_MOBS | LimbStationRules.AUTO_PLAYERS)) != 0) {
				for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, around)) {
					double d = e.getBoundingBox().getCenter().distanceToSqr(base);
					if (d >= best || !e.isAlive() || e.isSpectator() || (b.lance() ? e instanceof net.minecraft.world.entity.player.Player : taken.contains(e.getUUID()))
							|| e instanceof com.yourname.radaraddon.campaign.soldier.FriendlySoldier
							|| holder!=null && holder.isAlliedTo(e)) {
						continue;
					}
					// its crew: seated on it or standing on its deck now (VsPhysics#entityShip). Not "inside its box" (real client
					// 11-19 run 3: the box holds the assembled tentacle's blocks - a husk in front, in reach, counted as crew)
					boolean crew = VsPhysics.shipId(VsPhysics.entityShip(e)) == ownId;
					net.minecraft.server.level.ServerPlayer pl = e instanceof net.minecraft.server.level.ServerPlayer sp ? sp : null;
					if (LimbStationRules.livingTarget(auto, pl != null, e instanceof net.minecraft.world.entity.monster.Enemy
							|| e instanceof com.yourname.radaraddon.campaign.soldier.SiegeSoldier,
							e.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES), crew || e == holder, level.getServer().isPvpAllowed(),
							pl == null || holder == null || holder.canHarmPlayer(pl), pl != null && (pl.isCreative() || pl.isSpectator()))) {
						mob = e;
						best = d;
					}
				}
			}
			if (mob != null) {
				if (b.lance()) {
                    for (var arm:emitters) arm.emitter.track(level,mob,null,null);
                    continue;
                }
                c.grabAndStrike(mob);
				taken.add(mob.getUUID());
				continue;
			}
			if ((auto & (LimbStationRules.AUTO_CRAFT|LimbStationRules.AUTO_MOBS)) == 0) {
				continue;
			}
			for (Object other : VsPhysics.rayShips(level,base.add(-reach,-reach,-reach),base.add(reach,reach,reach))) {
				long oid = VsPhysics.shipId(other);
				net.minecraft.world.phys.AABB box = oid == ownId || !b.lance() && taken.contains(oid) ? null : VsPhysics.worldBounds(other);
				if (box == null || !box.intersects(around)) {
					continue;
				}
				Vec3 near = new Vec3(Math.max(box.minX, Math.min(box.maxX, base.x)), Math.max(box.minY, Math.min(box.maxY, base.y)), Math.max(box.minZ, Math.min(box.maxZ, base.z)));
				double d = near.distanceToSqr(base);
				if (d>=best || com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(level,oid)) continue;
				if ((auto&LimbStationRules.AUTO_MOBS)!=0 && enemyAi(level,ownId,oid)) {
					Vec3 toward=box.getCenter().subtract(base).normalize();
					Vec3 start=VsPhysics.pointToLocal(other,base,false);
					Vec3 dir=VsPhysics.directionToLocal(other,toward,false);
					if (start==null || dir==null || dir.lengthSqr()<1e-6) continue;
					for(double step=0.25;step<=Math.min(reach,96);step+=0.45) {
						Vec3 local=start.add(dir.scale(step));
						BlockPos cell=BlockPos.containing(local);
						if (!level.isLoaded(cell) || level.getBlockState(cell).isAir()) continue;
						if (VsPhysics.shipId(VsPhysics.shipAt(level,cell))!=oid) break;
						if (b.lance()) {
                            for (var arm:emitters) arm.emitter.track(level,null,other,local);
                            break;
                        }
                        c.autoSting(other,local,toward,ownId);
						taken.add(oid);
						break;
					}
					if (taken.contains(oid) || b.lance() && b.emitter.tracking(level)) break;
					continue;
				}
				if (d < best && LimbStationRules.craftTarget(auto, com.yourname.radaraddon.IffRegistry.isFriend(level, ownId, oid), VsPhysics.linearVelocity(other).length())) {
					Vec3 local = VsPhysics.pointToLocal(other, near, false);
					if (local != null) {
						if (b.lance()) {
                            for (var arm:emitters) arm.emitter.track(level,null,other,local);
                            break;
                        }
                        c.grabShip(other, local, false, null);
						taken.add(oid);
						break;
					}
				}
			}
		}
	}

	/** Every server tick (LimbStationEvents): the state to each helmet wearer every LimbStationRules#SEND_TICKS. */
	static void tick(MinecraftServer server) {
		if (server.getTickCount() % LimbStationRules.SEND_TICKS != 0) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity seat && LimbSeat.cell(p) != null) {
				BlockPos at = LimbSeat.authorized(p);
				if (at == null) continue;
				ServerLevel level = p.serverLevel();
				long id = VsPhysics.shipId(VsPhysics.shipAt(level, at));
				if (id < 0 || emptyUntil.getOrDefault(id, -1L) > level.getGameTime()) continue;
				LimbStationStatePacket snapshot = state(level, at, seat.seatFacing(),p);
				if (snapshot.tasks.length>0 && server.getTickCount()%LimbStationRules.INTERCEPT_TICKS==0
						&& settings(id,level.getGameTime())==LimbStationSettings.DEFAULT && seat.tickCount>12)
					scan(level,at,VsPhysics.shipAt(level,at),id,LimbStationRules.AUTO_MOBS,p);
				if (snapshot.tasks.length == 0 && snapshot.legs == 0) {
					if (emptyUntil.size() >= 256) emptyUntil.clear();
					emptyUntil.put(id, level.getGameTime() + 40);
					continue;
				}
				LimbDriveNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), snapshot);
				continue;
			}
			if (LimbHelmetItem.worn(p).isEmpty()) {
				continue;
			}
			int st = status(p);
			LimbStationBlockEntity be = st == LimbStationRules.OK ? stationOf(p) : null;
			LimbDriveNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), be == null
					? new LimbStationStatePacket(0L, (byte) st, (byte) 0, (byte) 0, 0F, 0F, new byte[0], new byte[0])
					: state(p.serverLevel(), be.getBlockPos(), be.getBlockState().getValue(LimbStationBlock.FACING),p));
		}
	}

	/** What the HUD shows of the station's ship: its legs (count, gait), speed, heading, each tentacle's task and hold. */
	static LimbStationStatePacket state(ServerLevel level, LimbStationBlockEntity be) {
		return state(level, be.getBlockPos(), be.getBlockState().getValue(LimbStationBlock.FACING),null);
	}

	private static LimbStationStatePacket state(ServerLevel level, BlockPos at, net.minecraft.core.Direction f, ServerPlayer viewer) {
		List<LimbBaseBlockEntity> legs = LimbWalk.legs(level, at);
		List<LimbBaseBlockEntity> ts = LimbTentacleOps.allTips(level, at);
		int n = Math.min(ts.size(), LimbStationStatePacket.MAX_TENTACLES);
		byte[] tasks = new byte[n], holds = new byte[n];
		for (int i = 0; i < n; i++) {
			LimbTentacle c = ts.get(i).tentacleControl();
			tasks[i] = (byte) (ts.get(i).lance() ? ts.get(i).emitter.status() : c == null ? LimbTentacle.TASK_NONE : c.task());
			holds[i] = (byte) (c == null ? LimbTentacleWheel.HOLD_NONE : c.holding());
		}
		Object ship = VsPhysics.shipAt(level, at);
		Vec3 v = VsPhysics.linearVelocity(ship);
		LimbCoreWalker walker = LimbCoreWalkers.walker(VsPhysics.shipId(ship));
		var plan = walker == null ? null : walker.planner();
		int gait = plan == null ? (legs.isEmpty() ? LimbDriveLogic.LYING : LimbDrive.walkerState(legs))
				: plan.lying() ? LimbDriveLogic.LYING : plan.jump != 0 ? LimbDriveLogic.BUSY
				: Math.abs(plan.vCmd) > 0.05 ? LimbDriveLogic.WALKING
				: Math.abs(plan.wCmd) > 0.05 ? LimbDriveLogic.SPINNING : LimbDriveLogic.STANDING;
		Vec3 fwd = VsPhysics.directionToWorld(ship, new Vec3(f.getStepX(), 0, f.getStepZ()), false);
		float heading = fwd == null ? 0F : (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
		LimbCrawl crawl = LimbCrawl.of(level, at);   // LIMB-12: a hull crawling on its tentacles
		var snapshot = new LimbStationStatePacket(at.asLong(), (byte) LimbStationRules.OK, (byte) Math.min(127, legs.size()),
				(byte) gait, (float) v.length(), heading, tasks, holds,
				(byte) (crawl == null ? -1 : Math.min(127, crawl.grips())), crawl == null ? Float.NaN : (float) crawl.left(),
				crawl == null ? 0 : LimbStationStatePacket.why(crawl.why()));
		Vec3 side = VsPhysics.directionToWorld(ship, new Vec3(-f.getStepZ(),0,f.getStepX()),false);
		if (fwd != null) snapshot.pitch=(float)Math.toDegrees(Math.asin(Math.max(-1,Math.min(1,fwd.y))));
		if (side != null) snapshot.roll=(float)Math.toDegrees(Math.asin(Math.max(-1,Math.min(1,side.y))));
		if (plan != null) {
			for (int i=0; i<plan.n; i++) {
				if(viewer!=null && viewer.getUUID().equals(plan.orders.player[i]) && plan.orders.showUntil[i]>level.getGameTime()*.05){
                    String why=plan.orders.reason[i];
                    var contact=plan.orders.active[i]?plan.to[i]:null;
                    snapshot.footHint="腿 "+(i+1)+" · "+why+(contact==null?"":String.format(java.util.Locale.ROOT,"  %.1f / %.1f / %.1f",contact[0],contact[1],contact[2]));
                }
                if (i<32 && plan.mode[i]==com.yourname.radaraddon.limb.core.CoreTargets.FOOT_LOST) snapshot.failed |= 1<<i;
				if (plan.mode[i]==com.yourname.radaraddon.limb.core.CoreTargets.FOOT_PLANTED) snapshot.planted++;
				snapshot.span=Math.max(snapshot.span,(float)plan.legs[i].reachMax);
			}
			if (walker.pilot != null) snapshot.nav=(byte)(walker.pilot.escort ? 2 : 1);
		}
		int priority=0;
		for (int i=0;i<n;i++) {
			var arm=ts.get(i).tentacleControl();
			if (arm==null) continue;
			int role=arm.handFlags(viewer);
			snapshot.roles[i]=(byte)role;
			int rank=(role&ClawGuide.DIRECT)!=0 ? 3 :
					viewer!=null && arm.movableBy(viewer) ? (holds[i]!=0 ? 2 :
					(tasks[i]==LimbTentacle.TASK_GRAB || tasks[i]==LimbTentacle.TASK_SHIPGRAB ? 1 : 0)) : 0;
			if (rank<=priority || arm.grip()==null || !Double.isFinite(arm.reach()) || arm.reach()<=0) continue;
			Vec3 root=VsPhysics.pointToWorld(ship,Vec3.atCenterOf(ts.get(i).getBlockPos()),false);
			if (root==null) continue;
			Vec3 tip=arm.grip();
			double length=tip.distanceTo(root), error=arm.handError();
			if (!Double.isFinite(length+error)) continue;
			priority=rank;
			if (arm.atLimit(root)) snapshot.roles[i]|=ClawGuide.LIMIT;
			snapshot.focus=i;
			snapshot.tipX=tip.x; snapshot.tipY=tip.y; snapshot.tipZ=tip.z;
			snapshot.extension=(float)length;
			snapshot.reach=(float)arm.reach();
			snapshot.error=(float)error;
		}
		long prior=-1;
		for (var base:ts) {
			var arm=base.tentacleControl();
			if (arm==null || arm.task()!=LimbTentacle.TASK_SHIPHOLD || arm.targetShip()==prior) continue;
			prior=arm.targetShip();
			var target=VsPhysics.shipById(level,prior);
			if (target==null) continue;
			double ratio=VsPhysics.inertiaMassOrNaN(target)/VsPhysics.inertiaMassOrNaN(ship);
			if (Double.isFinite(ratio)) snapshot.load=Math.max(snapshot.load,(float)ratio);
		}
		return snapshot;
	}

	static void say(ServerPlayer p, String key) {
		p.displayClientMessage(Component.translatable("message.radaraddon.limb_station." + key), true);
	}
}
