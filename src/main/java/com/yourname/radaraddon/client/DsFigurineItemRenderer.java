package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.deadlystrike.DsFigurineBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 手持、掉落物、物品栏：小底座握在手里，船体按大约 260% 画在上面。
 */
public final class DsFigurineItemRenderer extends BlockEntityWithoutLevelRenderer {

	private static final int CACHE = 6;
	private static final int[] STAMP = new int[CACHE];
	private static final DsFigurineBlockEntity[] HELD = new DsFigurineBlockEntity[CACHE];
	private static int cursor;

	public DsFigurineItemRenderer() {
		super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
	}

	@Override
	public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose,
			MultiBufferSource buffer, int packedLight, int packedOverlay) {
		DsFigurineBlockEntity be = resolve(stack);
		boolean ship = be != null && be.count > 0 && be.xs != null;
		int light = ctx == ItemDisplayContext.GUI || ctx == ItemDisplayContext.FIXED
				? LightTexture.FULL_BRIGHT
				: Math.max(packedLight, LightTexture.pack(12, 12));
		pose.pushPose();
		grip(pose, ctx, ship);
		drawBase(pose, buffer, light, packedOverlay, ship);
		if (ship) {
			float base = 0.46f;
			pose.translate(0.0, 0.25f * base, 0.0);
			DsFigurineMeshes.drawCarried(pose, be, light);
		}
		pose.popPose();
	}

	/** 原点留在底座中心。第三、第一人称把木板放进手心，不再立成一块板。 */
	private static void grip(PoseStack pose, ItemDisplayContext ctx, boolean ship) {
		boolean left = ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
				|| ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
		if (ctx == ItemDisplayContext.GUI) {
			pose.translate(0.5, 0.40, 0.5);
			pose.mulPose(Axis.XP.rotationDegrees(26));
			pose.mulPose(Axis.YP.rotationDegrees(210));
			pose.scale(0.52f, 0.52f, 0.52f);
			return;
		}
		if (ctx == ItemDisplayContext.GROUND) {
			pose.translate(0.5, 0.30, 0.5);
			pose.mulPose(Axis.YP.rotationDegrees(24));
			pose.scale(1.0f, 1.0f, 1.0f);
			return;
		}
		if (ctx == ItemDisplayContext.FIXED || ctx == ItemDisplayContext.HEAD) {
			pose.translate(0.5, 0.42, 0.5);
			pose.mulPose(Axis.YP.rotationDegrees(180));
			pose.scale(0.68f, 0.68f, 0.68f);
			return;
		}
		if (ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND) {
			pose.translate(left ? 0.30 : 0.70, 0.38, 0.70);
			pose.mulPose(Axis.YP.rotationDegrees(left ? 48 : -48));
			pose.mulPose(Axis.XP.rotationDegrees(18));
			pose.scale(0.48f, 0.48f, 0.48f);
			return;
		}
		pose.translate(0.5f + (left ? -0.06f : 0.06f), 0.20, 0.36);
		pose.mulPose(Axis.YP.rotationDegrees(left ? 78 : -78));
		pose.mulPose(Axis.XP.rotationDegrees(26));
		pose.mulPose(Axis.ZP.rotationDegrees(left ? 8 : -8));
		float s = ship ? 0.92f : 0.48f;
		pose.scale(s, s, s);
	}

	private static void drawBase(PoseStack pose, MultiBufferSource buffer, int light, int overlay, boolean ship) {
		Block block = RadarAddonMod.DS_FIGURINE_BLOCK.get();
		if (block == null) {
			return;
		}
		BlockState state = block.defaultBlockState();
		pose.pushPose();
		float base = ship ? 0.46f : 1.0f;
		pose.scale(base, base, base);
		pose.translate(-0.5, 0.0, -0.5);
		Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, pose, buffer, light, overlay);
		pose.popPose();
		if (buffer instanceof MultiBufferSource.BufferSource batched) {
			batched.endBatch();
		}
	}

	private static DsFigurineBlockEntity resolve(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return null;
		}
		CompoundTag tag = stack.getTagElement("BlockEntityTag");
		if (tag == null || !tag.contains("vox")) {
			return null;
		}
		int stamp = System.identityHashCode(tag);
		for (int i = 0; i < CACHE; i++) {
			if (HELD[i] != null && STAMP[i] == stamp) {
				return HELD[i];
			}
		}
		Block block = RadarAddonMod.DS_FIGURINE_BLOCK.get();
		if (block == null) {
			return null;
		}
		DsFigurineBlockEntity be = new DsFigurineBlockEntity(new BlockPos(1, 64, 1), block.defaultBlockState());
		try {
			be.load(tag);
		} catch (Throwable ex) {
			return null;
		}
		if (be.count <= 0 || be.xs == null) {
			return null;
		}
		int slot = cursor++ % CACHE;
		if (cursor < 0) {
			cursor = 0;
		}
		STAMP[slot] = stamp;
		HELD[slot] = be;
		return be;
	}
}
