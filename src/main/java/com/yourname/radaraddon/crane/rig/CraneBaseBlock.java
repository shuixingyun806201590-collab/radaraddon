package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * RIG-1 crane base (吊机回转座, PL-013 flat crane): build a crane on its front face from blocks (luff hinge, telescopic
 * boom, boom head + hook, glue anywhere); empty-hand right click assembles it into parts, again puts it back. The shaft
 * on the back face slews it like a mechanical bearing (RIG-3). Not an OrdinanceTelBlock (the old nesting must not take it for a
 * turret). Top-level class.
 */
public class CraneBaseBlock extends DirectionalKineticBlock implements IBE<CraneBaseBlockEntity> {

	public CraneBaseBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(3.0F, 10.0F)
				.sound(SoundType.METAL)
				.noOcclusion());
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face == state.getValue(FACING).getOpposite();
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return state.getValue(FACING).getAxis();
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		// as Create's mechanical bearing: no building rights, nothing; sneaking passes (place blocks against it)
		if (!player.mayBuild()) {
			return InteractionResult.FAIL;
		}
		if (player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		if (!player.getItemInHand(hand).isEmpty()) {
			// 11-04 user: "右键没反应" - say why (a block to place or Create's wrench keep their own use, no hint)
			net.minecraft.world.item.ItemStack held = player.getItemInHand(hand);
			net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(held.getItem());
			if (hand == InteractionHand.MAIN_HAND && !level.isClientSide() && !(held.getItem() instanceof net.minecraft.world.item.BlockItem)
					&& (id == null || !id.toString().equals("create:wrench"))) {
				player.displayClientMessage(Component.translatable("message.radaraddon.crane_base.empty_hand"), true);
			}
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp) {
			// as Create's bearing (assembleNextTick): assembled / put back in the block entity's own tick
			withBlockEntityDo(level, pos, be -> be.requestToggle(sp));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public Class<CraneBaseBlockEntity> getBlockEntityClass() {
		return CraneBaseBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends CraneBaseBlockEntity> getBlockEntityType() {
		return RadarAddonMod.CRANE_BASE_BE.get();
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_base.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
