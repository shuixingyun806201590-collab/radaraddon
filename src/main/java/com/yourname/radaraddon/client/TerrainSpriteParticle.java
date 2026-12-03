package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;

/** Keeps native particle motion and sprite animation while deferring a distant billboard to the terrain pass. */
public abstract class TerrainSpriteParticle extends TextureSheetParticle {
    private long queuedFrame = Long.MIN_VALUE;
    protected TerrainSpriteParticle(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        var eye = camera.getPosition();
        double cutoff = Minecraft.getInstance().options.getEffectiveRenderDistance() * 8.0;
        boolean clouds = com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active()
                && com.yourname.radaraddon.dhground.client.cloud.CloudPrefixVolume.supported() && FarFxDepth.particleReady();
        if (clouds || (eye.distanceToSqr(x,y,z) > cutoff * cutoff && FarFxDepth.enabled())) {
            FarFxDepth.request();
            if (queuedFrame != FarTerrainSpriteDraw.frame()) {
                queuedFrame = FarTerrainSpriteDraw.frame();
                FarTerrainSpriteDraw.add(this);
            }
            return;
        }
        renderForTerrain(buffer,camera,partialTick,false);
    }

    public void renderForTerrain(VertexConsumer buffer, Camera camera, float partialTick, boolean masked) {
        super.render(buffer, camera, partialTick);
    }
}
