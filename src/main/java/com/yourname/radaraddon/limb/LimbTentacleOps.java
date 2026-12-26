package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;

/**
 * LIMB-10 (user 11-18 「玩家在驾驶座或者有驾驶员时可以操纵这个机械触手」): the driver's tentacle orders (LimbTentaclePacket), on
 * the server's main thread. The sender must sit on a Create seat on a ship with tentacles, or (LIMB-11) wear the control
 * helmet of that ship's station (#controlAt); what the crosshair was on is
 * checked again here (the living thing exists, is near and may be grabbed; the block is solid; a ship's block is another
 * ship's) and the order must be one the wheel offers for it (LimbTentacleWheel#offered). The tentacle that does it: for a
 * grab, the nearest free one that reaches the target ("有一定的智能"); for what is held, the ones holding; draw back: all.
 * Top-level class.
 */
public final class LimbTentacleOps {
	/** The furthest an order's target may be from the driver (blocks). */
	public static final double RANGE = LimbTentacleWheel.RANGE;
	/** A grab's target must be this much within a tentacle's reach of its base (blocks). */
	public static final double REACH_SLACK = 1.5;

	private LimbTentacleOps() {}

	static void receive(@Nullable ServerPlayer p, LimbTentaclePacket m) {
		if (p == null || !p.isAlive() || p.isSpectator()) {
			return;
		}
		ServerLevel level = p.serverLevel();
		// A held input can arrive every other tick. Scan the authorized hull once.
		BlockPos at = m.order==LimbTentacleWheel.GUIDE ? LimbSeat.authorized(p) : null;
		if (at==null) at=controlAt(p);
		if (m.order==LimbTentacleWheel.GUIDE && (at==null || at.asLong()!=m.block || m.aim<0 || m.aim>5)) return;
		if (at == null) {
			say(p, LimbTentacleWheel.refusal(false, 0.0, false, false, false, false, false));
			return;
		}
		Object ship = VsPhysics.shipAt(level, at);
		if (ship == null) {
			return;
		}
		List<LimbBaseBlockEntity> ts = allTips(level, at);
        ts.removeIf(b -> !b.controlledBy(p));
        if(ts.isEmpty()){say(p,"no_arms");return;}
        if (m.order==LimbTentacleWheel.GUIDE && m.aim>=3) {
            Vec3 point=new Vec3(m.x,m.y,m.z);
            if (m.aim!=4 && !(point.distanceToSqr(p.getEyePosition())<=(RANGE+4)*(RANGE+4))) return;
            for (var arm:ts) if (arm.lance()) {
                if (m.aim==5) arm.emitter.preview(level,point);
                else arm.emitter.manual(level,p,m.aim==3 ? point : null);
            }
            return;
        }
        ts.removeIf(LimbBaseBlockEntity::lance);
		if (ts.isEmpty()) {
			say(p, "no_tentacle");
			return;
		}
		Vec3 hit = new Vec3(m.x, m.y, m.z);
		String far = LimbTentacleWheel.refusal(true, Double.isFinite(m.x + m.y + m.z) ? hit.distanceTo(p.getEyePosition()) : Double.NaN, false, false, false, false, false);
		if (far != null) {
			say(p, far);
			return;
		}
		if (m.order==LimbTentacleWheel.GUIDE) {
			// A free arm may hand off only beyond its comfortable reach, with
			// hysteresis. Never transfer a live hold or a supporting contact.
			LimbTentacle current=null, best=null;
			double score=Double.POSITIVE_INFINITY;
			for (LimbBaseBlockEntity b:ts) {
				LimbTentacle arm=b.tentacleControl();
				if (arm==null) continue;
				boolean owned=arm.guidedBy(p);
				if (owned) {
					current=arm;
					if (m.aim==0) {arm.guide(p,null); return;}
					if (!arm.freeGuide()) {arm.guide(p,hit); return;}
				}
				if (m.aim==0 || !owned && !arm.canGuide(p,m.aim==2)) continue;
				Vec3 base=LimbTentacle.toWorld(ship,b.getBlockPos(),new double[]{0.5,0.5,0.5});
				if (base==null || arm.grip()==null) continue;
				double d=base.distanceTo(hit);
				if (owned && d<=arm.reach()*0.92) {arm.guide(p,hit); return;}
				double rank=ClawGuide.score(arm.reach(),d,arm.grip().distanceTo(hit),owned);
				if (rank<score) {best=arm; score=rank;}
			}
			if (best!=null) {
				if (current!=null && current!=best) current.guide(p,null);
				best.guide(p,hit);
			}
			return;
		}
		// what the crosshair is on, as the server sees it
		Entity e = m.entity >= 0 ? level.getEntity(m.entity) : null;
		LivingEntity mob = e instanceof LivingEntity le && le.isAlive() && le != p && le.distanceTo(p) <= RANGE ? le : null;
		BlockPos block = BlockPos.of(m.block);
		boolean solid = mob == null && level.isLoaded(block) && !level.getBlockState(block).getCollisionShape(level, block).isEmpty();
		Object other = solid ? VsPhysics.shipAt(level, block) : null;
		boolean onShip = other != null && VsPhysics.shipId(other) != VsPhysics.shipId(ship);
		net.minecraft.core.Direction face = m.face >= 0 && m.face < 6 ? net.minecraft.core.Direction.from3DDataValue(m.face) : net.minecraft.core.Direction.UP;
		int aim = LimbTentacleWheel.aimOf(solid, face.getStepY(), onShip, mob != null);
		int hold = LimbTentacleWheel.HOLD_NONE;
		for (LimbBaseBlockEntity b : ts) {
			LimbTentacle c = b.tentacleControl();
			hold = Math.max(hold, c == null ? 0 : c.holding());
		}
		if (!LimbTentacleWheel.offered(m.order, aim, hold)) {
			say(p, "not_offered");
			return;
		}
		switch (m.order) {
			case LimbTentacleWheel.GRAB -> grab(p, ts, mob,false);
			case LimbTentacleWheel.EXTRACT -> {
				if (!solid || VsPhysics.shipId(other)==VsPhysics.shipId(ship) || !p.mayBuild()) return;
				Vec3 surface=onShip?VsPhysics.pointToWorld(other,Vec3.atCenterOf(block),false):Vec3.atCenterOf(block);
				if (surface==null || surface.distanceTo(hit)>1.8) return;
				Vec3 into=Vec3.atLowerCornerOf(face.getNormal()).scale(-1);
				if (onShip) into=VsPhysics.directionToWorld(other,into,false);
				if (into==null) return;
				LivingEntity best=null;
				double score=Double.POSITIVE_INFINITY;
				for (LivingEntity unit:level.getEntitiesOfClass(LivingEntity.class,new net.minecraft.world.phys.AABB(hit,hit.add(into.scale(9))).inflate(3))) {
					if (unit==p || !unit.isAlive() || unit.isSpectator() || p.isAlliedTo(unit)
							|| unit.distanceTo(p)>RANGE || cannotGrab(p,unit)!=null
							|| VsPhysics.shipId(VsPhysics.entityShip(unit))==VsPhysics.shipId(ship)) continue;
					Vec3 rel=unit.getBoundingBox().getCenter().subtract(hit);
					double depth=rel.dot(into), lateral=rel.subtract(into.scale(depth)).length();
					if (depth>0 && depth<9 && lateral<2.75 && depth+lateral*3<score) {
						score=depth+lateral*3; best=unit;
					}
				}
				if (best!=null) grab(p,ts,best,true); else say(p,"no_extract");
			}
			case LimbTentacleWheel.SLAM -> eachHolding(ts, c -> {
				if (c.holding() == LimbTentacleWheel.HOLD_SHIP) {
					c.slamShip(p);   // LIMB-10 D: again and again, each landing damaging the ship
				} else {
					c.slam(aim == LimbTentacleWheel.AIM_GROUND ? top(block) : null, p);
				}
			});
			case LimbTentacleWheel.FLING -> eachHolding(ts, c -> c.fling(p));
			case LimbTentacleWheel.PLACE -> eachHolding(ts, c -> {
				if (c.holding() == LimbTentacleWheel.HOLD_SHIP) {
					c.placeShip(top(block), p);
				} else {
					c.place(top(block), p);
				}
			});
			case LimbTentacleWheel.RELEASE -> eachHolding(ts, c -> { StalkerUnit.takeOver(c); c.release(); });
			case LimbTentacleWheel.MOVE -> {
				// LIMB-12: the hull crawls to the crosshair on its tentacles (only a hull without legs)
				String why = solid && !onShip ? LimbCrawl.go(level, ts.get(0).getBlockPos(), hit, Vec3.atLowerCornerOf(face.getNormal())) : "no_ground";
				say(p, why == null ? "move" : "move_" + why);
			}
			case LimbTentacleWheel.RETRACT -> {
				LimbCrawl.stop(level, ts.get(0).getBlockPos());   // LIMB-12: a crawling hull lets go too
				for (LimbBaseBlockEntity b : ts) {
					LimbTentacle c = b.tentacleControl();
					if (c != null) {
						StalkerUnit.takeOver(c);
						c.rest();
					}
				}
				say(p, "retract");
			}
			case LimbTentacleWheel.BRACE, LimbTentacleWheel.HANG -> {
				// LIMB-10 C: the nearest free tentacle reaching the face's point holds the hull up from it / hangs it there
				Vec3 n = Vec3.atLowerCornerOf(face.getNormal());
				Vec3 on = new Vec3(block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5).add(n.scale(0.5));
				if (other!=null || on.distanceTo(hit)>1.6) {say(p,"out_of_reach");return;}
				LimbCrawl.stop(level,at);
				LimbTentacle t = nearestFree(p, ts, on);
				if (t == null) {
					t = nearestAnchoring(p, ts, on);   // none free: a bracing / hanging one moves its hold here
				}
				if (t == null) {
					say(p, "out_of_reach");
				} else {
					// One position servo per hull. Automatic ship-lifting braces remain separate.
					for (var base:ts) {
						var old=base.tentacleControl();
						if (old!=null && old!=t && old.task()==LimbTentacle.TASK_HANG) old.rest();
					}
					t.hang(on, n, block, p);
					say(p, "hang");
				}
			}
			case LimbTentacleWheel.LIFT_SHIP, LimbTentacleWheel.STING, LimbTentacleWheel.SWARM -> ship(p, ship, ts, other, hit, block, face, m.order);
			default -> say(p, "not_offered");
		}
	}

