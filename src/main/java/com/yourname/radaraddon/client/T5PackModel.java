package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;

/**
 * PC-6 (user 11-14, the 101st's T-5 - reference photos 13, 14, 16, 05): the parachute assembly on a jumper, on the
 * player model's own body and legs (model space: y down, -z his front, -x his right). On the back the main pack - a
 * khaki box with a laced cover (part "cover", gone once the static line has torn it off) over its tray, the white static
 * line folded across it; the stowed line over the left shoulder to the snap on the chest ("stow", off when hooked up or
 * open); the harness - shoulder straps with their adapters, the risers folded on the shoulders, the chest strap and
 * snap, the waist band; across the belly the reserve - "TOP", elastic bands, the flap, the red D handle on the wearer's
 * right, the D rings that hold it; a leg strap round each thigh (at different heights and sizes: the legs overlap). Every box
 * touches or sits a hair into the next; none shares a face with another (tools/ai/test_t5_static_line.py). Texture
 * textures/entity/t5_pack.png (tools/ai/gen_t5_static_line_art.py): flat tiles a material each, the lacing and "TOP" on
 * their faces, a plain white and a plain khaki corner for the static line renderer. Top-level class.
 */
public final class T5PackModel {

	public static final ModelLayerLocation LAYER = new ModelLayerLocation(new ResourceLocation("radaraddon", "t5_pack"), "main");
	public static final ResourceLocation TEX = new ResourceLocation("radaraddon", "textures/entity/t5_pack.png");
	/** Plain texels (u, v in 0..1) for StaticLineCableRenderer: the white line, the khaki cover. */
	public static final float WHITE_U = 62.5F / 64.0F, WHITE_V = 62.5F / 64.0F, KHAKI_U = 58.5F / 64.0F, KHAKI_V = 62.5F / 64.0F;

	private final ModelPart body, cover, stow, leftLeg, rightLeg;

	public T5PackModel(ModelPart root) {
		body = root.getChild("body");
		cover = body.getChild("cover");
		stow = body.getChild("stow");
		leftLeg = root.getChild("left_leg");
		rightLeg = root.getChild("right_leg");
	}

	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		// the main pack's cover (laced, the static line folded on it)
		body.addOrReplaceChild("cover", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-3.5F, 1.0F, 3.3F, 7.0F, 10.0F, 2.2F)
				.texOffs(32, 40).addBox(-3.1F, 4.1F, 5.45F, 6.2F, 0.6F, 0.3F)
				.texOffs(32, 40).addBox(-3.1F, 5.7F, 5.45F, 6.2F, 0.6F, 0.3F)
				.texOffs(32, 40).addBox(-3.1F, 7.3F, 5.45F, 6.2F, 0.6F, 0.3F)
				.texOffs(32, 40).addBox(-3.1F, 8.9F, 5.45F, 6.2F, 0.6F, 0.3F), PartPose.ZERO);
		// the static line stowed: over the left shoulder, down the chest, the snap
		body.addOrReplaceChild("stow", CubeListBuilder.create()
				.texOffs(32, 40).addBox(2.0F, -0.75F, -2.8F, 1.2F, 0.6F, 8.2F)
				.texOffs(32, 40).addBox(2.1F, -0.3F, -2.85F, 1.0F, 5.0F, 0.45F)
				.texOffs(0, 40).addBox(1.85F, 4.1F, -3.25F, 1.5F, 2.4F, 0.7F), PartPose.ZERO);
		// the tray, the harness, the reserve
		body.addOrReplaceChild("rest", CubeListBuilder.create()
				.texOffs(20, 0).addBox(-3.7F, 0.7F, 2.0F, 7.4F, 10.6F, 1.3F)
				// shoulder straps (front), over the shoulders, adapters, the risers folded on top
				.texOffs(0, 24).addBox(1.65F, 0.1F, -2.45F, 1.5F, 10.9F, 0.5F)
				.texOffs(0, 24).addBox(-3.15F, 0.1F, -2.45F, 1.5F, 10.9F, 0.5F)
				.texOffs(0, 24).addBox(1.58F, -0.5F, -2.35F, 1.64F, 0.6F, 4.7F)
				.texOffs(0, 24).addBox(-3.22F, -0.5F, -2.35F, 1.64F, 0.6F, 4.7F)
				.texOffs(0, 40).addBox(1.45F, 1.25F, -2.8F, 1.9F, 0.7F, 0.7F)
				.texOffs(0, 40).addBox(-3.35F, 1.25F, -2.8F, 1.9F, 0.7F, 0.7F)
				.texOffs(32, 24).addBox(1.55F, -1.25F, 0.0F, 1.7F, 0.9F, 3.2F)
				.texOffs(32, 24).addBox(-3.25F, -1.25F, 0.0F, 1.7F, 0.9F, 3.2F)
				// chest strap and its snap, the waist band
				.texOffs(0, 24).addBox(-4.3F, 3.25F, -2.55F, 8.6F, 1.1F, 0.5F)
				.texOffs(0, 40).addBox(-0.8F, 3.0F, -2.95F, 1.6F, 1.6F, 0.7F)
				.texOffs(0, 24).addBox(-4.3F, 10.45F, -2.3F, 8.6F, 1.1F, 4.6F)
				// the reserve: box, flap, elastic bands, the D rings it hangs on, the red D handle (the wearer's right: -x)
				.texOffs(0, 14).addBox(-5.5F, 6.5F, -5.5F, 11.0F, 5.0F, 3.4F)
				.texOffs(30, 14).addBox(-2.75F, 7.6F, -5.75F, 5.5F, 3.2F, 0.3F)
				.texOffs(48, 24).addBox(3.2F, 6.425F, -5.55F, 0.4F, 5.15F, 3.5F)
				.texOffs(48, 24).addBox(-3.6F, 6.425F, -5.55F, 0.4F, 5.15F, 3.5F)
				.texOffs(0, 40).addBox(4.0F, 5.6F, -3.2F, 0.8F, 1.0F, 0.6F)
				.texOffs(0, 40).addBox(-4.8F, 5.6F, -3.2F, 0.8F, 1.0F, 0.6F)
				.texOffs(16, 40).addBox(-6.425F, 7.5F, -4.65F, 0.45F, 3.0F, 0.5F)
				.texOffs(16, 40).addBox(-6.25F, 7.475F, -4.625F, 0.9F, 0.45F, 0.45F)
				.texOffs(16, 40).addBox(-6.25F, 10.075F, -4.625F, 0.9F, 0.45F, 0.45F), PartPose.ZERO);
		// a leg strap round each thigh, the two at different heights (the legs overlap at the crotch)
		root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(0, 24).addBox(-2.35F, 1.2F, -2.35F, 4.7F, 1.2F, 4.7F),
				PartPose.offset(1.9F, 12.0F, 0.0F));
		root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(0, 24).addBox(-2.3F, 1.5F, -2.3F, 4.6F, 1.2F, 4.6F),
				PartPose.offset(-1.9F, 12.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	/** Follow the wearer's model; {@code open}: under a canopy (the cover torn off); {@code hooked}: the line is on the cable. */
	public void pose(HumanoidModel<?> m, boolean open, boolean hooked) {
		body.copyFrom(m.body);
		leftLeg.copyFrom(m.leftLeg);
		rightLeg.copyFrom(m.rightLeg);
		cover.visible = !open;
		stow.visible = !open && !hooked;
	}

	public void render(PoseStack ms, VertexConsumer vc, int light, int overlay) {
		body.render(ms, vc, light, overlay);
		leftLeg.render(ms, vc, light, overlay);
		rightLeg.render(ms, vc, light, overlay);
	}
}
