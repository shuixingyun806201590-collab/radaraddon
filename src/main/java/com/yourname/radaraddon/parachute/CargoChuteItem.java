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
 * PC-2 / PC-3 cargo chutes: sneak-right-click a chest, trapped chest or barrel with one - on the ground or on a ship -
 * and that block, its contents and all, becomes an airdrop crate (AirdropCrateItem). The cargo chute (物资空投伞, one
 * canopy) takes a single chest or a barrel; the heavy cargo chute (重型空投伞, a cluster of three canopies - user 11-12
 * "多做一个物资的伞 大概就是三个伞的") also takes a double chest, both halves. Only these vanilla containers: their
 * contents are read, then cleared before the blocks go, so nothing drops and nothing doubles. Dyeable (the canopies'
 * colour); one chute a crate. Top-level class.
 */
public class CargoChuteItem extends Item implements DyeableLeatherItem {

	private final boolean heavy;

	public CargoChuteItem(boolean heavy) {
		super(new Item.Properties().stacksTo(16));
		this.heavy = heavy;
	}

	/** Can this block be packed: a single chest / trapped chest or a barrel; with the heavy chute a double chest too. */
	public static boolean packable(BlockState state, boolean heavy) {
		if (state.is(Blocks.CHEST) || state.is(Blocks.TRAPPED_CHEST)) {
			return heavy || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE;
		}
		return state.is(Blocks.BARREL);
	}

	/** A packed block's state (dry, a barrel closed) and its contents, which it lets go of (cleared, nothing drops). */
	@Nullable
	static CompoundTag take(Level level, BlockPos pos) {
		BlockEntity be = level.getBlockEntity(pos);
		CompoundTag data = be != null ? be.saveWithoutMetadata() : null;
		if (be instanceof Container c) {
			c.clearContent();                                           // the contents ride in the crate, nothing drops
		}
		return data;
	}

	static BlockState packedState(BlockState state) {
		BlockState packed = state;
		if (packed.hasProperty(BlockStateProperties.WATERLOGGED)) {
			packed = packed.setValue(BlockStateProperties.WATERLOGGED, false);
		}
		if (packed.hasProperty(BarrelBlock.OPEN)) {
			packed = packed.setValue(BarrelBlock.OPEN, false);
		}
		return packed;
	}

	@Override
	public InteractionResult useOn(UseOnContext ctx) {
		Level level = ctx.getLevel();
		BlockPos pos = ctx.getClickedPos();
		BlockState state = level.getBlockState(pos);
		Player player = ctx.getPlayer();
		if (!packable(state, heavy) || player != null && !mayTake(player, level, pos, ctx)) {
			return InteractionResult.PASS;
		}
		// a double chest: its other half too, the same block, joined to this one
		BlockPos pos2 = null;
		BlockState state2 = null;
		if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			pos2 = pos.relative(ChestBlock.getConnectedDirection(state));
			state2 = level.getBlockState(pos2);
			if (!state2.is(state.getBlock()) || player != null && !mayTake(player, level, pos2, ctx)) {
				return InteractionResult.PASS;
			}
		}
		if (!level.isClientSide()) {
			CompoundTag data = take(level, pos), data2 = pos2 != null ? take(level, pos2) : null;
			if (pos2 != null) {
				level.removeBlock(pos2, false);
			}
			level.removeBlock(pos, false);
			ItemStack stack = ctx.getItemInHand();
			AirdropPayload payload = new AirdropPayload(packedState(state), data, state2 != null ? packedState(state2) : null, data2,
					pos2 != null ? pos2.getX() - pos.getX() : 0, pos2 != null ? pos2.getZ() - pos.getZ() : 0, getColor(stack),
					heavy ? RoundShape.CLUSTER : 1);
			ItemStack crate = AirdropCrateItem.of(payload);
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

	private static boolean mayTake(Player player, Level level, BlockPos pos, UseOnContext ctx) {
		return player.mayUseItemAt(pos, ctx.getClickedFace(), ctx.getItemInHand()) && level.mayInteract(player, pos);
	}

	/** Undyed: sand, a cargo canopy's natural nylon. */
	@Override
	public int getColor(ItemStack stack) {
		CompoundTag display = stack.getTagElement("display");
		return display != null && display.contains("color", 99) ? display.getInt("color") : AirdropCrateEntity.DEFAULT_COLOR;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable(getDescriptionId() + ".tip1").withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable(getDescriptionId() + ".tip2").withStyle(ChatFormatting.GRAY));
	}
}
