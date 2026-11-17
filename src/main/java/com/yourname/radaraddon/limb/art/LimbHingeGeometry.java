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
 * frame turned into the south-authored model's ({@link LimbHingePose#toModel}), then the block state's own turn (the
 * blockstate's {@code y}) about the cell's centre. Top-level class.
 */
public final class LimbHingeGeometry implements IUnbakedGeometry<LimbHingeGeometry> {
	private final String kind;

	public LimbHingeGeometry(String kind) {
		this.kind = kind;
	}

	@Override
	public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state,
			ItemOverrides overrides, ResourceLocation location) {
		TextureAtlasSprite particle = sprites.apply(tile("plate"));
		LimbHingeArt art = LimbHingeArt.get(kind);
		List<BakedQuad> quads = new ArrayList<>();
		if (art != null) {
			double[][] m = art.pose.bodies(0.0, 0.0);
			double[] toModel = LimbHingePose.toModel();
			Transformation turn = state.getRotation();
			Matrix4f rot = turn.getMatrix();
			Matrix3f nrot = turn.getNormalMatrix();
			for (int i = 0; i < LimbHingePose.COUNT; i++) {
				if (m[i] == null) {
					continue;
				}
				double[] g = LimbHingePose.mul(toModel, m[i]);
				for (LimbHingeQuad q : art.bodies.get(i)) {
					quads.add(bake(q, g, rot, nrot, sprites.apply(tile(q.tile))));
				}
			}
		}
		return new LimbHingeModel(quads, particle, context.getTransforms());
	}

	static Material tile(String t) {
		return new Material(InventoryMenu.BLOCK_ATLAS, new ResourceLocation("radaraddon", "block/limb/" + t));
	}

	private static BakedQuad bake(LimbHingeQuad q, double[] g, Matrix4f rot, Matrix3f nrot, TextureAtlasSprite sprite) {
		double[] nn = LimbHingePose.applyDir(g, q.normal[0], q.normal[1], q.normal[2]);
		Vector3f n = nrot.transform(new Vector3f((float) nn[0], (float) nn[1], (float) nn[2])).normalize();
		QuadBakingVertexConsumer.Buffered b = new QuadBakingVertexConsumer.Buffered();
		b.setSprite(sprite);
		b.setDirection(Direction.getNearest(n.x, n.y, n.z));
		b.setShade(true);
		b.setTintIndex(-1);
		b.setHasAmbientOcclusion(false);
		for (int k = 0; k < 4; k++) {
			double[] p = LimbHingePose.apply(g, q.pos[3 * k], q.pos[3 * k + 1], q.pos[3 * k + 2]);
			// the model's cell: blocks 0..1, the pivot at its centre; the state's turn about that centre
			Vector4f v = rot.transform(new Vector4f((float) p[0], (float) p[1], (float) p[2], 1.0F));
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
