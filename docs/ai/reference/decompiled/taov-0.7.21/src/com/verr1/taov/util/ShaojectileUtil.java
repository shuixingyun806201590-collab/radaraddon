package com.verr1.taov.util;

import com.verr1.cbcswap.converter.ConvertAll;
import com.verr1.cbcswap.projectile.AbstractCannonShaojectile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;

public class ShaojectileUtil {
   public static void convertAndFire(Projectile projectile, ServerLevel level) {
      AbstractCannonShaojectile acs = ConvertAll.dispatch(projectile, level);
      if (acs == null) {
         level.m_7967_(projectile);
      } else {
         acs.spawn();
      }
   }
}
