package com.yourname.radaraddon.munitions.kg;

import com.yourname.radaraddon.bread.entity.FireBombtansheEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Existing bread fire bomb physics, impact, sound and particles; only the tier and model differ. */
public final class KgFireBombtansheEntity extends FireBombtansheEntity {
    public KgFireBombtansheEntity(EntityType<? extends FireBombtansheEntity> type, Level level) { super(type, level); }
    public KgBombType kind() { return KgBombRegistry.typeOf(getType()); }
    @Override public ItemStack getItem() { return new ItemStack(KgBombRegistry.BOMBS.get(kind()).get()); }
    @Override protected ItemStack getPickupItem() { return getItem(); }
}
