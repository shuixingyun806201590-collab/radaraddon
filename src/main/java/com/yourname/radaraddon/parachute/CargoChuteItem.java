package com.yourname.radaraddon.parachute;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;

import javax.annotation.Nullable;
import java.util.List;

/**
 * PC-2 cargo chute (物资空投伞): sneak-right-click a chest, trapped chest or barrel with it - on the ground or on a ship -
 * and that block, its contents and all, becomes an airdrop crate (AirdropCrateItem) under this chute. Only these vanilla
 * containers (single chests): their contents are read, then cleared before the block goes, so nothing drops and nothing
 * doubles. Dyeable (the cargo canopy's colour); one chute a crate. Top-level class.
 */
public class CargoChuteItem extends Item implements DyeableLeatherItem {

	public CargoChuteItem() {
		super(new Item.Properties().stacksTo(16));
	}

	/** Can this block be packed: a single chest / trapped chest, or a barrel. */
	public static boolean packable(BlockState state) {
		if (state.is(Blocks.CHEST) || state.is(Blocks.TRAPPED_CHEST)) {
			return state.getValue(ChestBlock.TYPE) == ChestType.SINGLE;
		}
		return state.is(Blocks.BARREL);
	}

	@Override
	public InteractionResult useOn(UseOnContext ctx) {
		Level level = ctx.getLevel();
		BlockPos pos = ctx.getClickedPos();
		BlockState state = level.getBlockState(pos);
		Player player = ctx.getPlayer();
		if (!packable(state) || player != null && (!player.mayUseItemAt(pos, ctx.getClickedFace(), ctx.getItemInHand()) || !level.mayInteract(player, pos))) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide()) {
			BlockEntity be = level.getBlockEntity(pos);
			CompoundTag data = be != null ? be.saveWithoutMetadata() : null;
			if (be instanceof Container c) {
				c.clearContent();                                       // the contents ride in the crate, nothing drops
			}
			BlockState packed = state;
			if (packed.hasProperty(BlockStateProperties.WATERLOGGED)) {
				packed = packed.setValue(BlockStateProperties.WATERLOGGED, false);
			}
			if (packed.hasProperty(BarrelBlock.OPEN)) {
				packed = packed.setValue(BarrelBlock.OPEN, false);
			}
			level.removeBlock(pos, false);
			ItemStack stack = ctx.getItemInHand();
			ItemStack crate = AirdropCrateItem.of(packed, data, getColor(stack));
			if (player == null || !player.getAbilities().instabuild) {
				stack.shrink(1);
			}
			if (player != null && !player.getInventory().add(crate)) {
				player.drop(crate, false);
			}
			level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.BLOCKS, 1.0F, 0.9F);
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	/** Undyed: sand, a cargo canopy's natural nylon. */
	@Override
	public int getColor(ItemStack stack) {
		CompoundTag display = stack.getTagElement("display");
		return display != null && display.contains("color", 99) ? display.getInt("color") : AirdropCrateEntity.DEFAULT_COLOR;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("item.radaraddon.cargo_chute.tip1").withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("item.radaraddon.cargo_chute.tip2").withStyle(ChatFormatting.GRAY));
	}
}
