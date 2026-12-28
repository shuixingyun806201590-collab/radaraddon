package com.yourname.radaraddon.bread.client.particle;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import com.yourname.radaraddon.client.TerrainSpriteParticle;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Lets the same animated Bread particles render when the explosion is beyond the terrain far plane. */
@OnlyIn(Dist.CLIENT)
public abstract class DetachedBreadExplosionParticle extends TerrainSpriteParticle {
    private boolean detached;

    protected DetachedBreadExplosionParticle(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Override
    public void tick() {
        // Native particles and the detached event can arrive in either order.
        if (age < 4 && com.yourname.radaraddon.client.MunitionEventFx.coversBlast(level, x, y, z)) {
            remove();
            return;
        }
        super.tick();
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
    public final void renderForTerrain(VertexConsumer buffer, Camera camera, float partialTick, boolean masked) {
        if (masked || !detached) {
            super.renderForTerrain(buffer, camera, partialTick, masked);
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
            super.renderForTerrain(buffer, camera, partialTick, masked);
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
            super.renderForTerrain(buffer, camera, partialTick, masked);
        } finally {
            x = sx; y = sy; z = sz;
            xo = prevX; yo = prevY; zo = prevZ;
            quadSize = size;
        }
    }
}
