package com.verr1.taov.foundation.ai.naval;

import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.unstable.ai.core.Address;
import org.joml.Vector3d;

public class NavalAddresses {
   public static final Address<Vector3d> DRIVE = new Address<>("naval.drive", Vector3d.class);
   public static final Address<Double> COOL_DOWN = new Address<>("naval.next_cooldown", Double.class);
   public static final Address<Double> SPEED = new Address<>("naval.speed", Double.class);
   public static final Address<Boolean> REVERSE = new Address<>("naval.reverse", Boolean.class);
   public static final Address<Double> RUDDER_BIAS = new Address<>("naval.rudder_bias", Double.class);
   public static final Address<Vector3d> AIM_REL = new Address<>("naval.aim_rel", Vector3d.class);
   public static final Address<Vector3d> AIM = new Address<>("naval.aim_yaw", Vector3d.class);
   public static final Address<Vector3d> CLS = new Address<>("naval.cls", Vector3d.class);
   public static final Address<AITargetingTypes> TARGETING = new Address<>("naval.targeting", AITargetingTypes.class);
   public static final Address<Vector3d> PATROL_CENTER = new Address<>("naval.patrol_center", Vector3d.class);
   public static final Address<Integer> FOLLOW_SLOT = new Address<>("naval.follow_slot", Integer.class);
}
