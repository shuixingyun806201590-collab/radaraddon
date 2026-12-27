package com.yourname.radaraddon.limb.art;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbBend;
import com.yourname.radaraddon.limb.LimbHingeBlock;
import com.yourname.radaraddon.limb.LimbWideJointBlock;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * LIMB-4 (client): an assembled leg's hinges (standard, any size; the wide-angle joint, either way up), drawn per joint angle - the hinge block itself draws nothing inside the
 * contraption ({@link LimbHingeModel}). Each hinge belongs to the part it turns (its child: the block sits in that part, at
 * its pivot cell); its bodies are drawn in that part's frame with {@link LimbHingePose#inChild} - the link and crank as they
 * are, the clevis, cradle and the cylinders' barrels taken back by the joint's own angles (CraneRigServo, interpolated), so
 * they stand with the previous part. As the crane's extras (RIG-S1: a ship chunk with no blocks has no render section),
 * the leg's first part draws every hinge of its leg. Top-level class.
 */
public final class LimbHingeRender {
	private LimbHingeRender() {}

	/** From CranePartRenderer#render (after the structure): the hinges of the leg whose first part this is. */
	public static void render(CranePartEntity part, float pt, PoseStack ms, MultiBufferSource buffers, int light) {
		LimbBaseBlockEntity be = base(part);
		if (be == null) {
			return;
		}
		List<CranePartEntity> parts = be.boundParts();
		CraneRigServo servo = be.servo();
		if (parts.isEmpty() || parts.get(0) != part || servo == null) {
			return;
		}
		Vec3 origin = new Vec3(Mth.lerp(pt, part.xo, part.getX()), Mth.lerp(pt, part.yo, part.getY()), Mth.lerp(pt, part.zo, part.getZ()));
		var slide=be.slide;
		for (int j=0;j+1<be.jointCount() && j<parts.size();j++) {
			int count=slide.count(j);
			if (count==0 || parts.get(j)==null || !parts.get(j).renderablePart()) continue;
			float extension=Mth.lerp(pt,(float)slide.prior(j),(float)slide.travel(j))*0.001f;
			com.yourname.radaraddon.client.CraneRigRenderer.limbSleeve(parts.get(j),origin,pt,ms,buffers,
					be.facing(),be.slideEnd(j),count,extension);
		}
		TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
		VertexConsumer vc = null;
		Matrix4f pose = ms.last().pose();
		Matrix3f normal = ms.last().normal();
		boolean perspective = !com.yourname.radaraddon.client.ShaderPipelineCompat.shadowPass()
				&& LimbFaceRuns.perspective(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
		// A long arm may intersect the view while most individual links are outside.
		Matrix4f clip = perspective && !com.yourname.radaraddon.client.ShaderPipelineCompat.packInUse()
				? new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix())
						.mul(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(pose) : null;
		boolean resident = clip!=null && LimbHingeGpu.allowed(buffers);
		LimbHingeGpu batch = null;
		double[] body = new double[16], frame = new double[16], turn = new double[16], model = new double[16];
		for (int j = 0; j < parts.size() && 2 * j + 1 < servo.size(); j++) {
			CranePartEntity p = parts.get(j);
			BlockState hinge = p == null || !p.renderablePart() ? null : hingeOf(p);
			if (hinge == null) {
				continue;
			}
			LimbHingeBlock hb = (LimbHingeBlock) hinge.getBlock();
			LimbHingeArt art = LimbHingeArt.get(hb.wide() ? "wide" : "std");
			if (art == null) {
				continue;
			}
			int n = hb.size();
			double pitch = servo.value(2 * j, pt), yaw = servo.value(2 * j + 1, pt);
			// R3h: a wide-angle joint placed to bend up is the one bending down turned over about the leg, at the negated angles
			double[][] rel = up(hinge) ? LimbHingePose.turnedOver(art.pose.inChild(-pitch, -yaw)) : art.pose.inChild(pitch, yaw);
			// part frame at the pivot (the hinge cube's centre), the block state's turn, the hinge's size, the preview's frame
			LimbHingePose.mulInto(scale(n), LimbHingePose.toModel(), model);
			LimbHingePose.mulInto(facingTurn(hinge), model, turn);
			LimbHingePose.mulInto(partFrame(p, pt, origin, pivot(p)), turn, frame);
			var mesh = resident ? LimbHingeGpu.get(hb.wide(),art,atlas) : null;
			if (mesh != batch) {
				if (batch != null) batch.flush(ms.last(),light);
				batch = mesh;
				if (batch != null) batch.resetBatch();
			}
			if (batch != null) {
				batch.append(frame,rel,body,clip,ms.last(),light);
				continue;
			}
			if (vc == null) vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
			for (int i = 0; i < LimbHingePose.COUNT; i++) {
				if (rel[i] != null) {
					LimbHingePose.mulInto(frame, rel[i], body);
					draw(vc, pose, normal, body, art.bodies.get(i), atlas, light, perspective, clip);
				}
			}
		}
		if (batch != null) batch.flush(ms.last(),light);
	}

	/** The leg's base when {@code part} is one of its parts (client), else null. */
	static LimbBaseBlockEntity base(CranePartEntity part) {
		BlockPos owner = part.owner();
		if (owner == null || part.level() == null || !(part.level().getBlockEntity(owner) instanceof LimbBaseBlockEntity be) || !be.assembled()) {
			return null;
		}
		return be;
	}

	/** The part's own hinge (any size, or the wide-angle joint), or null. */
	static BlockState hingeOf(CranePartEntity p) {
		if (p.getContraption() == null) {
			return null;
		}
		for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> e : p.getContraption().getBlocks().entrySet()) {
			BlockState s = e.getValue().state();
			if (s.getBlock() instanceof LimbHingeBlock) {
				return s;
			}
		}
		return null;
	}

