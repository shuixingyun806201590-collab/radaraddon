package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.CraneCableMath;
import com.yourname.radaraddon.crane.CraneCableSheaveBlock;
import com.yourname.radaraddon.crane.CraneHoistMath;
import com.yourname.radaraddon.crane.CraneRopeLeg;
import com.yourname.radaraddon.crane.CraneRopeOps;
import com.yourname.radaraddon.crane.CraneRopeSim;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Crane steel cables (PL-011), drawn from the primary TEL's block entity renderer (never culled): every cable sheave on
 * a nested level is linked to the nearest sheave on a level above it (CraneCableMath) and a taut cable is drawn between
 * the two sheave centres, both through their own structure's toGlobalVector, so it follows luffing, slewing and
 * extension. Visual only. Top-level class.
 */
public final class CraneCableRenderer {

	static final ResourceLocation CABLE = new ResourceLocation("radaraddon", "textures/block/crane_cable.png");
	/** Package-visible for the flat crane's sheave cables (RIG-7, CraneRigRenderer). */
	static final ResourceLocation DRUM = new ResourceLocation("radaraddon", "textures/block/telescopic_boom_drum.png");
	/** Sheave positions per structure (local), found once: a structure's blocks do not change while it is assembled. */
	private static final Map<Contraption, List<BlockPos>> SHEAVES = Collections.synchronizedMap(new WeakHashMap<>());

	private CraneCableRenderer() {}

