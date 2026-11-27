package com.yourname.radaraddon.bread.client.particle;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.client.FarExplosionDraw;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Lets the same animated Bread particles render when the explosion is beyond the terrain far plane. */
@OnlyIn(Dist.CLIENT)
public abstract class DetachedBreadExplosionParticle extends TextureSheetParticle {
    private boolean detached;
    private long queuedFrame = Long.MIN_VALUE;

    protected DetachedBreadExplosionParticle(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    public void displayAtDistance(float radiusScale, float minimumSize) {
        detached = true;
        hasPhysics = false;
        quadSize = Math.max(quadSize * radiusScale, minimumSize);
    }

    @Override
    public boolean shouldCull() {
        return !detached && super.shouldCull();
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        var eye = camera.getPosition();
        double cutoff = Minecraft.getInstance().options.getEffectiveRenderDistance() * 8.0;
        if (eye.distanceToSqr(x,y,z) > cutoff * cutoff && FarFxDepth.enabled()) {
            FarFxDepth.request();
            if (queuedFrame != FarExplosionDraw.frame()) {
                queuedFrame = FarExplosionDraw.frame();
                FarExplosionDraw.add(this);
            }
            return;
        }
        renderForTerrain(buffer,camera,partialTick,false);
    }

    public final void renderForTerrain(VertexConsumer buffer, Camera camera, float partialTick, boolean masked) {
        if (masked || !detached) {
            super.render(buffer, camera, partialTick);
            return;
        }
        var eye = camera.getPosition();
        double dx = Mth.lerp(partialTick, xo, x) - eye.x;
        double dy = Mth.lerp(partialTick, yo, y) - eye.y;
        double dz = Mth.lerp(partialTick, zo, z) - eye.z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double cap = Minecraft.getInstance().options.getEffectiveRenderDistance() * 8.0;
        float fog = RenderSystem.getShaderFogStart();
        if (fog > 1) cap = Math.min(cap, fog);
        if (distance <= cap) {
            super.render(buffer, camera, partialTick);
            return;
        }
        double pull = cap / distance;
        double sx = x, sy = y, sz = z, prevX = xo, prevY = yo, prevZ = zo;
        float size = quadSize;
        try {
            xo = x = eye.x + dx * pull;
            yo = y = eye.y + dy * pull;
            zo = z = eye.z + dz * pull;
            quadSize *= (float)pull;
            super.render(buffer, camera, partialTick);
        } finally {
            x = sx; y = sy; z = sz;
            xo = prevX; yo = prevY; zo = prevZ;
            quadSize = size;
        }
    }
}
