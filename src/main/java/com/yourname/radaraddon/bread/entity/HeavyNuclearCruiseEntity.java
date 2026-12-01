package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.block.NuclearcruisemissilerackBlock;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.PlayMessages;

public final class HeavyNuclearCruiseEntity extends NuclearcruisemissiletansheEntity {
    public HeavyNuclearCruiseEntity(EntityType<? extends HeavyNuclearCruiseEntity> type, Level level) {
        super(type, level);
    }

    public HeavyNuclearCruiseEntity(PlayMessages.SpawnEntity packet, Level level) {
        this(MianbaosModernwarfareModEntities.HEAVY_NUCLEAR_CRUISE.get(), level);
    }

    public static NuclearcruisemissiletansheEntity fromRack(BlockState state, Level level) {
        if (state.hasProperty(NuclearcruisemissilerackBlock.HEAVY) && state.getValue(NuclearcruisemissilerackBlock.HEAVY))
            return new HeavyNuclearCruiseEntity(MianbaosModernwarfareModEntities.HEAVY_NUCLEAR_CRUISE.get(), level);
        return new NuclearcruisemissiletansheEntity(MianbaosModernwarfareModEntities.NUCLEARCRUISEMISSILETANSHE.get(), level);
    }

    @Override
    protected ItemStack getPickupItem() {
        return new ItemStack(MianbaosModernwarfareModItems.HEAVY_NUCLEAR_CRUISE.get());
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public ItemStack getItem() {
        return getPickupItem();
    }
}
