package com.yourname.radaraddon.parachute;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * PC-1 parachute pack (降落伞包): used in the air it pulls the canopy (ParachuteEntity.deploy) - on the ground, in water,
 * riding, flying or gliding it does nothing. Dyeable like leather (the canopy takes the colour); worn by uses.
 * Top-level class.
 */
public class ParachuteItem extends Item implements DyeableLeatherItem {

	public static final int USES = 32, COOLDOWN = 30;

	public ParachuteItem() {
		super(new Item.Properties().durability(USES));
	}

	/** Can this player pull a canopy now. */
	public static boolean canDeploy(Player p) {
		return !p.onGround() && !p.isPassenger() && !p.isInWater() && !p.isInLava() && !p.getAbilities().flying && !p.isFallFlying()
				&& !p.isSpectator();
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!canDeploy(player)) {
			return InteractionResultHolder.fail(stack);
		}
		if (!level.isClientSide()) {
			ParachuteEntity.deploy(level, player, getColor(stack));
			stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
			player.getCooldowns().addCooldown(this, COOLDOWN);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
	}

	/** Undyed: olive drab. */
	@Override
	public int getColor(ItemStack stack) {
		CompoundTag display = stack.getTagElement("display");
		return display != null && display.contains("color", 99) ? display.getInt("color") : ParachuteEntity.DEFAULT_COLOR;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("item.radaraddon.parachute.tip1").withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("item.radaraddon.parachute.tip2").withStyle(ChatFormatting.GRAY));
	}
}
