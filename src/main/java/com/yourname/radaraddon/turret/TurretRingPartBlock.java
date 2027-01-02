package com.yourname.radaraddon.turret;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Invisible companion cell of a multi-size turret ring ({@code 2x2..5x5}).
 * Provides exact per-cell hollow collision and forwards clicks, redstone, hits, and breaking to the master {@link TurretRingBlock}.
 */
public class TurretRingPartBlock extends Block implements EntityBlock {

	public TurretRingPartBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(4.0F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion().dynamicShape()
				.pushReaction(PushReaction.BLOCK));
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TurretRingPartBlockEntity(pos, state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part) {
			if (part.isRotorPart()) {
				return TurretRingSpec.cellRotorCollisionShape(part.ringSize(), part.ringFacing(),
						part.offsetXFromMaster(), part.offsetZFromMaster());
			}
			return TurretRingSpec.cellCollisionShape(part.ringSize(), part.halfHeight(), part.ringFacing(),
					part.offsetXFromMaster(), part.offsetZFromMaster());
		}
		return Shapes.empty();
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part) {
			if (part.isRotorPart()) {
				return TurretRingSpec.cellRotorOutlineShape(part.ringSize(), part.ringFacing(),
						part.offsetXFromMaster(), part.offsetZFromMaster());
			}
			return TurretRingSpec.cellOutlineShape(part.ringSize(), part.halfHeight(), part.ringFacing(),
					part.offsetXFromMaster(), part.offsetZFromMaster());
		}
		return Shapes.empty();
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part) {
			BlockPos masterPos = part.masterPos();
			BlockState masterState = level.getBlockState(masterPos);
			BlockHitResult redirected = new BlockHitResult(hit.getLocation(), hit.getDirection(), masterPos, hit.isInside());
			if (masterState.getBlock() instanceof TurretRingBlock masterBlock) {
				return masterBlock.use(masterState, level, masterPos, player, hand, redirected);
			}
			if (masterState.getBlock() instanceof TurretRotorBlock rotorBlock) {
				return rotorBlock.use(masterState, level, masterPos, player, hand, redirected);
			}
		}
		return InteractionResult.PASS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
		super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part) {
			TurretRingBlockEntity master = part.master();
			if (master != null) {
				master.onRedstoneChanged();
			}
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, net.minecraft.world.entity.projectile.Projectile projectile) {
		if (!level.isClientSide() && projectile instanceof rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile
				&& level.getBlockEntity(hit.getBlockPos()) instanceof TurretRingPartBlockEntity part) {
			TurretRingBlockEntity master = part.master();
			if (master != null) {
				master.markHit();
			}
		}
		super.onProjectileHit(level, state, hit, projectile);
	}

	@Override
	public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part) {
			TurretRingBlockEntity master = part.master();
			if (master != null) {
				master.markHit();
			}
		}
		super.onBlockExploded(state, level, pos, explosion);
	}

	@Override
	public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part) {
			BlockPos masterPos = part.masterPos();
			if (level.isLoaded(masterPos) && (level.getBlockState(masterPos).getBlock() instanceof TurretRingBlock
						|| level.getBlockState(masterPos).getBlock() instanceof TurretRotorBlock)) {
				level.destroyBlock(masterPos, !player.isCreative());
			}
		}
		super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (!state.is(newState.getBlock()) && !level.isClientSide() && !isMoving) {
			if (level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part) {
				BlockPos masterPos = part.masterPos();
				if (level.isLoaded(masterPos) && (level.getBlockState(masterPos).getBlock() instanceof TurretRingBlock
						|| level.getBlockState(masterPos).getBlock() instanceof TurretRotorBlock)) {
					level.destroyBlock(masterPos, true);
				}
			}
		}
		super.onRemove(state, level, pos, newState, isMoving);
	}

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
		if (level.getBlockEntity(pos) instanceof TurretRingPartBlockEntity part) {
			BlockPos masterPos = part.masterPos();
			BlockState masterState = level.getBlockState(masterPos);
			if (masterState.getBlock() instanceof TurretRingBlock masterBlock) {
				return new ItemStack(masterBlock);
			}
		}
		return ItemStack.EMPTY;
	}
}
