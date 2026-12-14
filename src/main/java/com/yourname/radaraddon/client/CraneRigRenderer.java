package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.CraneHoistMath;
import com.yourname.radaraddon.crane.TelescopicBoomMath;
import com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigLayout;
import com.yourname.radaraddon.crane.rig.CraneRigPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * RIG-2 (PL-013 flat crane), client: what moves with the joints but is no block of a part, drawn after Create drew the
 * part (CranePartRenderer), in the part's own frame through {@link CranePartEntity#renderPoint} (the same interpolated
 * pose as the structure): the boom foot in a luff hinge (TelescopicBoomRenderer's cell, turning with the boom), the
 * telescopic inner sections of every slide child (TelescopicBoomMath.sleeves at the interpolated extension) and the
 * hoist rope from the guide sheave under the boom head (parent part) to the hook (CraneCableRenderer's rope). RIG-7: the
 * sheave cables (a cable sheave to the nearest sheave / boom head on an ancestor part, as the turret crane drew them),
 * normals through the pose's normal matrix (CraneRigDraw), slings kept out of the craft they hold. Reads the owner
 * base's part table and joint values only; draws nothing when they are not there. Top-level class.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID,
		value = net.minecraftforge.api.distmarker.Dist.CLIENT, bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE)
public final class CraneRigRenderer {

	private CraneRigRenderer() {}

	/** The owner base of a part on this client, if it is loaded and lists the part. */
	@Nullable
	static CraneBaseBlockEntity base(CranePartEntity part) {
		Level level = part.level();
		BlockPos owner = part.owner();
		if (level == null || owner == null || !level.isLoaded(owner)
				|| !(level.getBlockEntity(owner) instanceof CraneBaseBlockEntity base) || !base.assembled()) {
			return null;
		}
		return base.rowOf(part.getUUID()) >= 0 ? base : null;
	}

	/** RIG-P: parts whose missing base / table was logged once (client; cleared on logout and level unload). */
	private static final java.util.Set<Integer> LOGGED = new java.util.HashSet<>();

	@net.minecraftforge.eventbus.api.SubscribeEvent
	public static void onLoggingOut(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
		LOGGED.clear();
	}

	@net.minecraftforge.eventbus.api.SubscribeEvent
	public static void onLevelUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			LOGGED.clear();
		}
	}

	public static void render(CranePartEntity part, float pt, PoseStack ms, MultiBufferSource buffers) {
		CraneBaseBlockEntity base = base(part);
		if (base == null) {
			if (part.owner() != null && com.yourname.radaraddon.crane.rig.CraneRigProbeLog.on() && LOGGED.add(part.getId())) {
				com.yourname.radaraddon.crane.rig.CraneRigProbeLog.line("render", part.owner(),
						"part entity " + part.getId() + ": no assembled crane base listing it here, joint extras not drawn");
			}
			return;
		}
		// RIG-S1 (user 11-06, crane on a VS ship: "钢索不见了" once the boom ran out past the hull): vanilla calls an entity's
		// renderer only when the render section at its position is built, and a client never builds a ship chunk with no
		// blocks - Create still draws the structures (instanced), but the hoist rope, inner sections and sheave cables a
		// part past the hull drew from its own renderer vanished. The root part, standing on the base, draws them for
		// every part instead (its cull box holds the whole crane: cullBox); the others draw nothing here.
		if (base.rowOf(part.getUUID()) != 0) {
			return;
		}
		Vec3 origin = new Vec3(Mth.lerp(pt, part.xo, part.getX()), Mth.lerp(pt, part.yo, part.getY()),
				Mth.lerp(pt, part.zo, part.getZ()));
		// RIG-S1 (black patches past the hull): where this client has no chunk, ropes and inner sections take the base's light
		Level lv = part.level();
		BlockPos above = base.getBlockPos().above();
		CraneRigDraw.fallbackLight = lv.hasChunkAt(above) ? CraneRigDraw.light(lv, Vec3.atCenterOf(above)) : CraneRigDraw.OPEN_SKY;
		try {
			for (int r = 0; r < base.parts().size(); r++) {
				CranePartEntity p = base.boundPart(r);
				if (p != null) {
					extras(base, p, origin, pt, ms, buffers);
				}
			}
		} finally {
			CraneRigDraw.fallbackLight = CraneRigDraw.OPEN_SKY;
		}
	}

	/** RIG-S1: what part {@code part} draws besides its blocks, relative to {@code origin} (the drawing entity's). */
	private static void extras(CraneBaseBlockEntity base, CranePartEntity part, Vec3 origin, float pt, PoseStack ms,
			MultiBufferSource buffers) {
		Level level = part.level();
		List<CraneRigPart> parts = base.parts();
		int i = base.rowOf(part.getUUID());
		if (i < 0) {
			return;
		}
		CraneRigPart row = parts.get(i);
		UnaryOperator<Vec3> map = l -> part.renderPoint(l, pt).subtract(origin);
		Matrix4f m = ms.last().pose();
		Matrix3f nm = ms.last().normal();
		if (row.kind == CraneRigLayout.LUFF) {
			foot(part, row, level, pt, m, nm, map, buffers);
		}
		for (int c = 0; c < parts.size(); c++) {
			CraneRigPart child = parts.get(c);
			if (child.parent == i && child.kind == CraneRigLayout.SLIDE) {
				sleeves(part, row, child, (float) base.jointValue(c, pt), level, pt, m, nm, map, buffers);
			}
		}
		if (row.kind == CraneRigLayout.HOIST && row.parent >= 0 && row.parent < parts.size()) {
			rope(part, row, parts.get(row.parent), base.boundPart(row.parent), level, pt, m, nm, origin, buffers);
		}
		sheaveCables(base, part, i, level, pt, m, nm, origin, buffers);
		if (row.kind == CraneRigLayout.HOIST) {
			net.minecraft.nbt.CompoundTag mine = slingEntry(base, part);
			if (mine != null) {
				// RIG-5: the hook's slings, drawn as the turret's (CraneCableRenderer micro-physics), from the hook's bowl
				Vec3 eye = part.renderPoint(VecHelper.getCenterOf(BlockPos.ZERO)
						.add(0.0, -com.yourname.radaraddon.crane.CraneRopeOps.HOOK_EYE_DOWN, 0.0), pt);
				CraneCableRenderer.slingRopes(level, base.getBlockPos(), mine, eye, part.getUUID().toString(), pt,
						buffers.getBuffer(RenderType.entityCutoutNoCull(CraneCableRenderer.CABLE)), m, origin, true, nm);
			}
		}
	}

	/** RIG-5: this hook's entry {Hook, Legs, Holders} in the base's rope packet, or null. */
	@Nullable
	static net.minecraft.nbt.CompoundTag slingEntry(CraneBaseBlockEntity base, CranePartEntity hook) {
		net.minecraft.nbt.ListTag sync = base.ropeSync();
		if (sync == null) {
			return null;
		}
		for (int i = 0; i < sync.size(); i++) {
			net.minecraft.nbt.CompoundTag t = sync.getCompound(i);
			if (t.hasUUID("Hook") && t.getUUID("Hook").equals(hook.getUUID())) {
				return t;
			}
		}
		return null;
	}

	/** The boom foot: one full lattice cell in the hinge block (this part's local origin), in this part's frame. */
	private static void foot(CranePartEntity part, CraneRigPart row, Level level, float pt, Matrix4f m, Matrix3f nm,
			UnaryOperator<Vec3> map, MultiBufferSource buffers) {
		Direction face = Direction.from3DDataValue(row.cut);
		// the cell spans the hinge block: its front face is the hinge's face toward the boom
		Vec3 front = VecHelper.getCenterOf(BlockPos.ZERO).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5));
		int light = light(level, part.renderPoint(VecHelper.getCenterOf(BlockPos.ZERO), pt));
		// RIG-8 (user 11-05: "材质一直在闪烁"): half a pixel inside the hinge cell - at 8 px the foot's chords lay in the
		// hinge model's upright faces (z-fighting); the luff part holds the hinge, so they coincide at every angle
		float[] cell = TelescopicBoomRenderer.FOOT_CELL.clone();
		cell[2] -= INSET;
		CraneRigDraw.panels(buffers.getBuffer(RenderType.entityCutoutNoCull(TelescopicBoomRenderer.LATTICE)), m, nm, map,
				front, face, cell, light);
		CraneRigDraw.chords(buffers.getBuffer(RenderType.entityCutoutNoCull(TelescopicBoomRenderer.CHORD)), m, nm, map,
				front, face, cell, light);
	}

	/** The inner sections of a slide child, from its tip's front face, in this (the boom's) part's frame. */
	private static void sleeves(CranePartEntity part, CraneRigPart row, CraneRigPart child, float extension, Level level,
			float pt, Matrix4f m, Matrix3f nm, UnaryOperator<Vec3> map, MultiBufferSource buffers) {
		Direction travel = Direction.from3DDataValue(child.cut);
		Vec3 t = Vec3.atLowerCornerOf(travel.getNormal());
		Vec3 face = VecHelper.getCenterOf(child.jointRel.subtract(row.pivotRel)).add(t.scale(0.5));
		drawSlide(part,child.maxSlide,extension,level,pt,m,nm,map,buffers,travel,t,face);
	}

	public static void limbSleeve(CranePartEntity part, Vec3 origin,float pt,PoseStack stack,MultiBufferSource buffers,
			Direction travel,BlockPos tip,int sections,float extension) {
		Vec3 t=Vec3.atLowerCornerOf(travel.getNormal());
		drawSlide(part,sections,extension,part.level(),pt,stack.last().pose(),stack.last().normal(),
				l->part.renderPoint(l,pt).subtract(origin),buffers,travel,t,Vec3.atCenterOf(tip).add(t.scale(0.5)));
	}

	private static void drawSlide(CranePartEntity part,int sections,float extension,Level level,float pt,
			Matrix4f m,Matrix3f nm,UnaryOperator<Vec3> map,MultiBufferSource buffers,Direction travel,Vec3 t,Vec3 face) {
		float[][] cells = TelescopicBoomMath.sleeves(sections, extension);
		for (float[] c : cells) {
			// RIG-8: half a pixel in from the outer sections - at 7 px the inner section's chords lay in the section model's
			// chord faces (z-fighting along the whole boom; the same frame, so they never part)
			c[2] -= INSET;
		}
		int[] light = new int[cells.length];
		for (int k = 0; k < cells.length; k++) {
			light[k] = light(level, part.renderPoint(face.add(t.scale((cells[k][0] + cells[k][1]) / 2)), pt));
		}
		VertexConsumer panel = buffers.getBuffer(RenderType.entityCutoutNoCull(TelescopicBoomRenderer.LATTICE));
		for (int k = 0; k < cells.length; k++) {
			CraneRigDraw.panels(panel, m, nm, map, face, travel, cells[k], light[k]);
		}
		VertexConsumer chord = buffers.getBuffer(RenderType.entityCutoutNoCull(TelescopicBoomRenderer.CHORD));
		for (int k = 0; k < cells.length; k++) {
			CraneRigDraw.chords(chord, m, nm, map, face, travel, cells[k], light[k]);
		}
	}

	/** The hoist rope: guide sheave under the boom head (parent part's frame) straight down to the hook's top. */
	private static void rope(CranePartEntity hook, CraneRigPart row, CraneRigPart parentRow, @Nullable CranePartEntity parent,
			Level level, float pt, Matrix4f m, Matrix3f nm, Vec3 origin, MultiBufferSource buffers) {
		if (parent == null) {
			return;
		}
		Vec3 head = VecHelper.getCenterOf(row.jointRel.subtract(parentRow.pivotRel));
		Vec3 top = parent.renderPoint(head.add(0.0, -CraneHoistMath.PIVOT_DOWN, 0.0), pt).add(0.0, -CraneHoistMath.SHEAVE_RADIUS, 0.0);
		Vec3 bottom = hook.renderPoint(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, CraneHoistMath.HOOK_TOP, 0.0), pt);
		if (top.y - bottom.y >= 0.02) {
			CraneRigDraw.cable(buffers.getBuffer(RenderType.entityCutoutNoCull(CraneCableRenderer.CABLE)), m, nm, level, top,
					bottom, origin, CraneCableRenderer.SOCKET_B);
		}
	}

	/** RIG-8: the boom foot and inner sections drawn this far (half a pixel) inside the faces of the block models. */
	static final float INSET = 0.5F / 16.0F;

	/** RIG-7: sheave cable tables per crane base (client; rebuilt when its part table changes). */
	private static final java.util.Map<CraneBaseBlockEntity, CraneRigSheaveLinks> LINKS = new java.util.WeakHashMap<>();

	/**
	 * RIG-7 (user 11-05: "链接的那个绳子不见了"): the turret crane's sheave cables for the flat crane - every sheave of a
	 * part linked to the nearest sheave on an ancestor part (CraneCableMath.link over the parts' rows, positions in the
	 * assembly pose: pivot relative to the base plus the local cell). Null until every part is claimed here.
	 */
	@Nullable
	static CraneRigSheaveLinks links(CraneBaseBlockEntity base) {
		List<CraneRigPart> parts = base.parts();
		List<java.util.UUID> ids = parts.stream().map(p -> p.id).toList();
		CraneRigSheaveLinks have = LINKS.get(base);
		if (have != null && have.ids.equals(ids)) {
			return have;
		}
		List<Integer> rows = new java.util.ArrayList<>();
		List<BlockPos> locals = new java.util.ArrayList<>();
		List<int[]> pos = new java.util.ArrayList<>();
		for (int r = 0; r < parts.size(); r++) {
			CranePartEntity e = base.boundPart(r);
			com.simibubi.create.content.contraptions.Contraption c = e == null ? null : e.getContraption();
			if (c == null || c.getBlocks() == null) {
				return null;
			}
			for (java.util.Map.Entry<BlockPos, net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo> en
					: c.getBlocks().entrySet()) {
				if (en.getValue() != null && com.yourname.radaraddon.crane.CraneCableSheaveBlock.isSheave(en.getValue().state())) {
					BlockPos a = parts.get(r).pivotRel.offset(en.getKey());
					rows.add(r);
					locals.add(en.getKey());
					pos.add(new int[] {a.getX(), a.getY(), a.getZ()});
				}
			}
		}
		int[] parent = new int[parts.size()];
		for (int r = 0; r < parent.length; r++) {
			parent[r] = parts.get(r).parent;
		}
		int[] row = rows.stream().mapToInt(Integer::intValue).toArray();
		List<int[]> pairs = row.length < 2 ? List.of()
				: com.yourname.radaraddon.crane.CraneCableMath.link(row, parent, pos.toArray(new int[0][]));
		CraneRigSheaveLinks made = new CraneRigSheaveLinks(ids, row, locals.toArray(new BlockPos[0]), pairs);
		LINKS.put(base, made);
		return made;
	}

	/** The cables whose deeper end is on this part (each pair drawn once), both drums turning with the cable's length. */
	private static void sheaveCables(CraneBaseBlockEntity base, CranePartEntity part, int i, Level level, float pt, Matrix4f m,
			Matrix3f nm, Vec3 origin, MultiBufferSource buffers) {
		CraneRigSheaveLinks links = links(base);
		if (links == null || links.pairs.isEmpty()) {
			return;
		}
		for (int[] pr : links.pairs) {
			if (links.row[pr[0]] != i) {
				continue;
			}
			CranePartEntity other = base.boundPart(links.row[pr[1]]);
			if (other == null) {
				continue;
			}
			Vec3 a = part.renderPoint(CraneCableRenderer.anchor(part, links.local[pr[0]]), pt);
			Vec3 b = other.renderPoint(CraneCableRenderer.anchor(other, links.local[pr[1]]), pt);
			CraneRigDraw.cable(buffers.getBuffer(RenderType.entityCutoutNoCull(CraneCableRenderer.CABLE)), m, nm, level, a, b, origin,
					CraneCableRenderer.SOCKET_A | CraneCableRenderer.SOCKET_B);
			float turn = (float) com.yourname.radaraddon.crane.CraneCableMath.drumTurns(a.distanceTo(b), CraneCableRenderer.DRUM_RADIUS);
			VertexConsumer dv = buffers.getBuffer(RenderType.entityCutoutNoCull(CraneCableRenderer.DRUM));
			CraneRigDraw.drum(dv, m, nm, level, part.getContraption(), links.local[pr[0]], turn, l -> part.renderPoint(l, pt), origin);
			CraneRigDraw.drum(dv, m, nm, level, other.getContraption(), links.local[pr[1]], -turn, l -> other.renderPoint(l, pt), origin);
		}
	}

	/**
	 * Render box of a part with what it draws: a boom's inner sections reach its longest slide out, a hook's rope up.
	 * RIG-S1: the root part draws every part's extras (render), so its box holds every other part's box too.
	 */
	@Nullable
	public static AABB cullBox(CranePartEntity part) {
		CraneBaseBlockEntity base = base(part);
		if (base == null) {
			return null;
		}
		List<CraneRigPart> parts = base.parts();
		int i = base.rowOf(part.getUUID());
		int reach = 0;
		for (CraneRigPart c : parts) {
			if (c.parent == i && c.kind == CraneRigLayout.SLIDE) {
				reach = Math.max(reach, c.maxSlide);
			}
		}
		AABB box = part.getBoundingBox();
		if (reach > 0) {
			box = box.inflate(reach + 1.0);
		}
		if (parts.get(i).kind == CraneRigLayout.HOIST) {
			box = box.expandTowards(0.0, base.jointValue(i) + 2.0, 0.0);
			if (slingEntry(base, part) != null) {
				// RIG-5 review 10: slings reach up to MAX_ROPE from the hook; a hook off screen keeps drawing them
				box = box.inflate(com.yourname.radaraddon.crane.CraneRopeOps.MAX_ROPE);
			}
		}
		// RIG-7: a sheave cable drawn from here reaches the other end's part
		CraneRigSheaveLinks links = LINKS.get(base);
		if (links != null && links.ids.size() == parts.size()) {
			for (int[] pr : links.pairs) {
				CranePartEntity other = links.row[pr[0]] == i ? base.boundPart(links.row[pr[1]]) : null;
				if (other != null) {
					box = box.minmax(other.getBoundingBox());
				}
			}
		}
		if (i == 0) {
			// RIG-S1: the root draws for all (one level deep: the others' boxes are their own)
			for (int r = 1; r < parts.size(); r++) {
				CranePartEntity p = base.boundPart(r);
				AABB b = p == null || p == part ? null : cullBox(p);
				if (b != null) {
					box = box.minmax(b);
				}
			}
		}
		return box;
	}

	private static int light(Level level, Vec3 at) {
		return CraneRigDraw.light(level, at);
	}
}