	/**
	 * Where {@code p} commands tentacles from: the Create seat they sit on, on a ship with tentacles; else the station their
	 * control helmet commands (LIMB-11 LimbStation#link); null: neither.
	 */
	@Nullable
	static BlockPos controlAt(ServerPlayer p) {
		BlockPos at = LimbSeat.authorized(p);
		if (at != null && VsPhysics.shipAt(p.serverLevel(), at) != null && !tentacles(p.serverLevel(), at).isEmpty()) return at;
		if (p.getVehicle() instanceof CrewSeatEntity && LimbSeat.cell(p) != null) return null;
		LimbStationBlockEntity st = LimbStation.link(p);
		return st == null ? null : st.getBlockPos();
	}

	/** The nearest free tentacle (nothing held, no task) whose reach takes in {@code at}; null: none. */
	@Nullable
	static LimbTentacle nearestFree(ServerPlayer p, List<LimbBaseBlockEntity> ts, Vec3 at) {
		LimbTentacle best = null;
		double bestD = Double.POSITIVE_INFINITY;
		for (LimbBaseBlockEntity b : ts) {
			LimbTentacle t = b.tentacleControl();
			Vec3 base = t == null ? null : LimbTentacle.toWorld(VsPhysics.shipAt(p.serverLevel(), b.getBlockPos()), b.getBlockPos(), new double[] {0.5, 0.5, 0.5});
			// LIMB-12: an arm crawling may be taken when its hull stays held without it - after every free one (+1000)
			boolean crawling = t != null && t.task() == LimbTentacle.TASK_GRIP;
			if (t == null || base == null || (crawling ? !LimbCrawl.mayBorrow(p.serverLevel(), b.getBlockPos()) : t.busy())
					|| t.holding() != LimbTentacleWheel.HOLD_NONE) {
				continue;
			}
			double d = base.distanceTo(at);
			double score = d;   // ship / point orders: the nearest base, as before (LIMB-IK2: the claw-way cost is for mob grabs)
			if (crawling && !(Double.isFinite(t.reach()) && d > t.reach() + REACH_SLACK)) {
				score += 1000.0;
			}
			if (score < bestD && (!Double.isFinite(t.reach()) || d <= t.reach() + REACH_SLACK)) {
				best = t;
				bestD = score;
			}
		}
		return best;
	}

