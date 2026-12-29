package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.PlayMessages;

/** Reuse the close-range flight and impact procedures, with a distinct type for the seeker and motor. */
public final class Closemissile3tansheEntity extends Closemissile2tansheEntity {
    private final ItemStack model = new ItemStack(MianbaosModernwarfareModItems.CLOSEMISSILE_3.get());

    public Closemissile3tansheEntity(PlayMessages.SpawnEntity packet, Level level) {
        this(MianbaosModernwarfareModEntities.CLOSEMISSILE_3TANSHE.get(), level);
    }

    public Closemissile3tansheEntity(EntityType<? extends Closemissile3tansheEntity> type, Level level) {
        super(type, level);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public ItemStack getItem() {
        return model;
    }

    @Override
    protected ItemStack getPickupItem() {
        return model.copy();
    }
}
