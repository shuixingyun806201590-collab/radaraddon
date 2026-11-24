package com.verr1.taov.foundation.ai.context.air;

import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity;
import com.verr1.taov.util.VariableTicker;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import rbasamoyai.createbigcannons.effects.particles.plumes.DropMortarPlumeParticleData;
import rbasamoyai.createbigcannons.effects.particles.smoke.ShellExplosionSmokeParticleData;

public class AirCrashEffect {
   private final AIFlightBlockEntity delegate;
   private boolean startCrash = false;
   private final Vector3d crashTargetAngularVelocity = new Vector3d(1.0, -4.0, 5.0);
   private final VariableTicker particleWorker0 = new VariableTicker(this::doParticles0);
   private final VariableTicker particleWorker1 = new VariableTicker(this::doParticles1);

   public AirCrashEffect(AIFlightBlockEntity delegate) {
      this.delegate = delegate;
   }

   public void startCrash() {
      this.startCrash = true;
   }

   public Vector3dc crashTargetAngularVelocity() {
      return this.crashTargetAngularVelocity;
   }

   public boolean crashed() {
      return this.startCrash;
   }

   public void unsetCrash() {
      this.startCrash = false;
   }

   public void setCrash(boolean crash) {
      this.startCrash = crash;
   }

   public Vector3dc clientPosition() {
      Vector3dc p = this.delegate.positionModel();
      Ship ship = this.delegate.getShipOn();
      return (Vector3dc)(ship == null ? p : ship.getTransform().getShipToWorld().transformPosition(p, new Vector3d()));
   }

   public Vector3dc clientVelocity() {
      Vector3dc v = new Vector3d();
      Ship ship = this.delegate.getShipOn();
      return (Vector3dc)(ship == null ? v : ship.getTransform().getShipToWorld().transformDirection(v, new Vector3d()));
   }

   public Vector3dc clientLeft() {
      Vector3dc p = this.delegate.leftLocal();
      Ship ship = this.delegate.getShipOn();
      return (Vector3dc)(ship == null ? p : ship.getTransform().getShipToWorld().transformDirection(p, new Vector3d()));
   }

   public Vector3dc position() {
      return this.delegate.position();
   }

   public void doParticles0(VariableTicker.TickCallback callback) {
      Level level = this.delegate.m_58904_();
      if (level != null) {
         Vector3dc p = this.clientPosition().fma(5.0, this.clientLeft(), new Vector3d());
         Vector3dc v = this.clientVelocity().mul(0.025, new Vector3d());
         ParticleOptions particle = new DropMortarPlumeParticleData(1.0F);
         level.m_7107_(particle, p.x(), p.y(), p.z(), v.x(), v.y(), v.z());
         callback.setCooldownTicks(1);
      }
   }

   public void doParticles1(VariableTicker.TickCallback callback) {
      Level level = this.delegate.m_58904_();
      if (level != null) {
         Vector3dc p = this.clientPosition();
         Vector3dc v = this.clientVelocity().mul(0.025, new Vector3d());
         ParticleOptions particle = new ShellExplosionSmokeParticleData(120, 20.0F);
         level.m_7107_(particle, p.x(), p.y(), p.z(), v.x(), v.y(), v.z());
         callback.setCooldownTicks(15);
      }
   }

   public void tickClient() {
      if (this.crashed()) {
         this.particleWorker0.tick();
         this.particleWorker1.tick();
      }
   }
}
