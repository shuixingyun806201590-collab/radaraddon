package com.yourname.radaraddon.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 照明弹闪光粒子 —— 参照爆炸效果分析包中的 spark 材质设计。
 * 粒子较大、发光、缓慢飘落，模拟空中悬挂的光源。
 */
@OnlyIn(Dist.CLIENT)
public class IlluminationFlareParticle extends TextureSheetParticle {
    private final SpriteSet spriteSet;

    protected IlluminationFlareParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet spriteSet) {
        super(level, x, y, z);
        this.spriteSet = spriteSet;
        this.setSize(0.6f, 0.6f);
        this.quadSize *= 3.0f;          // 较大粒子，模拟光源
        this.lifetime = 30 + level.random.nextInt(20);
        this.gravity = 0.005f;          // 极轻重力，几乎悬浮
        this.xd = vx * 0.1;
        this.yd = vy * 0.1;
        this.zd = vz * 0.1;
        this.setSpriteFromAge(spriteSet);

        // 高亮度颜色：暖白色
        this.rCol = 1.0f;
        this.gCol = 0.95f;
        this.bCol = 0.8f;
        this.alpha = 0.9f;
    }

    @Override
    public void tick() {
        super.tick();
        this.setSpriteFromAge(this.spriteSet);
        // 生命周期内保持较大尺寸，接近死亡时略微缩小
        if (this.age > this.lifetime - 10) {
            this.quadSize *= 0.95f;
            this.alpha *= 0.95f;
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        // 使用加亮混合，模拟发光效果
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        // 强制最大亮度，确保在黑暗中也能看到
        return 0xF000F0;
    }

    @OnlyIn(Dist.CLIENT)
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet spriteSet;
        public Provider(SpriteSet spriteSet) { this.spriteSet = spriteSet; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new IlluminationFlareParticle(level, x, y, z, vx, vy, vz, spriteSet);
        }
    }
}
