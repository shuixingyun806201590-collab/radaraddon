package com.verr1.taov.foundation.ai.context.weapon;

import com.verr1.taov.foundation.debug.TaovDebugUtils;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public interface IAIWeapon {
   IAIWeapon UNAVAILABLE = new IAIWeapon() {
      @NotNull
      @Override
      public Object property() {
         return "null";
      }

      @Override
      public void fireAt(Vector3dc directionInShip) {
      }

      @Override
      public Vector3d tossOffsetInShip() {
         return new Vector3d();
      }

      @Override
      public Vector3d positionInShip() {
         return new Vector3d();
      }

      @Override
      public Vector3d basePositionShip() {
         return new Vector3d();
      }

      @Override
      public Vector3d baseVelocity() {
         return new Vector3d();
      }

      @Override
      public Vector3d baseOmega() {
         return new Vector3d();
      }

      @Override
      public Matrix4dc s2wTransform() {
         return new Matrix4d();
      }

      @Override
      public Vector3d headingInShip() {
         return new Vector3d();
      }

      @Override
      public double muzzleVelocity() {
         return 0.0;
      }

      @Override
      public double spread() {
         return 0.0;
      }

      @Override
      public boolean addShipVelocity() {
         return false;
      }

      @Override
      public boolean addShipAngularVelocity() {
         return false;
      }

      @Override
      public boolean available() {
         return false;
      }
   };

   @NotNull
   Object property();

   default <T> T property(Class<T> cls) {
      Object prop = this.property();
      if (cls.isInstance(prop)) {
         return cls.cast(prop);
      } else {
         TaovDebugUtils.LOGGER.info("Fail To cast weapon property: expected {}, got {}", cls.getName(), prop.getClass().getName());
         TaovDebugUtils.LOGGER.info("cls loader: {}, prop loader: {}", cls.getClassLoader(), prop.getClass().getClassLoader());
         return null;
      }
   }

   void fireAt(Vector3dc var1);

   default void fire() {
      this.fireAt(this.headingInShip());
   }

   Vector3d tossOffsetInShip();

   Vector3d positionInShip();

   default Vector3dc position() {
      return this.s2wTransform().transformPosition(this.positionInShip());
   }

   Vector3d basePositionShip();

   default Vector3d basePosition() {
      return this.s2wTransform().transformPosition(this.basePositionShip());
   }

   Vector3d baseVelocity();

   Vector3d baseOmega();

   Matrix4dc s2wTransform();

   default Matrix4dc w2sTransform() {
      return this.s2wTransform().invert(new Matrix4d());
   }

   Vector3d headingInShip();

   default Vector3d heading() {
      return this.s2wTransform().transformDirection(this.headingInShip());
   }

   double muzzleVelocity();

   double spread();

   boolean addShipVelocity();

   boolean addShipAngularVelocity();

   default Vector3d offsetInShip() {
      return this.positionInShip().sub(this.basePositionShip()).add(this.tossOffsetInShip());
   }

   default Vector3d tossVelocity(Vector3dc dir_sc) {
      Vector3dc v_muzzle_sc = dir_sc.normalize(new Vector3d()).mul(this.muzzleVelocity());
      Matrix4dc s2w = this.s2wTransform();
      Vector3d v_wc = s2w.transformDirection(v_muzzle_sc, new Vector3d());
      if (this.addShipAngularVelocity()) {
         Vector3dc r_wc = s2w.transformDirection(this.positionInShip().sub(this.basePositionShip()).add(this.tossOffsetInShip()));
         Vector3dc wv_wc = this.baseOmega().cross(r_wc);
         v_wc.add(wv_wc);
      }

      if (this.addShipVelocity()) {
         Vector3dc vv_wc = this.baseVelocity();
         v_wc.add(vv_wc);
      }

      return v_wc;
   }

   default Vector3d tossVelocity() {
      return this.tossVelocity(this.tossVelocityShip());
   }

   default Vector3d tossVelocityShip() {
      return this.headingInShip();
   }

   default Vector3d tossPosition() {
      return this.s2wTransform().transformPosition(this.tossPositionShip());
   }

   default Vector3d tossPositionShip() {
      return this.positionInShip().add(this.tossOffsetInShip(), new Vector3d());
   }

   default double weight() {
      return 1.0;
   }

   default boolean available() {
      return true;
   }

   default int sequence() {
      return 1;
   }
}
