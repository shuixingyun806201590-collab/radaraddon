package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.block.CruisemissilerackBlock;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.PlayMessages;

public final class Kh101CruisemissileEntity extends CruisemissiletansheEntity {
    public static final float HE_POWER = 24.0F;

    public Kh101CruisemissileEntity(EntityType<? extends Kh101CruisemissileEntity> type, Level level) {
        super(type, level);
    }

    public Kh101CruisemissileEntity(PlayMessages.SpawnEntity packet, Level level) {
        this(MianbaosModernwarfareModEntities.KH101.get(), level);
    }

    public static CruisemissiletansheEntity fromRack(BlockState state, Level level) {
        if (state.hasProperty(CruisemissilerackBlock.KH101) && state.getValue(CruisemissilerackBlock.KH101))
            return new Kh101CruisemissileEntity(MianbaosModernwarfareModEntities.KH101.get(), level);
        return new CruisemissiletansheEntity(MianbaosModernwarfareModEntities.CRUISEMISSILETANSHE.get(), level);
    }

    @Override
    protected ItemStack getPickupItem() {
        return new ItemStack(MianbaosModernwarfareModItems.KH101.get());
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public ItemStack getItem() {
        return getPickupItem();
    }
}
