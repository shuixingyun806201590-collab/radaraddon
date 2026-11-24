package com.verr1.taov.mixin.track;

import com.verr1.taov.mixinduck.ITrackableEntityDuck;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin({Entity.class})
public class MixinProjectile implements ITrackableEntityDuck {
   @Unique
   List<Long> taovmod$sourceCluster = new ArrayList<>();

   @Override
   public List<Long> taovmod$sources() {
      return this.taovmod$sourceCluster;
   }
}
