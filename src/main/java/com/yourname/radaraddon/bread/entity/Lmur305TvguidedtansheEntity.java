package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Keep the native TV projectile, EO launch transaction and chase identity. */
public final class Lmur305TvguidedtansheEntity extends TvguidedtansheEntity {
    public Lmur305TvguidedtansheEntity(EntityType<? extends Lmur305TvguidedtansheEntity> type, Level level) {
        super(type, level);
    }

    /** A falling round must not regain steering just because gravity accelerated it. */
    public boolean stalled() {
        var data = getPersistentData();
        if (data.getBoolean("lmur_stalled")) return true;
        if (com.yourname.radaraddon.munition.MissileBurnout.engineOn(this)
                || getDeltaMovement().length() >= com.yourname.radaraddon.MissileFlightProfiles.LMUR_305.minControlSpeed())
            return false;
        data.putBoolean("lmur_stalled", true);
        return true;
    }

    @Override @OnlyIn(Dist.CLIENT)
    public ItemStack getItem() {
        return getPickupItem();
    }

    @Override
    protected ItemStack getPickupItem() {
        return new ItemStack(MianbaosModernwarfareModItems.LMUR_305.get());
    }
}
