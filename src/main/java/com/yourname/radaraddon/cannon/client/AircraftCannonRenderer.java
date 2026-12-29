package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ModelEvent;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.cannon.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AircraftCannonRenderer implements BlockEntityRenderer<AircraftCannonBlockEntity> {
    private static final ResourceLocation DRUM = new ResourceLocation("radaraddon", "block/aircraft_cannon_rotary_20mm_drum");

    private static final ResourceLocation BARREL40 = new ResourceLocation("radaraddon", "block/aircraft_cannon_40mm_barrel");
    private static final ResourceLocation BARREL57 = new ResourceLocation("radaraddon", "block/aircraft_cannon_57mm_barrel");
    private static final ResourceLocation BARREL75 = new ResourceLocation("radaraddon", "block/aircraft_cannon_75mm_barrel");
    private static final ResourceLocation HEAVY_DRUM = new ResourceLocation("radaraddon", "block/heavy_rotary_cannon_30mm_drum");

    @SubscribeEvent public static void registerDrum(ModelEvent.RegisterAdditional event) {
        event.register(DRUM);
        event.register(BARREL40);
        event.register(BARREL57);
        event.register(BARREL75);
        event.register(HEAVY_DRUM);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(AircraftCannonRegistry.GUN_BE.get(), AircraftCannonRenderer::new);
        event.registerEntityRenderer(AircraftCannonRegistry.SHELL.get(), CannonTracerRenderer::new);
        event.registerEntityRenderer(AircraftCannonRegistry.SHELL30.get(), CannonTracerRenderer::new);
        event.registerEntityRenderer(AircraftCannonRegistry.SHELL40.get(), CannonTracerRenderer::new);
        event.registerEntityRenderer(AircraftCannonRegistry.SHELL57.get(), CannonTracerRenderer::new);
        event.registerEntityRenderer(AircraftCannonRegistry.SHELL75.get(), CannonTracerRenderer::new);
    }

    private final CannonBeltModel[] belts = new CannonBeltModel[AircraftCannonProfile.values().length];

    public AircraftCannonRenderer(BlockEntityRendererProvider.Context context) {}

    @Override public void render(AircraftCannonBlockEntity gun, float partial, PoseStack stack,
                                 MultiBufferSource buffers, int light, int overlay) {
        var state = gun.getBlockState();
        if (!(state.getBlock() instanceof AircraftCannonBlock block)) return;
        Vec3 forward = Vec3.atLowerCornerOf(state.getValue(AircraftCannonBlock.FACING).getNormal());
        boolean sliding = block.profile.sliding();
        Vec3 shift = RackVisualShift.offset(gun);
        double stroke = gun.recoil(partial) / 16;
        Vec3 translation = sliding ? shift : shift.subtract(forward.scale(stroke));
        var blocks = Minecraft.getInstance().getBlockRenderer();
        stack.pushPose();
        stack.translate(translation.x, translation.y, translation.z);
        var north = state.setValue(AircraftCannonBlock.FACING, net.minecraft.core.Direction.NORTH);
        var model = blocks.getBlockModel(north);
        int index = block.profile.ordinal();
        var belt = belts[index];
        if (belt == null || !belt.matches(model))
            belts[index] = belt = new CannonBeltModel(model, north, block.profile);
        ResourceLocation moving = switch (block.profile) {
            case ROTARY_20 -> DRUM;
            case HEAVY -> HEAVY_DRUM;
            case SINGLE_40 -> BARREL40;
            case SINGLE_57 -> BARREL57;
            case SINGLE_75 -> BARREL75;
            default -> null;
        };
        stack.translate(.5, .5, .5);
        switch (state.getValue(AircraftCannonBlock.FACING)) {
            case SOUTH -> stack.mulPose(Axis.YP.rotationDegrees(180));
            case EAST -> stack.mulPose(Axis.YP.rotationDegrees(-90));
            case WEST -> stack.mulPose(Axis.YP.rotationDegrees(90));
            case UP -> stack.mulPose(Axis.XP.rotationDegrees(90));
            case DOWN -> stack.mulPose(Axis.XP.rotationDegrees(-90));
        }
        stack.translate(-.5, -.5, -.5);
        var out = buffers.getBuffer(RenderType.cutout());
        blocks.getModelRenderer().renderModel(stack.last(), out, north, belt, 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        belt.draw(gun, partial, stack, out, light, overlay);
        if (moving != null) {
            stack.translate(.5, .5, .5);
            if (sliding) stack.translate(0, 0, stroke);
            else stack.mulPose(Axis.ZP.rotationDegrees(gun.drumAngle(partial)));
            stack.translate(-.5, -.5, -.5);
            blocks.getModelRenderer().renderModel(stack.last(), buffers.getBuffer(RenderType.cutout()), state,
                    Minecraft.getInstance().getModelManager().getModel(moving), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        }
        stack.popPose();
    }
}
