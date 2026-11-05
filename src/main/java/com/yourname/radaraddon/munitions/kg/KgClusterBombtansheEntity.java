package com.yourname.radaraddon.munitions.kg;

import com.yourname.radaraddon.bread.entity.ClusterbombtansheEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Unguided canister: same bread airburst and delayed submunition pipeline, no GPS or new effects. */
public final class KgClusterBombtansheEntity extends ClusterbombtansheEntity {
    public KgClusterBombtansheEntity(EntityType<? extends ClusterbombtansheEntity> type, Level level) { super(type, level); }
    public KgBombType kind() { return KgBombRegistry.typeOf(getType()); }
    @Override public ItemStack getItem() { return new ItemStack(KgBombRegistry.BOMBS.get(kind()).get()); }
    @Override protected ItemStack getPickupItem() { return getItem(); }
}
