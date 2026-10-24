package com.yourname.radaraddon.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ClusterBurstParticle extends TextureSheetParticle {
    private final SpriteSet spriteSet;
    
    protected ClusterBurstParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet spriteSet) {
        super(level, x, y, z);
        this.spriteSet = spriteSet;
        this.setSize(0.4f, 0.4f);
        this.quadSize *= 1.2f;
        this.lifetime = 20;
        this.gravity = 0.04f;
        this.xd = vx * 2.0;
        this.yd = vy * 2.0;
        this.zd = vz * 2.0;
        this.setSpriteFromAge(spriteSet);
    }
    
    @Override
    public void tick() {
        super.tick();
        this.setSpriteFromAge(this.spriteSet);
        this.quadSize *= 0.95f;
        this.alpha *= 0.95f;
    }
    
    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }
    
    @OnlyIn(Dist.CLIENT)
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet spriteSet;
        public Provider(SpriteSet spriteSet) { this.spriteSet = spriteSet; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            // No sprites loaded (its particles/*.json was missing until 10-24): no particle, rather than a NullPointerException out of addParticle.
            try { return new ClusterBurstParticle(level, x, y, z, vx, vy, vz, spriteSet); } catch (NullPointerException | IllegalStateException ex) { return null; }
        }
    }
}
