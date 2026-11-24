package com.yourname.radaraddon.bread.rpg;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Handheld RPG tube (BREAD-B2A 3.1). One class, three items: empty / HEAT loaded / HE loaded. Left click fires on the
 * server from the vanilla swing ({@link BreadRpgFire}); so a left click must neither dig a block nor hit a mob, while
 * the swing itself is left alone so the swing packet still reaches the server.
 */
public class BreadRpgItem extends Item {
	private final BreadRpgLoad load;

	public BreadRpgItem(BreadRpgLoad load) {
		super(new Item.Properties().stacksTo(1));
		this.load = load;
	}

	public BreadRpgLoad load() {
		return load;
	}

	@Override
	public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
		return false;
	}

	@Override
	public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
		return true;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		return InteractionResultHolder.pass(player.getItemInHand(hand));
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(stack, level, list, flag);
		list.add(Component.translatable("item.radaraddon.portable_rpg_item.description_0"));
		list.add(Component.translatable("item.radaraddon.portable_rpg_item.description_1"));
	}
}
