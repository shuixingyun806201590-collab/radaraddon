package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraft.client.renderer.RenderType;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.cannon.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AircraftCannonRenderer implements BlockEntityRenderer<AircraftCannonBlockEntity> {
    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) {
        CannonWorldMesh.register(event);
    }

    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) resources -> CannonWorldMesh.clear());
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(AircraftCannonRegistry.GUN_BE.get(), AircraftCannonRenderer::new);
    }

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
        var north = state.setValue(AircraftCannonBlock.FACING, net.minecraft.core.Direction.NORTH);
        var mesh = CannonWorldMesh.get(block.profile, north);
        stack.pushPose();
        stack.translate(translation.x, translation.y, translation.z);
        stack.translate(.5, .5, .5);
        switch (state.getValue(AircraftCannonBlock.FACING)) {
            case SOUTH -> stack.mulPose(Axis.YP.rotationDegrees(180));
            case EAST -> stack.mulPose(Axis.YP.rotationDegrees(-90));
            case WEST -> stack.mulPose(Axis.YP.rotationDegrees(90));
            case UP -> stack.mulPose(Axis.XP.rotationDegrees(90));
            case DOWN -> stack.mulPose(Axis.XP.rotationDegrees(-90));
        }
        stack.translate(-.5, -.5, -.5);
        try {
            mesh.begin();
            try {
                mesh.draw(0,stack,light);
                if (gun instanceof BellyTurretCannonBlockEntity station) {
                    BellyTurretRenderer.draw(station,mesh,partial,stack,light);
                } else if (sliding || block.profile==AircraftCannonProfile.ROTARY_20
                        || block.profile==AircraftCannonProfile.HEAVY) {
                    stack.pushPose();
                    stack.translate(.5,.5,.5);
                    if (sliding) stack.translate(0,0,stroke);
                    else stack.mulPose(Axis.ZP.rotationDegrees(gun.drumAngle(partial)));
                    stack.translate(-.5,-.5,-.5);
                    mesh.draw(1,stack,light);
                    stack.popPose();
                }
                float heat=gun.normalizedHeat(partial);
                if (heat>.30f) mesh.glow(heat);
            } finally {
                mesh.end();
            }
            // This model-view pose includes the ship and mount offsets.
            var m = stack.last().pose();
            if (m.m30()*m.m30()+m.m31()*m.m31()+m.m32()*m.m32() <= 48*48)
                mesh.belt.draw(gun,partial,stack,buffers.getBuffer(RenderType.cutout()),light,overlay);
        } finally {
            stack.popPose();
        }
    }
}
