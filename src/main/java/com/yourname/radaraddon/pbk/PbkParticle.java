package com.yourname.radaraddon.pbk;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
/** Bread 2.6 sprite art, bounded lifetime; the age curve is PBK-specific. */
public final class PbkParticle extends TextureSheetParticle {
    private final SpriteSet sprites;private final boolean smoke;
    public PbkParticle(ClientLevel l,double x,double y,double z,double vx,double vy,double vz,SpriteSet sprites,boolean smoke){
        super(l,x,y,z);this.sprites=sprites;this.smoke=smoke;
        lifetime=smoke?48:25;quadSize=smoke?.5f:.85f;gravity=smoke?-.015f:0;
        hasPhysics=false;xd=vx;yd=vy;zd=vz;friction=.93f;setSpriteFromAge(sprites);
    }
    @Override public void tick(){super.tick();if(!removed){quadSize+=smoke?.016f:.014f;alpha=Math.min(1,(lifetime-age)/10f);setSpriteFromAge(sprites);}}
    @Override public ParticleRenderType getRenderType(){return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
    @Override public int getLightColor(float partial){return smoke?super.getLightColor(partial):15728880;}
}