	public static void render(OrdinanceTelBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers) {
		AbstractContraptionEntity root = be.getMovedContraption();
		if (root == null || be.getLevel() == null) {
			return;
		}
		List<AbstractContraptionEntity> levels = new ArrayList<>();
		levels.add(root);
		levels.addAll(OrdinanceTelNestOps.tree(root));
		int[] parent = new int[levels.size()];
		for (int i = 0; i < levels.size(); i++) {
			parent[i] = i == 0 ? -1 : levels.indexOf(levels.get(i).getVehicle());
		}
		hoistRopes(be, levels, pt, ms, buffers);
		List<Integer> lv = new ArrayList<>();
		List<BlockPos> local = new ArrayList<>();
		List<int[]> addr = new ArrayList<>();
		for (int i = 0; i < levels.size(); i++) {
			AbstractContraptionEntity n = levels.get(i);
			for (BlockPos p : sheaves(n.getContraption())) {
				BlockPos a = OrdinanceTelNestOps.address(root, n, p);
				lv.add(i);
				local.add(p);
				addr.add(new int[] {a.getX(), a.getY(), a.getZ()});
			}
		}
		if (lv.size() < 2) {
			return;
		}
		int[] level = lv.stream().mapToInt(Integer::intValue).toArray();
		List<int[]> pairs = CraneCableMath.link(level, parent, addr.toArray(new int[0][]));
		if (pairs.isEmpty()) {
			return;
		}
		Vec3 origin = Vec3.atLowerCornerOf(be.getBlockPos());
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CABLE));
		Matrix4f m = ms.last().pose();
		double[] lengths = new double[pairs.size()];
		for (int i = 0; i < pairs.size(); i++) {
			int[] pr = pairs.get(i);
			Vec3 a = levels.get(level[pr[0]]).toGlobalVector(anchor(levels.get(level[pr[0]]), local.get(pr[0])), pt);
			Vec3 b = levels.get(level[pr[1]]).toGlobalVector(anchor(levels.get(level[pr[1]]), local.get(pr[1])), pt);
			lengths[i] = a.distanceTo(b);
			cable(vc, m, be, a, b, origin, SOCKET_A | SOCKET_B);
		}
		// the drums at both ends turn as the cable pays out / hauls in (luffing, slewing, extension)
		VertexConsumer dv = buffers.getBuffer(RenderType.entityCutoutNoCull(DRUM));
		for (int i = 0; i < pairs.size(); i++) {
			int[] pr = pairs.get(i);
			float turn = (float) CraneCableMath.drumTurns(lengths[i], DRUM_RADIUS);
			drum(dv, m, be, levels.get(level[pr[0]]), local.get(pr[0]), turn, pt, origin);
			drum(dv, m, be, levels.get(level[pr[1]]), local.get(pr[1]), -turn, pt, origin);
		}
	}

	/**
	 * Where the cable meets a sheave, structure-local: on the drum itself, never the block centre (which ran the cable
	 * through the boom head and the boom's top, user 11-03: "穿模了"). A sheave: the drum's top (5 px above the centre).
	 * A boom head: the drum's rear-top, where a cable coming in from behind and above touches it (drum axle 1 px up and
	 * 6 px forward of the centre, radius 5, at 45 deg up-back: 4.5 px up, 2.5 px forward) - the hood leaves that open.
	 */
	static Vec3 anchor(AbstractContraptionEntity n, BlockPos local) {
		Vec3 c = VecHelper.getCenterOf(local);
		StructureBlockInfo info = n.getContraption() == null ? null : n.getContraption().getBlocks().get(local);
		if (info == null || !CraneCableSheaveBlock.isSheave(info.state())) {
			return c;
		}
		if (info.state().getBlock() instanceof com.yourname.radaraddon.crane.CraneBoomHeadBlock) {
			Vec3 fwd = Vec3.atLowerCornerOf(info.state().getValue(CraneCableSheaveBlock.FACING).getNormal());
			return c.add(0.0, HEAD_UP, 0.0).add(fwd.scale(HEAD_FORWARD));
		}
		return c.add(0.0, DRUM_UP, 0.0);
	}

	/** Anchor offsets (blocks): sheave drum top; boom head hood top over its drum. */
	static final double DRUM_UP = 5.0 / 16.0, HEAD_UP = 4.5 / 16.0, HEAD_FORWARD = 2.5 / 16.0;
	/** Rope socket at each cable end: a short, thicker sleeve, so the rope ends in a fitting instead of a cut. */
	static final double SOCKET_HALF = 0.075, SOCKET_LENGTH = 0.22;

	/** Drum radius (blocks) of both block models, and the overlay's flat-to-centre distance (just outside the model). */
	static final double DRUM_RADIUS = 5.0 / 16.0, DRUM_SKIN = 5.75 / 16.0;

	/**
	 * The turning skin of a sheave's / boom head's drum: a regular octagonal prism just outside the model's drum, its
	 * rope-groove texture scrolled by {@code turns} (whole turns wrap), so the drum is seen to turn with the cable.
	 * Drum axle across the block's FACING; centre at the block centre (sheave) or 1 px up, 6 px forward (boom head).
	 */
	private static void drum(VertexConsumer vc, Matrix4f m, OrdinanceTelBlockEntity be, AbstractContraptionEntity n,
			BlockPos local, float turns, float pt, Vec3 origin) {
		StructureBlockInfo info = n.getContraption() == null ? null : n.getContraption().getBlocks().get(local);
		if (info == null || !CraneCableSheaveBlock.isSheave(info.state())) {
			return;
		}
		net.minecraft.core.Direction facing = info.state().getValue(CraneCableSheaveBlock.FACING);
		boolean head = info.state().getBlock() instanceof com.yourname.radaraddon.crane.CraneBoomHeadBlock;
		Vec3 fwd = Vec3.atLowerCornerOf(facing.getNormal());
		Vec3 axis = Vec3.atLowerCornerOf(facing.getClockWise().getNormal());
		Vec3 c = VecHelper.getCenterOf(local);
		if (head) {
			c = c.add(0.0, 1.0 / 16.0, 0.0).add(fwd.scale(6.0 / 16.0));
		}
		double half = (head ? 5.0 : 4.0) / 16.0;
		double r = DRUM_SKIN / Math.cos(Math.PI / 8);
		Vec3 world = n.toGlobalVector(c, pt);
		int light = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(world.x, world.y, world.z));
		float off = turns - (float) Math.floor(turns);
		for (int k = 0; k < 8; k++) {
			double a0 = Math.PI / 8 + k * Math.PI / 4, a1 = a0 + Math.PI / 4;
			Vec3 r0 = fwd.scale(Math.cos(a0) * r).add(0.0, Math.sin(a0) * r, 0.0);
			Vec3 r1 = fwd.scale(Math.cos(a1) * r).add(0.0, Math.sin(a1) * r, 0.0);
			Vec3 p00 = n.toGlobalVector(c.add(r0).add(axis.scale(-half)), pt).subtract(origin);
			Vec3 p01 = n.toGlobalVector(c.add(r0).add(axis.scale(half)), pt).subtract(origin);
			Vec3 p11 = n.toGlobalVector(c.add(r1).add(axis.scale(half)), pt).subtract(origin);
			Vec3 p10 = n.toGlobalVector(c.add(r1).add(axis.scale(-half)), pt).subtract(origin);
			Vec3 nrm = p01.subtract(p00).cross(p10.subtract(p00)).normalize();
			float v0 = off + k / 8.0F, v1 = off + (k + 1) / 8.0F;
			vertex(vc, m, p00, 0.0F, v0, light, nrm);
			vertex(vc, m, p01, 1.0F, v0, light, nrm);
			vertex(vc, m, p11, 1.0F, v1, light, nrm);
			vertex(vc, m, p10, 0.0F, v1, light, nrm);
		}
	}

	/**
	 * Hoist ropes (BOOM-3): every crane hook level hangs plumb under its boom head; the rope runs straight down from the
	 * bottom of the head's guide sheave (head frame: PIVOT_DOWN below the centre, then the sheave radius along the world's
	 * down) to the top of the hook block (hook frame: HOOK_TOP above its seat centre), each end through its own structure.
	 * Only the hook end gets a socket (the top end runs off the sheave).
	 */
	private static void hoistRopes(OrdinanceTelBlockEntity be, List<AbstractContraptionEntity> levels, float pt, PoseStack ms,
			MultiBufferSource buffers) {
		Vec3 origin = null;
		VertexConsumer vc = null;
		for (AbstractContraptionEntity n : levels) {
			if (!(n.getVehicle() instanceof AbstractContraptionEntity host)) {
				continue;
			}
			BlockPos head = OrdinanceTelNestOps.hoistHub(n);
			if (head == null) {
				continue;
			}
			Vec3 top = host.toGlobalVector(VecHelper.getCenterOf(head).add(0.0, -CraneHoistMath.PIVOT_DOWN, 0.0), pt)
					.add(0.0, -CraneHoistMath.SHEAVE_RADIUS, 0.0);
			// the hook level's frame is anchored at its seat: its local origin cell is the hook block
			Vec3 bottom = n.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, CraneHoistMath.HOOK_TOP, 0.0), pt);
			if (vc == null) {
				origin = Vec3.atLowerCornerOf(be.getBlockPos());
				vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CABLE));
			}
			if (top.y - bottom.y >= 0.02) {
				cable(vc, ms.last().pose(), be, top, bottom, origin, SOCKET_B);
			}
			// LIFT-1: the hook's slings, also with the hoist rope fully in
			slingRopes(be, n, pt, vc, ms.last().pose(), origin);
		}
	}

	/** Socket bits for {@link #cable}: a rope fitting at the a end / the b end. */
	static final int SOCKET_A = 1, SOCKET_B = 2;
	/** Rope nodes per sling and constraint passes per frame (LIFT-1 micro-physics). */
	private static final int SLING_NODES = 12, SLING_ITERATIONS = 8;
	/** Live sling simulations by hook + rope, with when they were last drawn (dropped after SIM_IDLE_NANOS). */
	private static final Map<String, CraneRopeSim> SIMS = new java.util.HashMap<>();
	private static final Map<String, long[]> SIM_SEEN = new java.util.HashMap<>();
	private static final long SIM_IDLE_NANOS = 5_000_000_000L;

	/**
	 * LIFT-1 sling ropes of one hook level: hooked ropes from the hook's bowl to their point on a VS craft, and ropes a
	 * player is holding, to that player's hand. Each is a small Verlet chain (CraneRopeSim): slack ropes sag and swing,
	 * taut ones pull straight. Frames (same as the arresting cable): the craft's shipyard point goes through that craft's
	 * render transform to the world, then - for a crane standing on a ship - into that ship's frame, which is the frame
	 * this renderer draws in.
	 */
	private static void slingRopes(OrdinanceTelBlockEntity be, AbstractContraptionEntity hook, float pt, VertexConsumer vc,
			Matrix4f m, Vec3 origin) {
		net.minecraft.nbt.ListTag sync = be.ropeSync();
		if (sync == null || sync.isEmpty() || be.getLevel() == null) {
			return;
		}
		net.minecraft.nbt.CompoundTag mine = null;
		for (int i = 0; i < sync.size(); i++) {
			net.minecraft.nbt.CompoundTag t = sync.getCompound(i);
			if (t.hasUUID("Hook") && t.getUUID("Hook").equals(hook.getUUID())) {
				mine = t;
				break;
			}
		}
		if (mine == null) {
			return;
		}
		Vec3 eye = hook.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, -CraneRopeOps.HOOK_EYE_DOWN, 0.0), pt);
		slingRopes(be.getLevel(), be.getBlockPos(), mine, eye, hook.getUUID().toString(), pt, vc, m, origin);
	}

	/**
	 * The slings of one hook from its sync entry {@code mine} ({Hook, Legs, Holders}, CraneRopeOps.writeSync), starting at
	 * {@code eye} in the crane's frame (world, or the shipyard of the crane's ship at {@code cranePos}). Shared by the
	 * turret hook levels and (RIG-5) the flat crane's hook parts (CraneRigRenderer).
	 */
	static void slingRopes(net.minecraft.world.level.Level level, BlockPos cranePos, net.minecraft.nbt.CompoundTag mine, Vec3 eye,
			String key, float pt, VertexConsumer vc, Matrix4f m, Vec3 origin, boolean collide,
			@org.jetbrains.annotations.Nullable org.joml.Matrix3f nm) {
		Object crane = com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, cranePos);
		Vec3 g = new Vec3(0, -1, 0);
		if (crane != null) {
			Vec3 gl = com.yourname.radaraddon.vs2.VsPhysics.directionToLocal(crane, g, true);
			g = gl == null || gl.lengthSqr() < 1.0E-6 ? g : gl.normalize();
		}
		java.util.List<CraneRopeLeg> legs = CraneRopeLeg.loadAll(mine.getList("Legs", net.minecraft.nbt.Tag.TAG_COMPOUND));
		for (int i = 0; i < legs.size(); i++) {
			CraneRopeLeg leg = legs.get(i);
			Object craft = com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, BlockPos.containing(leg.attach));
			Vec3 w = craft == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(craft, leg.attach, true);
			Vec3 end = toFrame(crane, w);
			if (end != null) {
				drawSling(key + "#" + i, eye, end, g, leg.length, true, level, vc, m, origin, collide ? crane : null,
						collide ? craft : null, nm);
			}
		}
		var slings = mine.getList("Slings", net.minecraft.nbt.Tag.TAG_COMPOUND);
		for (int i = 0; i < slings.size(); i++) {
			var link = slings.getCompound(i);
			var part = level.getEntity(link.getInt("Id"));
			if (part == null || !part.isAlive() || !part.getUUID().equals(link.getUUID("Part"))) continue;
			Vec3 attach = part instanceof com.yourname.radaraddon.crane.rig.CranePartEntity cp
					? com.yourname.radaraddon.turret.TurretSoftLift.slingWorld(cp, link, pt)
					: part.getPosition(pt).add(com.yourname.radaraddon.turret.TurretSoftLift.slingOffset(link));
			Vec3 end = toFrame(crane, attach);
			if (end != null) drawSling(key + "#t" + part.getUUID(), eye, end, g, link.getDouble("Length"), true,
					level, vc, m, origin, collide ? crane : null, null, nm);
		}
		net.minecraft.nbt.ListTag holders = mine.getList("Holders", net.minecraft.nbt.Tag.TAG_COMPOUND);
		for (int i = 0; i < holders.size(); i++) {
			net.minecraft.nbt.CompoundTag h = holders.getCompound(i);
			net.minecraft.world.entity.player.Player p = h.hasUUID("P") ? level.getPlayerByUUID(h.getUUID("P")) : null;
			if (p == null) {
				continue;
			}
			Vec3 hand = p.getPosition(pt).add(0.0, p.getEyeHeight() * 0.72, 0.0)
					.add(p.getViewVector(pt).scale(0.35));
			Vec3 end = toFrame(crane, hand);
			if (end != null) {
				// a held rope is paid out a little longer than the gap: it hangs between hook and hand
				drawSling(key + "#h" + h.getUUID("P"), eye, end, g, eye.distanceTo(end) * 1.08 + 0.4, false, level, vc, m, origin,
						null, null, nm);
			}
		}
		pruneSims();
	}

	/** The shared slings as before RIG-7 (the turret's hook levels): no collision with the craft, normals as they were. */
	static void slingRopes(net.minecraft.world.level.Level level, BlockPos cranePos, net.minecraft.nbt.CompoundTag mine, Vec3 eye,
			String key, float pt, VertexConsumer vc, Matrix4f m, Vec3 origin) {
		slingRopes(level, cranePos, mine, eye, key, pt, vc, m, origin, false, null);
	}

	@org.jetbrains.annotations.Nullable
	private static Vec3 toFrame(@org.jetbrains.annotations.Nullable Object crane, @org.jetbrains.annotations.Nullable Vec3 world) {
		if (world == null) {
			return null;
		}
		return crane == null ? world : com.yourname.radaraddon.vs2.VsPhysics.pointToLocal(crane, world, true);
	}

	/**
	 * {@code craft} (RIG-7, the flat crane only; null for the turret): the craft this sling holds - after the step, the
	 * rope's nodes in its blocks are pushed out along its up (visual only, the server's rope does not change); the
	 * nodes are in the crane's frame ({@code crane}: its ship, or null on the ground). {@code nm}: the pose's normal
	 * matrix (null: the old normals).
	 */
	private static void drawSling(String key, Vec3 a, Vec3 b, Vec3 g, double length, boolean hooked,
			net.minecraft.world.level.Level level, VertexConsumer vc, Matrix4f m, Vec3 origin,
			@org.jetbrains.annotations.Nullable Object crane, @org.jetbrains.annotations.Nullable Object craft,
			@org.jetbrains.annotations.Nullable org.joml.Matrix3f nm) {
		CraneRopeSim sim = SIMS.computeIfAbsent(key, k -> new CraneRopeSim(SLING_NODES));
		long now = System.nanoTime();
		long[] seen = SIM_SEEN.computeIfAbsent(key, k -> new long[] {now});
		double dt = (now - seen[0]) / 1.0e9;
		seen[0] = now;
		sim.step(a.x, a.y, a.z, b.x, b.y, b.z, g.x, g.y, g.z, length, dt, SLING_ITERATIONS);
		if (craft != null) {
			pushOut(sim, level, crane, craft);
		}
		for (int i = 0; i < sim.nodes() - 1; i++) {
			Vec3 p0 = new Vec3(sim.x(i), sim.y(i), sim.z(i));
			Vec3 p1 = new Vec3(sim.x(i + 1), sim.y(i + 1), sim.z(i + 1));
			int sock = hooked && i == sim.nodes() - 2 ? SOCKET_B : 0;
			if (nm != null) {
				CraneRigDraw.cable(vc, m, nm, level, p0, p1, origin, sock);
			} else {
				cable(vc, m, level, p0, p1, origin, sock);
			}
		}
	}

	/**
	 * RIG-7 (user 11-05: slings through the lifted craft): rope nodes in the craft's blocks go up out of them along the
	 * craft's own up, cell by cell (CraneRopeSim.raise in the craft's block grid), the same render transforms as the
	 * sling's ends (crane frame -> world -> craft).
	 */
	private static void pushOut(CraneRopeSim sim, net.minecraft.world.level.Level level, @org.jetbrains.annotations.Nullable Object crane,
			Object craft) {
		Vec3 up = com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(craft, new Vec3(0, 1, 0), true);
		if (up != null && crane != null) {
			up = com.yourname.radaraddon.vs2.VsPhysics.directionToLocal(crane, up, true);
		}
		if (up == null || up.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 u = up.normalize();
		com.yourname.radaraddon.crane.CraneCellTest solid = (x, y, z) -> {
			BlockPos p = new BlockPos(x, y, z);
			net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
			return !st.isAir() && !st.getCollisionShape(level, p).isEmpty();
		};
		sim.collide((x, y, z) -> {
			Vec3 w = crane == null ? new Vec3(x, y, z) : com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(crane, new Vec3(x, y, z), true);
			Vec3 l = w == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointToLocal(craft, w, true);
			return l == null ? 0.0 : CraneRopeSim.raise(l.x, l.y, l.z, solid);
		}, u.x, u.y, u.z);
	}

	private static void pruneSims() {
		long now = System.nanoTime();
		SIM_SEEN.entrySet().removeIf(e -> {
			boolean old = now - e.getValue()[0] > SIM_IDLE_NANOS;
			if (old) {
				SIMS.remove(e.getKey());
			}
			return old;
		});
	}

	private static List<BlockPos> sheaves(Contraption c) {
		if (c == null || c.getBlocks() == null) {
			return List.of();
		}
		return SHEAVES.computeIfAbsent(c, k -> {
			List<BlockPos> out = new ArrayList<>();
			for (Map.Entry<BlockPos, StructureBlockInfo> e : k.getBlocks().entrySet()) {
				if (e.getValue() != null && CraneCableSheaveBlock.isSheave(e.getValue().state())) {
					out.add(e.getKey());
				}
			}
			return out;
		});
	}

	/** A square rope from a to b (world), one-block pieces so the texture repeats, lit per piece. */
	private static void cable(VertexConsumer vc, Matrix4f m, OrdinanceTelBlockEntity be, Vec3 a, Vec3 b, Vec3 origin,
			int sockets) {
		cable(vc, m, be.getLevel(), a, b, origin, sockets);
	}

	/** The same rope, lit from {@code level} (RIG-2 crane rig hoist rope, CraneRigRenderer). */
	static void cable(VertexConsumer vc, Matrix4f m, net.minecraft.world.level.Level level, Vec3 a, Vec3 b, Vec3 origin,
			int sockets) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len < 0.05 || len > CraneCableMath.MAX_LENGTH + 2) {
			return;
		}
		Vec3 t = d.scale(1.0 / len);
		Vec3 s1 = t.cross(Math.abs(t.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(CraneCableMath.HALF_WIDTH);
		Vec3 s2 = t.cross(s1).normalize().scale(CraneCableMath.HALF_WIDTH);
		// rope sockets at both ends
		int endLight = LevelRenderer.getLightColor(level, BlockPos.containing(a.x, a.y, a.z));
		Vec3 q1 = s1.normalize().scale(SOCKET_HALF), q2 = s2.normalize().scale(SOCKET_HALF);
		Vec3[] sock = {q1.add(q2), q1.subtract(q2), q1.reverse().subtract(q2), q1.reverse().add(q2)};
		for (Vec3 end : new Vec3[] {a, b}) {
			if ((sockets & (end == a ? SOCKET_A : SOCKET_B)) == 0) {
				continue;
			}
			Vec3 dir = end == a ? t : t.reverse();
			Vec3 e0 = end.subtract(origin), e1 = end.add(dir.scale(Math.min(SOCKET_LENGTH, len / 3))).subtract(origin);
			for (int k = 0; k < 4; k++) {
				Vec3 c0 = sock[k], c1 = sock[(k + 1) % 4];
				quad(vc, m, e0.add(c0), e0.add(c1), e1.add(c1), e1.add(c0), 0.25F, endLight, c0.add(c1).normalize());
			}
		}
		int pieces = CraneCableMath.pieces(len);
		for (int i = 0; i < pieces; i++) {
			double u0 = len * i / pieces, u1 = len * (i + 1) / pieces;
			Vec3 p0 = a.add(t.scale(u0)).subtract(origin), p1 = a.add(t.scale(u1)).subtract(origin);
			Vec3 mid = a.add(t.scale((u0 + u1) / 2));
			int light = LevelRenderer.getLightColor(level, BlockPos.containing(mid.x, mid.y, mid.z));
			float v1 = (float) (u1 - u0);
			Vec3[] corners = {s1.add(s2), s1.subtract(s2), s1.reverse().subtract(s2), s1.reverse().add(s2)};
			for (int k = 0; k < 4; k++) {
				Vec3 c0 = corners[k], c1 = corners[(k + 1) % 4];
				Vec3 n = c0.add(c1).normalize();
				quad(vc, m, p0.add(c0), p0.add(c1), p1.add(c1), p1.add(c0), v1, light, n);
			}
		}
	}

	private static void quad(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float v1, int light, Vec3 n) {
		vertex(vc, m, a, 0.0F, 0.0F, light, n);
		vertex(vc, m, b, 1.0F, 0.0F, light, n);
		vertex(vc, m, c, 1.0F, v1, light, n);
		vertex(vc, m, d, 0.0F, v1, light, n);
	}

	private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float v, int light, Vec3 n) {
		vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(255, 255, 255, 255).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal((float) n.x, (float) n.y, (float) n.z)
				.endVertex();
	}
}
