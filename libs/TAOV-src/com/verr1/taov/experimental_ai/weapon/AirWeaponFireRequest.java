package com.verr1.taov.experimental_ai.weapon;

import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirWeaponFireRequest(AirWeaponId weaponId, Vector3d directionInShip, String reason) {
   public AirWeaponFireRequest(AirWeaponId weaponId, Vector3d directionInShip, String reason) {
      weaponId = weaponId == null ? new AirWeaponId("") : weaponId;
      directionInShip = directionInShip == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(directionInShip);
      reason = reason == null ? "" : reason;
      this.weaponId = weaponId;
      this.directionInShip = directionInShip;
      this.reason = reason;
   }

   public AirWeaponFireRequest(AirWeaponId weaponId, Vector3dc directionInShip, String reason) {
      this(weaponId, directionInShip == null ? null : new Vector3d(directionInShip), reason);
   }
}
