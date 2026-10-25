package com.verr1.taov.blocks.ai_air;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class GroupedArsenal implements IAIWeapon {
   public static String UNAVAILABLE_PROPERTY = "no_weapon_present";
   private final Map<WorldBlockPos, IAIWeapon> child = new HashMap<>();
   private MetricPolicy metricPolicy = MetricPolicy.ANY;
   private TriggerPolicy triggerPolicy = TriggerPolicy.ALL;
   private final Vector3d tossOffsetInShip = new Vector3d();
   private final Vector3d positionInShip = new Vector3d();

   public void add(WorldBlockPos key, IAIWeapon weapon) {
      if (weapon != this.child.get(key)) {
         this.child.put(key, weapon);
      }
   }

   public void updateCachedMatrics() {
   }

   public void updateAverage() {
      this.tossOffsetInShip.set(this.averageVector3d(IAIWeapon::tossOffsetInShip));
   }

   @NotNull
   @Override
   public Object property() {
      if (this.child.isEmpty()) {
         return UNAVAILABLE_PROPERTY;
      } else {
         IAIWeapon any = this.child.values().iterator().next();
         return any.property();
      }
   }

   @Override
   public void fireAt(Vector3dc directionInShip) {
      if (this.triggerPolicy == TriggerPolicy.ALL) {
         for (IAIWeapon weapon : this.child.values()) {
            weapon.fireAt(directionInShip);
         }
      } else if (this.triggerPolicy == TriggerPolicy.SEQUENCE) {
         Iterator var4 = this.child.values().iterator();
         if (var4.hasNext()) {
            IAIWeapon weapon = (IAIWeapon)var4.next();
            weapon.fireAt(directionInShip);
         }
      }
   }

   @Override
   public Vector3d tossOffsetInShip() {
      return new Vector3d(this.tossOffsetInShip);
   }

   public Vector3d averageVector3d(Function<IAIWeapon, Vector3dc> toVec3) {
      return this.child.values().stream().map(toVec3).reduce(new Vector3d(), (a, b) -> a.add(b, a), (a, b) -> a.add(b, a)).div((double)this.child.size());
   }

   @Override
   public Vector3d positionInShip() {
      return null;
   }

   @Override
   public Vector3d basePositionShip() {
      return null;
   }

   @Override
   public Vector3d baseVelocity() {
      return null;
   }

   @Override
   public Vector3d baseOmega() {
      return null;
   }

   @Override
   public Matrix4dc s2wTransform() {
      return null;
   }

   @Override
   public Vector3d headingInShip() {
      return null;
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
}
