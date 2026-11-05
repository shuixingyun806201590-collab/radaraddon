package com.yourname.radaraddon.client.backpack;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** 背负电台的客户端挂钩：背上用 {@link BackpackRadioArmorModel}，物品格用 {@link BackpackRadioItemRenderer}。顶层类。 */
public final class BackpackRadioClientExtensions implements IClientItemExtensions {
    @Override
    public Model getGenericArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
        return BackpackRadioArmorModel.with(original);
    }

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        return BackpackRadioItemRenderer.instance();
    }
}
