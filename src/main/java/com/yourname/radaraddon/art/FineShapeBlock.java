package com.yourname.radaraddon.art;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * VART-1 精细伪装块（用户 11-18：“copycat 不够就自己做个类似的伪装方块，形状更细”）：外形由方块实体里的 1 px 零件决定，
 * 贴图取材质方块的。形状靠结构模板 / 蓝图写入（{@code tools/ai/vehicle_art.py}）；玩家手持完整方块右键可换材质。
 * 碰撞 / 轮廓 = 零件外包盒的并（方块状态会缓存形状，所以用 {@code dynamicShape()}）。顶层类。
 */
public class FineShapeBlock extends Block implements EntityBlock {
	public FineShapeBlock(Properties props) {
		super(props);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new FineShapeBlockEntity(RadarAddonMod.FINE_SHAPE_BE.get(), pos, state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return level.getBlockEntity(pos) instanceof FineShapeBlockEntity be ? be.shape() : Shapes.block();
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return getShape(state, level, pos, ctx);
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		ItemStack held = player.getItemInHand(hand);
		if (!(held.getItem() instanceof BlockItem bi) || bi.getBlock() == this) {
			return InteractionResult.PASS;
		}
		BlockState mat = bi.getBlock().defaultBlockState();
		if (mat.hasBlockEntity() || !mat.isCollisionShapeFullBlock(level, pos)) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof FineShapeBlockEntity be) {
			be.setMaterial(mat);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