	/** R3h: a wide-angle joint placed to bend up (LimbWideJointBlock#BEND). */
	static boolean up(BlockState s) {
		return s.hasProperty(LimbWideJointBlock.BEND) && s.getValue(LimbWideJointBlock.BEND) == LimbBend.UP;
	}

	/** The hinge's pivot in the part (blocks): the centre of its cells (the n-cube's centre). */
	static Vec3 pivot(CranePartEntity p) {
		double x = 0, y = 0, z = 0;
		int c = 0;
		for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> e : p.getContraption().getBlocks().entrySet()) {
			if (e.getValue().state().getBlock() instanceof LimbHingeBlock) {
				x += e.getKey().getX() + 0.5;
				y += e.getKey().getY() + 0.5;
				z += e.getKey().getZ() + 0.5;
				c++;
			}
		}
		return c == 0 ? new Vec3(0.5, 0.5, 0.5) : new Vec3(x / c, y / c, z / c);
	}

	static double[] scale(int n) {
		return new double[] {n, 0, 0, 0, 0, n, 0, 0, 0, 0, n, 0, 0, 0, 0, 1};
	}

	/** Part-local blocks from {@code c} (the pivot) → render space from {@code origin}, at {@code pt}. */
	static double[] partFrame(CranePartEntity p, float pt, Vec3 origin, Vec3 c) {
		Vec3 o = p.renderPoint(c, pt).subtract(origin);
		Vec3 x = p.renderPoint(c.add(1, 0, 0), pt).subtract(origin).subtract(o);
		Vec3 y = p.renderPoint(c.add(0, 1, 0), pt).subtract(origin).subtract(o);
		Vec3 z = p.renderPoint(c.add(0, 0, 1), pt).subtract(origin).subtract(o);
		return new double[] {x.x, x.y, x.z, 0, y.x, y.y, y.z, 0, z.x, z.y, z.z, 0, o.x, o.y, o.z, 1};
	}

	/** The block state's turn of the south-authored model (its blockstate {@code y}: clockwise seen from above). */
	static double[] facingTurn(BlockState s) {
		Direction f = LimbHingeBlock.facing(s);
		int y = f == Direction.WEST ? 90 : f == Direction.NORTH ? 180 : f == Direction.EAST ? 270 : 0;
		return LimbHingePose.rotY(-Math.toRadians(y));
	}

	/** LIMB-IK2 perf: the body's baked quads (LimbHingeBaked) at {@code m} - the same vertices as the per-quad path had. */
	private static void draw(VertexConsumer vc, Matrix4f pose, Matrix3f normal, double[] m, List<LimbHingeQuad> quads, TextureAtlas atlas, int light, boolean perspective, Matrix4f clip) {
		if (!quads.isEmpty()) {
			var baked = LimbHingeBaked.of(quads, atlas);
			if (clip == null || baked.faces.visible(clip,m))
				baked.draw(vc, pose, normal, m, light, perspective);
		}
	}

	/** The cull box of a leg's first part: every part of the leg (it draws their hinges); null for anything else. */
	public static AABB cullBox(CranePartEntity part) {
		LimbBaseBlockEntity be = base(part);
		if (be == null) {
			return null;
		}
		List<CranePartEntity> parts = be.boundParts();
		if (parts.isEmpty() || parts.get(0) != part) {
			return null;
		}
		AABB box = part.getBoundingBox();
		for (CranePartEntity p : parts) {
			if (p != null) {
				box = box.minmax(p.getBoundingBox());
			}
		}
		return box;
	}
}