	/**
	 * LIMB-IK2 P2: which free arm takes an order at {@code at} - legacy: the nearest base; ik2: about the time to get there,
	 * the claw's way from where it is now plus half the base's distance (an arm already near it, or reaching that way, goes;
	 * two arms side by side do not both swing across to the far side).
	 */
	static double cost(LimbTentacle t, double baseDist, Vec3 at) {
		if (!LimbTentacleConfig.p1() || t.grip() == null) {
			return baseDist;
		}
		return t.grip().distanceTo(at) + 0.5 * baseDist;
	}

	/** The nearest tentacle holding the hull up or hanging it whose reach takes in {@code at}; null: none. */
	@Nullable
	static LimbTentacle nearestAnchoring(ServerPlayer p, List<LimbBaseBlockEntity> ts, Vec3 at) {
		LimbTentacle best = null;
		double bestD = Double.POSITIVE_INFINITY;
		for (LimbBaseBlockEntity b : ts) {
			LimbTentacle t = b.tentacleControl();
			Vec3 base = t == null ? null : LimbTentacle.toWorld(VsPhysics.shipAt(p.serverLevel(), b.getBlockPos()), b.getBlockPos(), new double[] {0.5, 0.5, 0.5});
			if (t == null || base == null || !t.anchoring()) {
				continue;
			}
			double d = base.distanceTo(at);
			if (d < bestD && (!Double.isFinite(t.reach()) || d <= t.reach() + REACH_SLACK)) {
				best = t;
				bestD = d;
			}
		}
		return best;
	}

