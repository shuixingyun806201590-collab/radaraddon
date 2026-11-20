package com.yourname.radaraddon.bread.block;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Muzzle flash block. Ground redstone mode only. Removes itself on the next tick. */
public class LightblockBlock extends Block {
	public LightblockBlock() {
		super(Properties.of().sound(SoundType.METAL).strength(-1.0F, 3600000.0F).lightLevel(s -> 15).noCollission().noOcclusion()
				.isRedstoneConductor((s, g, p) -> false).isSuffocating((s, g, p) -> false).isViewBlocking((s, g, p) -> false));
	}

	@Override public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("block.radaraddon.lightblock.description_0"));
		tip.add(Component.translatable("block.radaraddon.lightblock.description_1"));
	}

	@Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return Shapes.empty(); }
	@Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return Shapes.empty(); }

	@Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		level.scheduleTick(pos, this, 1);
	}

	@Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		com.yourname.radaraddon.bread.procedures.Light_block_workProcedure.execute(level, pos);
	}
}
