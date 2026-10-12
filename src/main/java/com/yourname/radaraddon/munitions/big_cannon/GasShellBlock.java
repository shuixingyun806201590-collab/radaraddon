package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.SimpleShellBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonCommonShellProperties;

import java.util.List;

/**
 * CBC 毒气弹：撞击后释放面包同款毒雾，持续伤害生物并对 TAOV AI 船扣血。
 */
public class GasShellBlock extends SimpleShellBlock<GasShellProjectile> {

	public GasShellBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public EntityType<? extends GasShellProjectile> getAssociatedEntityType() {
		return RadarAddonMod.GAS_SHELL_ENTITY.get();
	}

	@Override
	public boolean isBaseFuze() {
		BigCannonCommonShellProperties props = CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
				.getPropertiesOf(this.getAssociatedEntityType());
		return props != null && props.fuze().baseFuze();
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return null;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter world, List<Component> list, TooltipFlag flag) {
		list.add(Component.translatable("block.radaraddon.gas_shell.description_0"));
		list.add(Component.translatable("block.radaraddon.gas_shell.description_1"));
	}
}
