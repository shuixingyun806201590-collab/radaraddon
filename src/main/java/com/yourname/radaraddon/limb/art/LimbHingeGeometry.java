package com.yourname.radaraddon.limb.art;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraftforge.client.model.geometry.IGeometryBakingContext;
import net.minecraftforge.client.model.geometry.IUnbakedGeometry;
import net.minecraftforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * LIMB-4 (client): bakes the approved hinge at rest into quads - {@link LimbHingeArt}'s bodies at pitch 0 / yaw 0, the preview's
 * frame turned into the south-authored model's ({@link LimbHingePose#toModel}), scaled to the hinge's size and shared out
 * among its cells ({@link LimbHingeMesh#cellQuads}), then the block state's own turn (the blockstate's {@code y}) about the
 * cell's centre. Top-level class.
 */
public final class LimbHingeGeometry implements IUnbakedGeometry<LimbHingeGeometry> {
	private final String kind;
	/** Hinge size (cells across) and which of its cells this model is (LimbHingeShape's index). */
	private final int size, cell;
	/** R3h: a wide-angle joint placed to bend up (LimbHingePose#turnedOver). */
	private final boolean up;

	public LimbHingeGeometry(String kind, int size, int cell, boolean up) {
		this.kind = kind;
		this.size = Math.max(1, size);
		this.cell = cell;
		this.up = up;
	}

	@Override
	public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state,
			ItemOverrides overrides, ResourceLocation location) {
		TextureAtlasSprite particle = sprites.apply(tile("plate"));
		LimbHingeArt art = LimbHingeArt.get(kind);
		List<LimbHingeQuad> still = LimbHingeArt.fixedPart(kind);
		List<BakedQuad> quads = new ArrayList<>();
		if (art == null && still != null) {
			// a fixed block (the leg's base): its boxes as they are, the block state's turn
			Transformation turn = state.getRotation();
			for (LimbHingeQuad q : LimbHingeMesh.cellQuads(LimbHingeMesh.restModel(List.of(still), new double[][] {LimbHingePose.identity()}), 1, 0)) {
				quads.add(bake(q, turn.getMatrix(), turn.getNormalMatrix(), sprites.apply(tile(q.tile))));
			}
		} else if (art != null) {
			// at rest, in the south-authored model, the cell's own share (n x n x n hinges: LimbHingeMesh#cellQuads)
			double[][] rest = art.pose.bodies(0.0, 0.0);
			List<LimbHingeQuad> mine = LimbHingeMesh.cellQuads(LimbHingeMesh.restModel(art.bodies, up ? LimbHingePose.turnedOver(rest) : rest), size, cell);
			Transformation turn = state.getRotation();
			Matrix4f rot = turn.getMatrix();
			Matrix3f nrot = turn.getNormalMatrix();
			for (LimbHingeQuad q : mine) {
				quads.add(bake(q, rot, nrot, sprites.apply(tile(q.tile))));
			}
		}
		return new LimbHingeModel(quads, particle, context.getTransforms());
	}

	static Material tile(String t) {
		return new Material(InventoryMenu.BLOCK_ATLAS, new ResourceLocation("radaraddon", "block/limb/" + t));
	}

	/** A quad of the cell's model (blocks 0..1) turned by the block state about the cell's centre. */
	private static BakedQuad bake(LimbHingeQuad q, Matrix4f rot, Matrix3f nrot, TextureAtlasSprite sprite) {
		Vector3f n = nrot.transform(new Vector3f((float) q.normal[0], (float) q.normal[1], (float) q.normal[2])).normalize();
		QuadBakingVertexConsumer.Buffered b = new QuadBakingVertexConsumer.Buffered();
		b.setSprite(sprite);
		b.setDirection(Direction.getNearest(n.x, n.y, n.z));
		b.setShade(true);
		b.setTintIndex(-1);
		b.setHasAmbientOcclusion(false);
		for (int k = 0; k < 4; k++) {
			// the state's turn about the cell's centre
			Vector4f v = rot.transform(new Vector4f((float) q.pos[3 * k] - 0.5F, (float) q.pos[3 * k + 1] - 0.5F, (float) q.pos[3 * k + 2] - 0.5F, 1.0F));
			b.vertex(v.x + 0.5, v.y + 0.5, v.z + 0.5);
			b.color(255, 255, 255, 255);
			b.uv(sprite.getU(q.uv[2 * k]), sprite.getV(q.uv[2 * k + 1]));
			b.uv2(0, 0);
			b.normal(n.x, n.y, n.z);
			b.endVertex();
		}
		return b.getQuad();
	}
}
