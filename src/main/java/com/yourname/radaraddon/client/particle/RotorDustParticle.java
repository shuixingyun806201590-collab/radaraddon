package com.yourname.radaraddon.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class RotorDustParticle extends TextureSheetParticle {
    private final SpriteSet sprites;

    protected RotorDustParticle(ClientLevel level, double x, double y, double z,
                                double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z, 0, 0, 0);
        this.sprites = sprites;
        this.lifetime = 45 + level.random.nextInt(35);
        this.gravity = 0.035f;
        this.friction = 0.94f;
        this.quadSize = 0.9f + level.random.nextFloat() * 1.4f;
        this.xd = vx;
        this.yd = Math.max(0.01, vy);
        this.zd = vz;
        this.setSpriteFromAge(sprites);
        this.rCol = this.gCol = this.bCol = 0.58f + level.random.nextFloat() * 0.3f;
        this.alpha = 0.8f;
    }

    @Override
    public void tick() {
        super.tick();
        setSpriteFromAge(sprites);
        alpha *= 0.975f;
        quadSize *= 1.012f;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @OnlyIn(Dist.CLIENT)
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public Provider(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double vx, double vy, double vz) {
            return new RotorDustParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }
}
