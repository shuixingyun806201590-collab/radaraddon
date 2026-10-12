package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.RackVisualShiftModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 无 BE 挂架：烘焙时把格坐标塞进 ThreadLocal，让 {@link RackVisualShiftModel} 能读到像素偏移。
 * 独立顶层 mixin，禁止内部类型。
 */
@Mixin(ModelBlockRenderer.class)
public abstract class MixinModelBlockRendererRackShift {

	@Inject(
			method = "tesselateBlock(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZLnet/minecraft/util/RandomSource;JILnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
			at = @At("HEAD"),
			remap = false,
			require = 0)
	private void radaraddon$rackPushForge(
			BlockAndTintGetter level, BakedModel model, BlockState state, BlockPos pos,
			PoseStack pose, VertexConsumer consumer, boolean checkSides, RandomSource random,
			long seed, int overlay, ModelData data, RenderType type, CallbackInfo ci) {
		RackVisualShiftModel.pushPos(pos);
	}

	@Inject(
			method = "tesselateBlock(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZLnet/minecraft/util/RandomSource;JILnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
			at = @At("RETURN"),
			remap = false,
			require = 0)
	private void radaraddon$rackPopForge(
			BlockAndTintGetter level, BakedModel model, BlockState state, BlockPos pos,
			PoseStack pose, VertexConsumer consumer, boolean checkSides, RandomSource random,
			long seed, int overlay, ModelData data, RenderType type, CallbackInfo ci) {
		RackVisualShiftModel.popPos();
	}
}
