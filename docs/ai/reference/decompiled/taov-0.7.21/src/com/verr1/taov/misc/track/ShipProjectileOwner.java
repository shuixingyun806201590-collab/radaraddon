package com.verr1.taov.misc.track;

import com.verr1.taov.index.TaovEntities;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

public class ShipProjectileOwner extends Entity {
   private final long id;
   public static final Map<Long, ShipProjectileOwner> TRACKED_OWNERS = new HashMap<>();

   public static ShipProjectileOwner computeIfAbsent(long id, Level level) {
      return TRACKED_OWNERS.computeIfAbsent(id, $ -> new ShipProjectileOwner((EntityType<?>)TaovEntities.PROJECTILE_TRACK.get(), level, id));
   }

   public ShipProjectileOwner(EntityType<?> p_19870_, Level p_19871_) {
      super(p_19870_, p_19871_);
      this.id = -1L;
   }

   protected ShipProjectileOwner(EntityType<?> p_19870_, Level p_19871_, long id) {
      super(p_19870_, p_19871_);
      this.id = id;
   }

   public long id() {
      return this.id;
   }

   protected void m_8097_() {
   }

   protected void m_7378_(CompoundTag p_20052_) {
   }

   protected void m_7380_(CompoundTag p_20139_) {
   }
}
