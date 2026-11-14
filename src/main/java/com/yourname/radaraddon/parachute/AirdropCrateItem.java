package com.yourname.radaraddon.parachute;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * PC-2 / PC-3 airdrop crate (空投物资箱): a chest or barrel - or, under the heavy cluster of three canopies, a double
 * chest - packed with its contents (CargoChuteItem packs it; {@link AirdropPayload}). Right-click into the air - from a
 * helicopter's door - throws it out: it falls, the static line pulls the canopy (or the three), it comes down and stands
 * there as the chest again (AirdropCrateEntity). Right-click on a block puts it back down there unthrown (a crate packed
 * by mistake). One to a stack. Top-level class.
 */
public class AirdropCrateItem extends Item {

	/** Thrown out ahead at this speed (blocks a tick), a little up. */
	static final double THROW = 0.45;

	public AirdropCrateItem() {
		super(new Item.Properties().stacksTo(1));
	}

	/** A crate holding {@code payload}. */
	public static ItemStack of(AirdropPayload payload) {
		ItemStack stack = new ItemStack(ParachuteRegistry.AIRDROP_CRATE.get());
		payload.write(stack.getOrCreateTag());
		return stack;
	}

	public static AirdropPayload payload(ItemStack stack) {
		CompoundTag tag = stack.getTag();
		return AirdropPayload.read(tag != null ? tag : new CompoundTag(), BuiltInRegistries.BLOCK.asLookup());
	}

	/** The canopies' colour (the item's tint). */
	public static int color(ItemStack stack) {
		CompoundTag tag = stack.getTag();
		return tag != null && tag.contains("Color") ? tag.getInt("Color") : AirdropCrateEntity.DEFAULT_COLOR;
	}

	/** Into the air: thrown out where the player looks (server spawns the falling crate). */
	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		Vec3 look = player.getLookAngle();
		Vec3 at = player.getEyePosition().add(look.scale(1.2)).subtract(0.0, 0.49, 0.0);
		if (!level.noCollision(ParachuteRegistry.AIRDROP.get().getDimensions().makeBoundingBox(at))) {
			return InteractionResultHolder.fail(stack);
		}
		if (!level.isClientSide()) {
			AirdropCrateEntity crate = new AirdropCrateEntity(ParachuteRegistry.AIRDROP.get(), level);
			crate.carry(payload(stack));
			crate.moveTo(at.x, at.y, at.z, player.getYRot(), 0.0F);
			crate.setDeltaMovement(new Vec3(look.x * THROW, Math.max(0.0, look.y) * THROW + 0.05, look.z * THROW));
			level.addFreshEntity(crate);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0F, 0.6F);
			if (!player.getAbilities().instabuild) {
				stack.shrink(1);
			}
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
	}

	/** On a block: put the chest (both halves of a double one) back down there, contents and all. */
	@Override
	public InteractionResult useOn(UseOnContext ctx) {
		Level level = ctx.getLevel();
		Player player = ctx.getPlayer();
		BlockPos pos = ctx.getClickedPos().relative(ctx.getClickedFace());
		AirdropPayload payload = payload(ctx.getItemInHand());
		if (!payload.fits(level, pos, p -> player == null || player.mayUseItemAt(p, ctx.getClickedFace(), ctx.getItemInHand()))) {
			return InteractionResult.FAIL;
		}
		if (!level.isClientSide()) {
			payload.place(level, pos);
			level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
			ctx.getItemInHand().shrink(1);
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
		AirdropPayload p = payload(stack);
		tip.add(Component.translatable(p.pair() ? "item.radaraddon.airdrop_crate.holds_pair" : "item.radaraddon.airdrop_crate.holds",
				p.state.getBlock().getName()).withStyle(ChatFormatting.GRAY));
		if (p.canopies > 1) {
			tip.add(Component.translatable("item.radaraddon.airdrop_crate.cluster").withStyle(ChatFormatting.GRAY));
		}
		tip.add(Component.translatable("item.radaraddon.airdrop_crate.tip1").withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("item.radaraddon.airdrop_crate.tip2").withStyle(ChatFormatting.GRAY));
	}
}
