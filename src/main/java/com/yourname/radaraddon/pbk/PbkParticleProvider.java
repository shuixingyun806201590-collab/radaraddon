package com.yourname.radaraddon.pbk;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
/** Top-level provider, as required by the project's client classloading boundary. */
public final class PbkParticleProvider implements ParticleProvider<SimpleParticleType> {
    private final SpriteSet sprites;private final boolean smoke;
    public PbkParticleProvider(SpriteSet sprites,boolean smoke){this.sprites=sprites;this.smoke=smoke;}
    @Override public Particle createParticle(SimpleParticleType t,ClientLevel l,double x,double y,double z,double vx,double vy,double vz){
        return new PbkParticle(l,x,y,z,vx,vy,vz,sprites,smoke);
    }
}
