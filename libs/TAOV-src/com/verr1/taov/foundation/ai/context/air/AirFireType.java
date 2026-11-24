package com.verr1.taov.foundation.ai.context.air;

import com.verr1.taov.foundation.ai.context.weapon.status.AutoCannonStatus;
import com.verr1.taov.foundation.ai.context.weapon.status.BombStatus;
import com.verr1.taov.foundation.ai.context.weapon.status.RocketStatus;

public class AirFireType<S> {
   public static final AirFireType<BombStatus> BOMB = new AirFireType<>();
   public static final AirFireType<AutoCannonStatus> AUTO_CANNON = new AirFireType<>();
   public static final AirFireType<RocketStatus> ROCKET = new AirFireType<>();
}
