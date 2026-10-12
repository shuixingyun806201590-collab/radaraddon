package com.yourname.radaraddon.item;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** 炸弹 / JDAM 挂架：手持按住右键开引信安全时间 GUI。 */
public class BombRackItem extends BlockItem {

	public BombRackItem(Block block, Properties properties) {
		super(block, properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level.isClientSide) {
			SafeClientDispatch.run("com.yourname.radaraddon.client.ItemClientHooks",
					"openBombRackConfig", InteractionHand.class, hand);
		}
		return InteractionResultHolder.consume(stack);
	}

	@Override
	protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player,
	                                             ItemStack stack, BlockState state) {
		boolean ok = super.updateCustomBlockEntityTag(pos, level, player, stack, state);
		if (!level.isClientSide()) {
			BlockEntity be = level.getBlockEntity(pos);
			AamRackSettings.Data data = AamRackSettings.read(stack);
			if (be != null) {
				AamRackSettings.writeToBlock(be, data);
			}
			if (level instanceof net.minecraft.server.level.ServerLevel sl) {
				com.yourname.radaraddon.aam.RackTune.write(sl, pos, data);
				AamRackSettings.writeCall(sl, pos, AamRackSettings.readCall(stack));
			}
		}
		return ok;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
		AamRackSettings.Data d = AamRackSettings.read(stack);
		tip.add(Component.literal("§7按住右键：冷发射 / 引信安全时间（松开保存）"));
		tip.add(Component.literal("§8放置后空手右键挂架也可调"));
		tip.add(Component.literal(String.format("§8安全时间 %.2fs · 抛射角 %.0f°",
				d.fuseTicks() / 20.0, d.pitchDeg())));
		if (getBlock() instanceof com.yourname.radaraddon.minefield.MineDispenserRackBlock) {
			tip.add(Component.literal(String.format("§8抛洒高度 %dm AGL", d.scatterAgl())));
		}
	}
}
