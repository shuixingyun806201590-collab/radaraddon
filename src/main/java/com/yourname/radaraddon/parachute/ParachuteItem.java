package com.yourname.radaraddon.parachute;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * PC-1 / PC-2 canopy packs: the paraglider (滑翔伞, kind GLIDER) and the round parachute (降落伞包, kind ROUND). Used in
 * the air it pulls the canopy (ParachuteEntity.deploy) - on the ground, in water, riding, flying or gliding it does
 * nothing. Dyeable like leather (the canopy takes the colour); worn by uses. Top-level class.
 */
public class ParachuteItem extends Item implements DyeableLeatherItem {

	public static final int USES = 32, COOLDOWN = 30;

	private final byte kind;

	public ParachuteItem(byte kind) {
		super(new Item.Properties().durability(USES));
		this.kind = kind;
	}

	public byte kind() {
		return kind;
	}

	/** Can this player pull a canopy now. */
	public static boolean canDeploy(Player p) {
		return !p.onGround() && !p.isPassenger() && !p.isInWater() && !p.isInLava() && !p.getAbilities().flying && !p.isFallFlying()
				&& !p.isSpectator();
	}

	/** PC-7: can this jumper - a player as above, an NPC (no abilities) - pull a canopy now. */
	public static boolean canDeploy(LivingEntity e) {
		if (e instanceof Player player) {
			return canDeploy(player);
		}
		return !e.onGround() && !e.isPassenger() && !e.isInWater() && !e.isInLava() && !e.isFallFlying() && !e.isSpectator();
	}

	/**
	 * PC-6 (user 11-14 "穿在胸甲栏"): the round pack (the T-5) is worn in the chest slot - shift-click, a dispenser's
	 * armour slot rules, and {@link #use} on the ground; T5PackLayer draws it on the jumper. The paraglider is not worn.
	 */
	@Nullable
	@Override
	public EquipmentSlot getEquipmentSlot(ItemStack stack) {
		return kind == ParachuteEntity.ROUND ? EquipmentSlot.CHEST : null;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (kind == ParachuteEntity.ROUND && player.onGround() && !player.isPassenger()) {
			return wear(level, player, stack);
		}
		if (!canDeploy(player)) {
			return InteractionResultHolder.fail(stack);
		}
		if (!level.isClientSide()) {
			ParachuteEntity.deploy(level, player, getColor(stack), kind);
			stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
			player.getCooldowns().addCooldown(this, COOLDOWN);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
	}

	/** PC-6: on the ground the round pack goes on in the chest slot (vanilla's swap: not over a binding curse, not the same). */
	static InteractionResultHolder<ItemStack> wear(Level level, Player player, ItemStack stack) {
		ItemStack worn = player.getItemBySlot(EquipmentSlot.CHEST);
		if (EnchantmentHelper.hasBindingCurse(worn) || ItemStack.matches(stack, worn)) {
			return InteractionResultHolder.fail(stack);
		}
		if (!level.isClientSide()) {
			player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
		ItemStack back = worn.isEmpty() ? stack : worn.copyAndClear();
		player.setItemSlot(EquipmentSlot.CHEST, stack.copyAndClear());
		return InteractionResultHolder.sidedSuccess(back, level.isClientSide());
	}

	/** Undyed: olive drab. */
	@Override
	public int getColor(ItemStack stack) {
		CompoundTag display = stack.getTagElement("display");
		return display != null && display.contains("color", 99) ? display.getInt("color") : ParachuteEntity.DEFAULT_COLOR;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable(getDescriptionId() + ".tip1").withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable(getDescriptionId() + ".tip2").withStyle(ChatFormatting.GRAY));
		if (kind == ParachuteEntity.ROUND) {
			tip.add(Component.translatable(getDescriptionId() + ".tip3").withStyle(ChatFormatting.GRAY));
		}
	}
}
