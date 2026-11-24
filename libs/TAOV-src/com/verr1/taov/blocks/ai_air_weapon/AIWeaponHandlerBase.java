package com.verr1.taov.blocks.ai_air_weapon;

import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

public abstract class AIWeaponHandlerBase implements IAIWeapon {
   protected final AIWeaponBlockEntity delegate;

   public AIWeaponHandlerBase(AIWeaponBlockEntity delegate) {
      this.delegate = delegate;
   }

   @Override
   public Vector3d tossOffsetInShip() {
      return this.delegate.tossOffsetInShip();
   }

   @Override
   public Vector3d positionInShip() {
      return this.delegate.positionInShip();
   }

   @Override
   public Vector3d basePositionShip() {
      return this.delegate.basePositionShip();
   }

   @Override
   public Vector3d baseVelocity() {
      return this.delegate.baseVelocity();
   }

   @Override
   public Vector3d baseOmega() {
      return this.delegate.baseOmega();
   }

   @Override
   public Matrix4dc s2wTransform() {
      return this.delegate.s2wTransform();
   }

   @Override
   public Vector3d headingInShip() {
      return this.delegate.headingInShip();
   }

   @Override
   public double muzzleVelocity() {
      return this.delegate.muzzleVelocity();
   }

   @Override
   public boolean addShipVelocity() {
      return this.delegate.addShipVelocity();
   }

   @Override
   public boolean addShipAngularVelocity() {
      return this.delegate.addShipAngularVelocity();
   }

   @Override
   public double spread() {
      return this.delegate.spread();
   }
}
