package com.yourname.radaraddon.siren.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.siren.DiveSirenBlock;
import com.yourname.radaraddon.siren.DiveSirenBlockEntity;
import com.yourname.radaraddon.siren.DiveSirenRegistry;
import com.yourname.radaraddon.siren.DiveSirenStyle;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DiveSirenRenderer implements BlockEntityRenderer<DiveSirenBlockEntity> {
    private static final ResourceLocation ROTOR = new ResourceLocation("radaraddon", "block/dive_siren_rotor");
    private BakedModel model;
    private List<BakedQuad> blades = List.of();

    public DiveSirenRenderer(BlockEntityRendererProvider.Context context) {}

    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) {
        event.register(ROTOR);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DiveSirenRegistry.BLOCK_ENTITY.get(), DiveSirenRenderer::new);
    }

    @Override public void render(DiveSirenBlockEntity siren, float partial, PoseStack stack,
                                 MultiBufferSource buffers, int light, int overlay) {
        var state = siren.getBlockState();
        if (!(state.getBlock() instanceof DiveSirenBlock)) return;
        // The body is in the chunk mesh. Refresh the two blades only on model reload.
        var baked = Minecraft.getInstance().getModelManager().getModel(ROTOR);
        if (baked != model) {
            blades = List.copyOf(baked.getQuads(null, null, RandomSource.create(42), ModelData.EMPTY, null));
            model = baked;
        }
        boolean pod = state.getValue(DiveSirenBlock.STYLE) == DiveSirenStyle.WING_POD;
        double y = pod ? 8 - 3.9 * state.getValue(DiveSirenBlock.FACING).getStepY() : 8;
        stack.pushPose();
        try {
            stack.translate(.5, y / 16, .5);
            switch (state.getValue(DiveSirenBlock.HORIZONTAL_FACING)) {
                case SOUTH -> stack.mulPose(Axis.YP.rotationDegrees(180));
                case EAST -> stack.mulPose(Axis.YP.rotationDegrees(-90));
                case WEST -> stack.mulPose(Axis.YP.rotationDegrees(90));
            }
            stack.translate(0, 0, ((pod ? .71 : 1) - 8) / 16);
            stack.mulPose(Axis.ZP.rotationDegrees(siren.rotorAngle(partial)));
            if (pod) stack.scale(.71f, .71f, .71f);
            stack.translate(-.5, -.5, -.5);
            var pose = stack.last();
            var out = buffers.getBuffer(RenderType.cutout());
            for (var quad : blades) out.putBulkData(pose, quad, 1, 1, 1, light, overlay);
        } finally {
            stack.popPose();
        }
    }
}
