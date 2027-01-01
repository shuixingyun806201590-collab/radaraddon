package com.yourname.radaraddon.vehicle.building.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.vehicle.building.FallingStructureEntity;
import com.yourname.radaraddon.vehicle.building.StructureRegistry;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FallingStructureRenderer extends EntityRenderer<FallingStructureEntity> {
    private final Matrix4f transform = new Matrix4f();

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(StructureRegistry.FALLING_STRUCTURE.get(), FallingStructureRenderer::new);
    }

    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        FallingStructureEntity.clientTick = StructureClient::tick;
    }

    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> StructureClient.clear());
    }

    public FallingStructureRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    @Override public ResourceLocation getTextureLocation(FallingStructureEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    @Override public void render(FallingStructureEntity e, float yaw, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        if (e.cellCount() == 0 || e.isRemoved()) return;
        transform.set(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        applyMotion(transform, e.renderDrop(partial), e.renderTheta(partial), e.dirX(), e.dirZ());
        StructureClient.mesh(e, light).draw(transform);
    }

    static void applyMotion(Matrix4f view, double drop, double angle, double dx, double dz) {
        view.translate(0, (float)drop, 0);
        if (angle != 0) view.rotate((float)angle, (float)dz, 0, (float)-dx);
    }
}