	/**
	 * LIMB-10 D (user 11-18): an order on another ship {@code other} at world point {@code hit}. Lift it: the nearest free
	 * tentacle grabs it and carries it up - whatever it weighs (LIMB-14: the rope pulls both ships, the lighter one moves;
	 * several may hold one ship). Sting it: the nearest free tentacle stings there, straight into the
	 * face that was hit ({@code face}: the crosshair's, in the ship's own frame). Swarm it (a formation): the nearest free
	 * tentacle holds it where it is, every other free one stings the same block side by side ({@link #SWARM_SPREAD} apart),
	 * pulling out and slamming whoever the breach shows. (Real client 11-18: stingers a whole block apart on a 3-wide cabin
	 * hit its corners and dug along the side walls, never into it.)
	 */
	static void ship(ServerPlayer p, Object own, List<LimbBaseBlockEntity> ts, @Nullable Object other, Vec3 hit, BlockPos block, net.minecraft.core.Direction face, int order) {
		if (other == null) {
			return;
		}
		ServerLevel level = p.serverLevel();
		Vec3 local = VsPhysics.pointToLocal(other, hit, false);
		if (local == null) {
			return;
		}
		if (order == LimbTentacleWheel.LIFT_SHIP) {
			// LIMB-14 (user 11-19 「取消抓取vs目标对重力的限制」): no weight rule - the rope pulls both ships, the lighter one moves
			// (LimbTentacle#publishShipHold). (VsPhysics.mass read Ship#getMass, which VS 2.3's Ship has not: every ship weighed its
			// fallback 100 t, so a first holder was always refused - 「太重？ 就这一个木头方块能重到哪里去？」.)
			LimbTentacle t = nearestFree(p, ts, hit);
			if (t == null) {
				say(p, "out_of_reach");
				return;
			}
			t.grabShip(other, local, true, p);
			if (p.getVehicle() instanceof CrewSeatEntity) cooperate(p, ts, t, other, local, block);
			say(p, "lift_ship");
			return;
		}
		List<LimbTentacle> free = new ArrayList<>();
		for (LimbBaseBlockEntity b : ts) {
			LimbTentacle c = b.tentacleControl();
			Vec3 base = c == null ? null : LimbTentacle.toWorld(VsPhysics.shipAt(level, b.getBlockPos()), b.getBlockPos(), new double[] {0.5, 0.5, 0.5});
			if (c != null && base != null && !c.busy() && c.holding() == LimbTentacleWheel.HOLD_NONE
					&& (!Double.isFinite(c.reach()) || base.distanceTo(hit) <= c.reach() + REACH_SLACK)) {
				free.add(c);
			}
		}
		if (free.isEmpty()) {
			say(p, "out_of_reach");
			return;
		}
		// into the face: its inward normal in the ship's frame, turned into the world (the look's way when unknown)
		Vec3 inLocal = Vec3.atLowerCornerOf(face.getNormal()).scale(-1.0);
		Vec3 dir = VsPhysics.directionToWorld(other, inLocal, false);
		if (dir == null || dir.lengthSqr() < 1.0e-9) {
			dir = hit.subtract(p.getEyePosition()).normalize();
		}
		if (order == LimbTentacleWheel.STING) {
			LimbTentacle t = nearestFree(p, ts, hit);
			if (t != null) {
				t.sting(other, local, dir, false, p);
				say(p, "sting");
			}
			return;
		}
		// the formation: one holds (when there are two or more), the rest sting round the point, a block apart
		LimbTentacle holder = free.size() >= 2 ? nearestFree(p, ts, hit) : null;
		if (holder != null) {
			holder.grabShip(other, local, false, p);
			free.remove(holder);
		}
		// side by side along the face (the ship's frame): a horizontal axis of it (a top / bottom face: x)
		Vec3 sideLocal = face.getAxis() == net.minecraft.core.Direction.Axis.X ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
		for (int i = 0; i < free.size(); i++) {
			double off = i == 0 ? 0.0 : (i % 2 == 1 ? 1 : -1) * SWARM_SPREAD * ((i + 1) / 2);
			Vec3 spot=local.add(sideLocal.scale(off));
			BlockPos solidCell=BlockPos.containing(spot.add(Vec3.atLowerCornerOf(face.getNormal()).scale(-0.15)));
			if (!level.isLoaded(solidCell) || level.getBlockState(solidCell).isAir()
					|| VsPhysics.shipId(VsPhysics.shipAt(level,solidCell))!=VsPhysics.shipId(other)) spot=local;
			free.get(i).sting(other, spot, dir, true, p);
			free.get(i).stagger(i*3);
		}
		say(p, "swarm");
	}

