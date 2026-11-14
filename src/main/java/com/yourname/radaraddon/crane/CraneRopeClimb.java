package com.yourname.radaraddon.crane;

import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigLayout;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.crane.rig.CraneRigPart;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * RIG-9 (user 11-05: "吊机的吊绳可以让玩家攀爬 同时当吊臂移动时在绳子上的玩家也能跟着一起动和旋转"): the flat crane's hoist
 * ropes and taut slings climb like ladders. Common side: the cranes each side has seen (weak, from the base's tick), their
 * ropes as world segments, the answer ContraptionClimb folds into onClimbable, and the server's share - a player near a
 * rope (and not falling fast) takes no fall damage and is not kicked for flying. The client side (grab, hold on, follow
 * the rope right after the base posed its parts) is client.CraneRopeClimbClient. Movement is client-authoritative; no
 * packets, no saved keys. Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CraneRopeClimb {
	private CraneRopeClimb() {}

	private static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

	/** Assembled crane bases per side (0 server, 1 client), weak: a base gone is dropped by the GC; filtered on use. */
	@SuppressWarnings("unchecked")
	private static final Set<CraneBaseBlockEntity>[] TRACKED = new Set[] {
			Collections.newSetFromMap(new WeakHashMap<>()), Collections.newSetFromMap(new WeakHashMap<>())};
	/** RP-1: rappel anchors with a rope hung, per side as TRACKED (weak; from the anchor's tick). */
	@SuppressWarnings("unchecked")
	private static final Set<com.yourname.radaraddon.rappel.RappelAnchorBlockEntity>[] RAPPEL = new Set[] {
			Collections.newSetFromMap(new WeakHashMap<>()), Collections.newSetFromMap(new WeakHashMap<>())};

	/** Server "near a rope" answer, one per tick (onClimbable is asked several times a tick), as ContraptionClimb. */
	private static int lastId = -1;
	private static long lastTick = Long.MIN_VALUE;
	private static boolean last;
	/** Server: this tick's segments per level (review 5: every player and every onClimbable would redo the VS maths). */
	private static final Map<Level, List<CraneRopeSeg>> SERVER_SEGS = new WeakHashMap<>();
	private static final Map<Level, Long> SERVER_SEGS_TICK = new WeakHashMap<>();
	/** Server: each player's y at the end of the last tick (review 6: falling fast past a rope still counts). */
	private static final Map<Player, Double> LAST_Y = new WeakHashMap<>();
	/** RP-1 r2, server: the game time each player was last counted on a rope (fall damage forgiven shortly after). */
	private static final Map<Player, Long> ON_ROPE = new WeakHashMap<>();

	/** Both sides, from the base's tick once it is assembled and live. */
	public static void track(CraneBaseBlockEntity base) {
		Level level = base.getLevel();
		if (level != null) {
			TRACKED[level.isClientSide() ? 1 : 0].add(base);
		}
	}

	/** RP-1, both sides: a rappel anchor with a rope hung this tick (from its tick). */
	public static void trackRappel(com.yourname.radaraddon.rappel.RappelAnchorBlockEntity anchor) {
		Level level = anchor.getLevel();
		if (level != null) {
			RAPPEL[level.isClientSide() ? 1 : 0].add(anchor);
		}
	}

	/** No crane and no rappel rope tracked on this side. */
	private static boolean none(int side) {
		return TRACKED[side].isEmpty() && RAPPEL[side].isEmpty();
	}

	/** Both sides, from the base's tick right after it posed its parts: the client follows a rope of this crane held. */
	public static void posed(CraneBaseBlockEntity base) {
		Level level = base.getLevel();
		if (level != null && level.isClientSide() && CraneRopeGrip.holdingAny()) {
			DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.CraneRopeClimbClient.posed(base));
		}
	}

	/**
	 * ContraptionClimb: the client holds a rope (CraneRopeGrip); the server: the player is near one and not falling
	 * faster than SERVER_DROP since the last tick.
	 */
	public static boolean climbing(Player p) {
		Level level = p.level();
		if (level.isClientSide()) {
			return CraneRopeGrip.holding(p.getId(), level);
		}
		if (!eligible(p) || none(0)) {
			return false;
		}
		long now = level.getGameTime();
		if (lastId == p.getId() && lastTick == now) {
			return last;
		}
		lastId = p.getId();
		lastTick = now;
		Double y0 = LAST_Y.get(p);
		CraneRopeSeg s = near(p);
		last = s != null && (y0 == null || p.getY() - y0 >= -CraneRopeClimbMath.SERVER_DROP) || rappelNear(p, y0);
		return last;
	}

	/** The nearest rope within SERVER_NEAR of the player's body axis, or null. */
	@Nullable
	public static CraneRopeSeg near(Player p) {
		List<CraneRopeSeg> segs = serverSegments(p.level());
		CraneRopeSeg best = null;
		double bestD = CraneRopeClimbMath.SERVER_NEAR;
		double[] feet = {p.getX(), p.getY(), p.getZ()};
		for (CraneRopeSeg s : segs) {
			if (s.rappel()) {
				continue; // RP-1 r2: rappelNear, against where the rope hung
			}
			double d = CraneRopeClimbMath.toPlayer(arr(s.top), arr(s.bottom), feet)[2];
			if (d <= bestD) {
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	/**
	 * RP-1 r2, server: the player is on a rappel rope - within SERVER_NEAR of the rope as it hung over the player's round
	 * trip (RappelTrail: on a moving helicopter the client placed the player on the rope it saw a round trip ago; single
	 * player has none, so the plain check failed on servers only), and not falling faster than the rappel slide plus the
	 * rope's own drop over that time (a helicopter coming down).
	 */
	private static boolean rappelNear(Player p, @Nullable Double y0) {
		Set<com.yourname.radaraddon.rappel.RappelAnchorBlockEntity> set = RAPPEL[0];
		if (set.isEmpty()) {
			return false;
		}
		int ticks = com.yourname.radaraddon.rappel.RappelMath.trailTicks(p instanceof ServerPlayer sp ? sp.latency : 0);
		double[] feet = {p.getX(), p.getY(), p.getZ()};
		for (com.yourname.radaraddon.rappel.RappelAnchorBlockEntity a : List.copyOf(set)) {
			if (a.isRemoved() || a.getLevel() != p.level()
					|| a.trailDistance(feet, ticks) > CraneRopeClimbMath.SERVER_NEAR && !a.trailTop(feet, p.getBbHeight(), ticks)) {   // RP-1 r3
				continue;
			}
			double drop = com.yourname.radaraddon.rappel.RappelMath.DROP + a.trailDescent(ticks);
			if (y0 == null || p.getY() - y0 >= -drop) {
				return true;
			}
		}
		return false;
	}

	/** Server: {@link #segments} once per level and tick. */
	private static List<CraneRopeSeg> serverSegments(Level level) {
		long now = level.getGameTime();
		Long at = SERVER_SEGS_TICK.get(level);
		List<CraneRopeSeg> segs = SERVER_SEGS.get(level);
		if (at == null || at != now || segs == null) {
			segs = new ArrayList<>();
			segments(level, segs);
			SERVER_SEGS.put(level, segs);
			SERVER_SEGS_TICK.put(level, now);
		}
		return segs;
	}

	/** Every climbable rope of this side's assembled cranes in {@code level}, in world coordinates. */
	public static void segments(Level level, List<CraneRopeSeg> out) {
		rappels(level, out);
		Set<CraneBaseBlockEntity> set = TRACKED[level.isClientSide() ? 1 : 0];
		if (set.isEmpty()) {
			return;
		}
		for (CraneBaseBlockEntity base : List.copyOf(set)) {
			if (base.isRemoved() || base.getLevel() != level || !base.assembled()) {
				if (base.isRemoved() || !base.assembled()) {
					set.remove(base);
				}
				continue;
			}
			ropes(level, base, out);
		}
	}

	/** RP-1: this side's hung rappel ropes in {@code level} (an anchor stowed or gone drops out). */
	private static void rappels(Level level, List<CraneRopeSeg> out) {
		Set<com.yourname.radaraddon.rappel.RappelAnchorBlockEntity> set = RAPPEL[level.isClientSide() ? 1 : 0];
		if (set.isEmpty()) {
			return;
		}
		for (com.yourname.radaraddon.rappel.RappelAnchorBlockEntity a : List.copyOf(set)) {
			CraneRopeSeg s = a.getLevel() == level ? a.seg() : null;
			if (s != null) {
				out.add(s);
			} else if (a.isRemoved() || a.length() <= 0.0) {
				set.remove(a);
			}
		}
	}

	/** The climbable ropes of one crane, in world coordinates. */
	public static void ropes(Level level, CraneBaseBlockEntity base, List<CraneRopeSeg> out) {
		List<CraneRigPart> parts = base.parts();
		Object crane = VsPhysics.shipAt(level, base.getBlockPos());
		long key = base.getBlockPos().asLong();
		for (int i = 0; i < parts.size(); i++) {
			CraneRigPart row = parts.get(i);
			if (row.kind != CraneRigLayout.HOIST || row.parent < 0 || row.parent >= parts.size()) {
				continue;
			}
			CranePartEntity hook = base.boundPart(i), parent = base.boundPart(row.parent);
			if (hook == null || parent == null) {
				continue;
			}
			double heading = heading(hook, crane);
			// the hoist rope, as CraneRigRenderer.rope draws it
			Vec3 head = VecHelper.getCenterOf(row.jointRel.subtract(parts.get(row.parent).pivotRel));
			Vec3 top = parent.renderPoint(head.add(0.0, -CraneHoistMath.PIVOT_DOWN, 0.0), 1.0F)
					.add(0.0, -CraneHoistMath.SHEAVE_RADIUS, 0.0);
			Vec3 bottom = hook.renderPoint(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, CraneHoistMath.HOOK_TOP, 0.0), 1.0F);
			if (top.y - bottom.y >= 0.02) {
				Vec3 tw = world(crane, top), bw = world(crane, bottom);
				if (tw != null && bw != null) {
					out.add(new CraneRopeSeg(key, i, -1, tw, bw, heading));
				}
			}
			// the slings, from the hook's eye (CraneRigLift.publishHook's point) to their attach points, while taut
			List<CraneRopeLeg> legs = level.isClientSide() ? syncedLegs(base, hook) : base.ropes(i);
			if (legs.isEmpty()) {
				continue;
			}
			Vec3 eye = world(crane, hook.renderPoint(VecHelper.getCenterOf(BlockPos.ZERO)
					.add(0.0, -CraneRopeOps.HOOK_EYE_DOWN, 0.0), 1.0F));
			if (eye == null) {
				continue;
			}
			for (int k = 0; k < legs.size(); k++) {
				CraneRopeLeg leg = legs.get(k);
				Object craft = VsPhysics.shipAt(level, BlockPos.containing(leg.attach));
				Vec3 a = craft == null ? null : VsPhysics.pointToWorld(craft, leg.attach, false);
				if (a != null && CraneRopeClimbMath.taut(a.distanceTo(eye), leg.length)) {
					out.add(new CraneRopeSeg(key, i, k, eye, a, heading));
				}
			}
		}
	}

	/** MC yaw of the hook's local +X in the world (the hook turns with the slew only: CraneRigKinematics HOIST). */
	private static double heading(CranePartEntity hook, @Nullable Object crane) {
		double[] x = CraneRigMath.rotate(hook.rotation(1.0F), 1.0, 0.0, 0.0);
		Vec3 h = new Vec3(x[0], x[1], x[2]);
		if (crane != null) {
			Vec3 w = VsPhysics.directionToWorld(crane, h, false);
			h = w == null ? h : w;
		}
		return CraneRopeClimbMath.yawOf(h.x, h.z);
	}

	@Nullable
	private static Vec3 world(@Nullable Object crane, Vec3 p) {
		return crane == null ? p : VsPhysics.pointToWorld(crane, p, false);
	}

	/** Client: this hook's legs from the base's rope packet ({Hook, Legs, Holders}; holders are not slings). */
	private static List<CraneRopeLeg> syncedLegs(CraneBaseBlockEntity base, CranePartEntity hook) {
		ListTag sync = base.ropeSync();
		if (sync == null) {
			return List.of();
		}
		for (int i = 0; i < sync.size(); i++) {
			CompoundTag t = sync.getCompound(i);
			if (t.hasUUID("Hook") && t.getUUID("Hook").equals(hook.getUUID())) {
				return CraneRopeLeg.loadAll(t.getList("Legs", Tag.TAG_COMPOUND));
			}
		}
		return List.of();
	}

	static double[] arr(Vec3 v) {
		return new double[] {v.x, v.y, v.z};
	}

	/** Players who may climb at all (ContraptionClimb's rule, plus sleeping / gliding / dead / in water - review 9). */
	public static boolean eligible(Player p) {
		return p.isAlive() && !p.isSpectator() && !p.getAbilities().flying && !p.isPassenger() && !p.isSleeping()
				&& !p.isFallFlying() && !p.isInWater() && !p.isSwimming();
	}

	// ---- server: fall damage and the fly kick --------------------------------------------------------------------------

	@SubscribeEvent
	public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer sp)) {
			return;
		}
		if (none(0)) {
			LAST_Y.remove(sp);
			return;
		}
		if (climbing(sp)) {
			sp.resetFallDistance();
			ground(sp);
			// RP-1 r2: the rope carries the player; VS must not drag the server's copy with the ship as well
			VsPhysics.clearShipDrag(sp);
			ON_ROPE.put(sp, sp.level().getGameTime());
		}
		LAST_Y.put(sp, sp.getY());
	}

	/**
	 * RP-1 r2: a lag spike hands the server many client ticks of movement at once, all applied before the player's tick
	 * above resets the fall - landing in that batch hurt on servers only. A player counted on a rope within
	 * RappelMath.GRACE_TICKS server ticks takes no fall damage.
	 */
	@SubscribeEvent
	public static void onFall(net.minecraftforge.event.entity.living.LivingFallEvent event) {
		if (event.getEntity() instanceof ServerPlayer sp) {
			Long t = ON_ROPE.get(sp);
			if (com.yourname.radaraddon.rappel.RappelMath.forgiveFall(sp.level().getGameTime(), t == null ? Long.MIN_VALUE : t)) {
				event.setCanceled(true);
			}
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		TRACKED[0].clear();
		RAPPEL[0].clear();
		ON_ROPE.clear();
		SERVER_SEGS.clear();
		SERVER_SEGS_TICK.clear();
		LAST_Y.clear();
		lastId = -1;
		lastTick = Long.MIN_VALUE;
	}

	/** A client level unloads (leaving the world, changing dimension): its cranes go (review 11). */
	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			clearClient();
		}
	}

	/** Client: forget the cranes seen and any hold (logout, level unload). */
	public static void clearClient() {
		TRACKED[1].clear();
		RAPPEL[1].clear();
		CraneRopeGrip.clear();
	}

	/** ServerGamePacketListenerImpl.aboveGroundTickCount (SRG f_9737_), as BoardingLadderEntity.ground. */
	private static Field aboveGround;
	private static boolean aboveGroundMissing;

	private static void ground(ServerPlayer p) {
		if (p.connection == null || aboveGroundMissing) {
			return;
		}
		try {
			if (aboveGround == null) {
				aboveGround = ObfuscationReflectionHelper.findField(ServerGamePacketListenerImpl.class, "f_9737_");
			}
			aboveGround.setInt(p.connection, 0);
		} catch (RuntimeException | IllegalAccessException ex) {
			aboveGroundMissing = true;
			LOGGER.warn("[CraneRope] cannot reset the fly-kick counter; players on a crane rope need allow-flight on dedicated servers", ex);
		}
	}
}
