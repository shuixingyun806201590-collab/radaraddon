package com.yourname.radaraddon.bread.item;

import com.yourname.radaraddon.bread.cannon.ManpadsLauncherOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * 单兵防空导弹发射器。NBT：{@code aimming} / {@code jamed} / {@code lowspeed} / {@code highspeed}。
 */
public class PortableantiairmissilelauncherItem extends Item {
	public PortableantiairmissilelauncherItem() {
		super(new Item.Properties().stacksTo(1).durability(1).rarity(Rarity.COMMON));
	}

	@Override
	public float getDestroySpeed(ItemStack stack, BlockState state) {
		return 0f;
	}

	@Override
	public int getUseDuration(ItemStack stack) {
		return 72000;
	}

	@Override
	public UseAnim getUseAnimation(ItemStack stack) {
		return UseAnim.BOW;
	}

	@Override
	public void appendHoverText(ItemStack itemstack, Level level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(itemstack, level, list, flag);
		list.add(Component.translatable("item.radaraddon.portableantiairmissilelauncher.description_0"));
		list.add(Component.translatable("item.radaraddon.portableantiairmissilelauncher.description_1"));
		list.add(Component.translatable("item.radaraddon.portableantiairmissilelauncher.description_2"));
		list.add(Component.translatable("item.radaraddon.portableantiairmissilelauncher.description_3"));
		list.add(Component.translatable("item.radaraddon.portableantiairmissilelauncher.description_4"));
		list.add(Component.translatable("item.radaraddon.portableantiairmissilelauncher.description_5"));
		list.add(Component.translatable("item.radaraddon.portableantiairmissilelauncher.description_6"));
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level world, Player entity, InteractionHand hand) {
		ItemStack stack = entity.getItemInHand(hand);
		if (ManpadsLauncherOps.isSpent(stack)) {
			if (!world.isClientSide) {
				entity.displayClientMessage(Component.literal("§e发射器已空，用防空导弹合成装填"), true);
			}
			return InteractionResultHolder.fail(stack);
		}
		ManpadsLauncherOps.beginAim(entity, stack);
		entity.startUsingItem(hand);
		return InteractionResultHolder.consume(stack);
	}

	@Override
	public void onUseTick(Level level, LivingEntity living, ItemStack stack, int remaining) {
		if (living instanceof Player player) {
			ManpadsLauncherOps.tickAim(level, player, stack);
		}
	}

	@Override
	public void releaseUsing(ItemStack stack, Level level, LivingEntity living, int timeLeft) {
		if (living instanceof Player player) {
			ManpadsLauncherOps.endAim(player, stack);
		}
	}

	@Override
	public void inventoryTick(ItemStack itemstack, Level world, Entity entity, int slot, boolean selected) {
		super.inventoryTick(itemstack, world, entity, slot, selected);
		ManpadsLauncherOps.ensureNbt(itemstack);
		if (!selected || !(entity instanceof Player player)) {
			return;
		}
		if (player.isUsingItem() && ManpadsLauncherOps.isLauncher(player.getUseItem())) {
			return;
		}
		if (itemstack.getOrCreateTag().getBoolean(ManpadsLauncherOps.NBT_AIMMING)) {
			ManpadsLauncherOps.tickAim(world, player, itemstack);
		}
	}
}