	/** A formation's stingers this far apart along the face (blocks: the same block for the first three). */
	public static final double SWARM_SPREAD = 1.25;

	/** At most this many tentacles count toward lifting one ship (LIMB-10 D: its mass under this ship's times them). */
	public static final int MAX_HOLDERS = 4;

	/** Separate solid grip points. Reserve at most one helper and one idle outrigger. */
	private static void cooperate(ServerPlayer p, List<LimbBaseBlockEntity> ts, LimbTentacle main, Object other, Vec3 local, BlockPos block) {
		if (ts.size() < 2) return;
		ServerLevel level = p.serverLevel();
		Object own = VsPhysics.shipAt(level,ts.get(0).getBlockPos());
		if (own == null || LimbCrawl.of(level, ts.get(0).getBlockPos()) != null) return;
		double ratio = VsPhysics.inertiaMassOrNaN(other) / VsPhysics.inertiaMassOrNaN(own);
		if (!(ratio >= 0.25)) return;
		boolean assisted = false;
		for (var b : ts) {
			var arm = b.tentacleControl();
			if (arm == null || arm == main || arm.task()!=LimbTentacle.TASK_NONE || arm.busy() || !(arm.reach()>0)) continue;
			Vec3 base = VsPhysics.pointToWorld(own, Vec3.atCenterOf(b.getBlockPos()),false);
			if (base == null) continue;
			if (!assisted) {
				for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
					BlockPos cell=block.relative(dir,2);
					if (!level.isLoaded(cell) || VsPhysics.shipId(VsPhysics.shipAt(level,cell))!=VsPhysics.shipId(other)
							|| level.getBlockState(cell).getCollisionShape(level,cell).isEmpty()) continue;
					Vec3 second=Vec3.atCenterOf(cell);
					Vec3 world=VsPhysics.pointToWorld(other,second,false);
					if (world==null || base.distanceTo(world)>arm.reach()) continue;
					arm.grabShip(other,second,true,p);
					arm.assist(main,second.subtract(local));
					assisted=true;
					break;
				}
				if (assisted) continue;
			}
			if (ratio < 0.75 || VsPhysics.linearVelocity(own).length()>0.4) continue;
			Vec3 outside=VsPhysics.directionToWorld(own,b.mountedFacing(),false);
			if (outside==null) continue;
			Vec3 sample=base.add(outside.scale(Math.min(4,arm.reach()*0.3)));
			var g=new LimbCoreGround(level,base.y);
			double top=g.top((int)Math.floor(sample.x),(int)Math.floor(sample.z));
			Vec3 foot=new Vec3(sample.x,top,sample.z);
			if (Double.isFinite(top) && top<base.y && base.distanceTo(foot)<arm.reach()*0.85) {
				arm.brace(foot,new Vec3(0,1,0),p);
				arm.support(main);
				break;
			}
		}
	}

	/** A grab: the nearest free tentacle that reaches the living thing. */
	private static void grab(ServerPlayer p, List<LimbBaseBlockEntity> ts, @Nullable LivingEntity mob, boolean breach) {
		if (mob == null) {
			return;
		}
		String why = cannotGrab(p, mob);
		if (why != null) {
			say(p, why);
			return;
		}
		Vec3 c = mob.getBoundingBox().getCenter();
		LimbTentacle best = null;
		double bestD = Double.POSITIVE_INFINITY;
		for (LimbBaseBlockEntity b : ts) {
			LimbTentacle t = b.tentacleControl();
			Vec3 base = t == null ? null : LimbTentacle.toWorld(VsPhysics.shipAt(p.serverLevel(), b.getBlockPos()), b.getBlockPos(), new double[] {0.5, 0.5, 0.5});
			if (t == null || base == null || t.busy() || t.holding() != LimbTentacleWheel.HOLD_NONE
					|| t.task()==LimbTentacle.TASK_GRAB || t.task()==LimbTentacle.TASK_STING) {
				continue;
			}
			double d = base.distanceTo(c);
			double score = cost(t, d, c);
			if (score < bestD && (!Double.isFinite(t.reach()) || d <= t.reach() + REACH_SLACK)) {
				best = t;
				bestD = score;
			}
		}
		if (best == null) {
			say(p, "out_of_reach");
			return;
		}
		best.grab(mob, p);
		if (breach) best.extract();
		say(p, "grab");
	}

	/** Why {@code p}'s tentacle may not grab {@code mob} (a lang key), or null: a boss, a player without PvP / in creative. */
	@Nullable
	static String cannotGrab(ServerPlayer p, LivingEntity mob) {
		ServerPlayer other = mob instanceof ServerPlayer o ? o : null;
		return LimbTentacleWheel.refusal(true, 0.0, true, mob.getType().is(Tags.EntityTypes.BOSSES), other != null,
				other != null && p.getServer().isPvpAllowed() && p.canHarmPlayer(other), other != null && (other.isCreative() || other.isSpectator()));
	}

	private static void eachHolding(List<LimbBaseBlockEntity> ts, java.util.function.Consumer<LimbTentacle> f) {
		for (LimbBaseBlockEntity b : ts) {
			LimbTentacle c = b.tentacleControl();
			if (c != null && c.holding() != LimbTentacleWheel.HOLD_NONE) {
				f.accept(c);
			}
		}
	}

	/** The middle of a block's top face (world). */
	static Vec3 top(BlockPos b) {
		return new Vec3(b.getX() + 0.5, b.getY() + 1.0, b.getZ() + 0.5);
	}

	/** The tentacles on the ship of {@code pos} (assembled, a claw on the tip), sorted by position. */
	public static List<LimbBaseBlockEntity> tentacles(ServerLevel level, BlockPos pos) {
        var arms=allTips(level,pos);
        arms.removeIf(LimbBaseBlockEntity::lance);
        return arms;
    }

    static List<LimbBaseBlockEntity> allTips(ServerLevel level,BlockPos pos) {
		List<LimbBaseBlockEntity> out = new ArrayList<>();
		Object ship = VsPhysics.shipAt(level, pos);
		AABB box = ship == null ? null : VsPhysics.localBounds(ship);
		if (box == null) {
			return out;
		}
		box = box.inflate(1.0);
		int x0 = (int) Math.floor(box.minX) >> 4, x1 = (int) Math.floor(box.maxX) >> 4;
		int z0 = (int) Math.floor(box.minZ) >> 4, z1 = (int) Math.floor(box.maxZ) >> 4;
		if (x1 - x0 >= 16 || z1 - z0 >= 16) {
			return out;
		}
		long id = VsPhysics.shipId(ship);
		for (int cx = x0; cx <= x1; cx++) {
			for (int cz = z0; cz <= z1; cz++) {
				LevelChunk chunk = LoadedBlocks.chunk(level, cx, cz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (be instanceof LimbBaseBlockEntity b && b.tentacle() && box.contains(b.getBlockPos().getCenter())
							&& VsPhysics.shipId(VsPhysics.shipAt(level, b.getBlockPos())) == id) {
						out.add(b);
					}
				}
			}
		}
		out.sort(Comparator.comparingLong(b -> b.getBlockPos().asLong()));
		return out;
	}

	static void say(ServerPlayer p, String key) {
		p.displayClientMessage(Component.translatable("message.radaraddon.limb_tentacle.say." + key), true);
	}
}
