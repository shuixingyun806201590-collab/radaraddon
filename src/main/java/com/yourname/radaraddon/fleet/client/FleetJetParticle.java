package com.yourname.radaraddon.fleet.client;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
/** Short-lived moving plume. Retains the supplied carrier + side jet velocity exactly. */
public final class FleetJetParticle extends TextureSheetParticle {
 private final boolean flame;
 public FleetJetParticle(ClientLevel level,double x,double y,double z,double vx,double vy,double vz,SpriteSet sprites,boolean flame){
  super(level,x,y,z);this.flame=flame;
  xd=vx;yd=vy;zd=vz;friction=1;gravity=0;hasPhysics=false;
  lifetime=flame?5:10;quadSize=flame?.30f:.50f;
  pickSprite(sprites);setColor(flame?1:.9f,flame?.8f:.9f,flame?.4f:.9f);
 }
 @Override public int getLightColor(float pt){return flame?15728880:super.getLightColor(pt);}
 @Override public void tick(){super.tick();quadSize*=1.055f;alpha=Math.max(0,1-age/(float)lifetime);}
 @Override public ParticleRenderType getRenderType(){return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
}
