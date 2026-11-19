package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/**
 * LIMB-13 (user 11-19 「gui还需要一点可视化 …… 反导系统站的gui …… 在此基础上需要创新」): the station screen's tactical page,
 * built on the server (the crawl's plan and the tentacles' tasks live there) and sent every {@link #SEND_TICKS} to each
 * player with a station's screen open (LimbStationViewPacket). Everything in the hull's own frame: forward is the way the
 * station faces, so the page draws the hull nose up, whatever its heading. Top-level class.
 */
public final class LimbStationView {
	/** Server ticks between views (5 a second). */
	public static final int SEND_TICKS = 4;
	/** Living things this far past the longest reach are shown too (blocks). */
	public static final double TARGET_MARGIN = 4.0;

	private LimbStationView() {}

	/** Every server tick (LimbStationEvents): a view to each player whose open screen is a station's. */
	static void tick(MinecraftServer server) {
		if (server.getTickCount() % SEND_TICKS != 0) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.containerMenu instanceof LimbStationMenu menu && p.level() instanceof ServerLevel level && level.isLoaded(menu.pos())
					&& level.getBlockEntity(menu.pos()) instanceof LimbStationBlockEntity be) {
				LimbDriveNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), build(level, be));
			}
		}
	}

	/** The view of station {@code be}'s ship (off a ship: an empty one, onShip false). */
	static LimbStationViewPacket build(ServerLevel level, LimbStationBlockEntity be) {
		BlockPos at = be.getBlockPos();
		Object ship = VsPhysics.shipAt(level, at);
		Vec3 comShip = ship == null ? null : VsPhysics.centerOfMassInShip(ship);
		Vec3 com = comShip == null ? null : VsPhysics.pointToWorld(ship, comShip, false);
		Direction facing = be.getBlockState().getValue(LimbStationBlock.FACING);
		Vec3 fw = com == null ? null : VsPhysics.directionToWorld(ship, new Vec3(facing.getStepX(), 0, facing.getStepZ()), false);
		double fl = fw == null ? 0.0 : Math.hypot(fw.x, fw.z);
		if (com == null || fl < 1.0e-6) {
			return new LimbStationViewPacket(at.asLong(), false, 0F, 0F, 0F, 0F, 0F, Float.NaN, new float[0], new float[0], new byte[0], new byte[0],
					new byte[0], (byte) -1, (byte) 0, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, new float[0], new byte[0], 0F, (byte) be.auto());
		}
		double fx = fw.x / fl, fz = fw.z / fl;
		float heading = (float) Math.toDegrees(Math.atan2(-fx, fz));
		org.joml.Vector3d up = VsPhysics.rotation(ship).transform(new org.joml.Vector3d(0, 1, 0));
		float tilt = (float) Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up.y))));
		// the hull's half size along its own forward, right, up (the ship's blocks' box round the centre of mass)
		AABB box = VsPhysics.localBounds(ship);
		double hx = box == null ? 1.0 : Math.max(box.maxX - comShip.x, comShip.x - box.minX);
		double hz = box == null ? 1.0 : Math.max(box.maxZ - comShip.z, comShip.z - box.minZ);
		double hy = box == null ? 1.0 : Math.max(box.maxY - comShip.y, comShip.y - box.minY);
		boolean alongX = facing.getAxis() == Direction.Axis.X;
		float halfF = (float) (alongX ? hx : hz), halfR = (float) (alongX ? hz : hx), halfU = (float) hy;
		// the tentacles
		List<LimbBaseBlockEntity> ts = LimbTentacleOps.tentacles(level, at);
		int n = Math.min(ts.size(), LimbStationViewPacket.MAX_ARMS);
		float[] arms = new float[9 * n], reach = new float[n];
		byte[] task = new byte[n], crawl = new byte[n], holding = new byte[n];
		LimbCrawl lc = LimbCrawl.of(level, at);
		Set<UUID> held = new HashSet<>();
		double longest = 0.0;
		for (int i = 0; i < n; i++) {
			LimbBaseBlockEntity b = ts.get(i);
			LimbTentacle c = b.tentacleControl();
			put(arms, 9 * i, VsPhysics.pointToWorld(ship, Vec3.atCenterOf(b.getBlockPos()), false), com, fx, fz);
			put(arms, 9 * i + 3, c == null ? null : c.grip(), com, fx, fz);
			LimbCrawlArm a = lc == null ? null : lc.armAt(b.getBlockPos());
			put(arms, 9 * i + 6, a == null || a.hold == null ? null : new Vec3(a.hold[0], a.hold[1], a.hold[2]), com, fx, fz);
			reach[i] = c == null || !Double.isFinite(c.reach()) ? Float.NaN : (float) c.reach();
			longest = Math.max(longest, Float.isFinite(reach[i]) ? reach[i] : 0.0);
			task[i] = (byte) (c == null ? LimbTentacle.TASK_NONE : c.task());
			crawl[i] = (byte) (a == null ? -1 : a.state);
			holding[i] = (byte) (c == null ? LimbTentacleWheel.HOLD_NONE : c.holding());
			if (c != null && c.heldId() != null) {
				held.add(c.heldId());
			}
		}
		// the crawl
		float gF = Float.NaN, gR = Float.NaN, gU = Float.NaN, margin = Float.NaN, left = Float.NaN;
		byte grips = -1, why = 0;
		if (lc != null) {
			grips = (byte) Math.min(127, lc.grips());
			why = LimbStationStatePacket.why(lc.why());
			left = (float) lc.left();
			double m = lc.supportMargin(com);
			margin = Double.isNaN(m) ? Float.NaN : (float) Math.max(-99.0, Math.min(99.0, m));
			double[] g = lc.goal();
			if (g != null) {
				float[] t = new float[3];
				put(t, 0, new Vec3(g[0], g[1], g[2]), com, fx, fz);
				gF = t[0];
				gR = t[1];
				gU = t[2];
			}
		}
		// living things the automatic grab could take (and those held), the nearest first
		double range = longest + TARGET_MARGIN;
		List<LivingEntity> near = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(com, com).inflate(range),
				e -> e.isAlive() && !e.isSpectator() && e.distanceToSqr(com) <= range * range));
		near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(com)));
		int k = Math.min(near.size(), LimbStationViewPacket.MAX_TARGETS);
		float[] targets = new float[3 * k];
		byte[] kinds = new byte[k];
		for (int i = 0; i < k; i++) {
			LivingEntity e = near.get(i);
			put(targets, 3 * i, e.getBoundingBox().getCenter(), com, fx, fz);
			kinds[i] = (byte) (held.contains(e.getUUID()) ? LimbStationViewPacket.HELD : e instanceof Enemy ? LimbStationViewPacket.HOSTILE
					: e instanceof Player ? LimbStationViewPacket.PLAYER : LimbStationViewPacket.OTHER);
		}
		float ground = (float) groundBelow(level, com, VsPhysics.shipId(ship));
		return new LimbStationViewPacket(at.asLong(), true, heading, tilt, halfF, halfR, halfU, ground, arms, reach, task, crawl, holding, grips, why,
				gF, gR, gU, margin, left, targets, kinds, (float) longest, (byte) be.auto());
	}

	/** How far the ground is under {@code com} (blocks, past the hull's own ship; NaN: none within 64). */
	private static double groundBelow(ServerLevel level, Vec3 com, long skip) {
		ClipContext ctx = new ClipContext(com, com.add(0, -64, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null);
		BlockHitResult hit = RaycastUtilsKt.clipIncludeShips(level, ctx, true, skip);
		return hit == null || hit.getType() == HitResult.Type.MISS ? Double.NaN : com.y - hit.getLocation().y;
	}

	/** World point {@code w} into the hull's frame at {@code out[i..i+2]}: forward, right, up from {@code com} (NaN: none). */
	private static void put(float[] out, int i, @Nullable Vec3 w, Vec3 com, double fx, double fz) {
		if (w == null) {
			out[i] = out[i + 1] = out[i + 2] = Float.NaN;
			return;
		}
		double dx = w.x - com.x, dy = w.y - com.y, dz = w.z - com.z;
		out[i] = (float) (dx * fx + dz * fz);          // forward
		out[i + 1] = (float) (dx * -fz + dz * fx);     // right: forward turned a quarter clockwise seen from above
		out[i + 2] = (float) dy;
	}
}
