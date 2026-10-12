package com.yourname.radaraddon.munitions.big_cannon;

import com.simibubi.create.AllShapes;
import com.simibubi.create.foundation.utility.VoxelShaper;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.InertProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;

import java.util.List;

/**
 * 炮射登陆仓方块：空手短按进入、长按/潜行设定穿甲。
 */
public class NavalLandingPodBlock extends InertProjectileBlock {

	public NavalLandingPodBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShaper makeShapes() {
		// 只占本格，给准星/描边用。SHELL（1.5×2×1.5）会伸进邻格炮管。
		return new AllShapes.Builder(net.minecraft.world.level.block.Block.box(0.0, 0.0, 0.0, 16.0, 16.0, 16.0)).forDirectional();
	}

	@Override
	public EntityType<? extends AbstractBigCannonProjectile> getAssociatedEntityType() {
		return RadarAddonMod.NAVAL_LANDING_POD_ENTITY.get();
	}

	@Override
	public Class<BigCannonProjectileBlockEntity> getBlockEntityClass() {
		return BigCannonProjectileBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends BigCannonProjectileBlockEntity> getBlockEntityType() {
		return RadarAddonMod.NAVAL_LANDING_POD_BE.get();
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return this.getBlockEntityType().create(pos, state);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!level.isClientSide()) {
			NavalLandingPodBlockEntity be = NavalLandingPodOps.podBe(level, pos);
			if (be != null) {
				be.ensureId();
				be.notifyUpdate();
			}
		}
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (!stack.isEmpty()) {
			return super.use(state, level, pos, player, hand, hit);
		}
		if (player.isShiftKeyDown()) {
			NavalLandingPodOps.cyclePenAt(level, pos, player);
			return InteractionResult.sidedSuccess(level.isClientSide());
		}
		boolean ok = NavalLandingPodOps.boardFromBlock(level, pos, player);
		return ok ? InteractionResult.sidedSuccess(level.isClientSide()) : InteractionResult.FAIL;
	}

	@Override
	public boolean hasDynamicShape() {
		return true;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		// VS 体素按 CollisionContext.empty() 烘焙；无实体 context 必须放空，否则仍是实心格。
		if (!(context instanceof EntityCollisionContext ecc) || ecc.getEntity() == null) {
			return Shapes.empty();
		}
		Entity e = ecc.getEntity();
		if (e.getVehicle() instanceof NavalLandingPodProjectile) {
			return Shapes.empty();
		}
		return super.getShape(state, level, pos, context);
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		// 实心格会把坐进去的人挤出；VS 体素也按无实体 context 烘焙。
		return Shapes.empty();
	}

	@Override
	public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	public AbstractBigCannonProjectile getProjectile(Level level, List<StructureTemplate.StructureBlockInfo> projectileBlocks) {
		try {
			AbstractBigCannonProjectile projectile = this.getAssociatedEntityType().create(level);
			if (projectile instanceof NavalLandingPodProjectile pod) {
				try {
					pod.setTracer(ProjectileBlock.getTracerFromBlocks(projectileBlocks));
				} catch (Throwable ignored) {
				}
				CompoundTag nbt = projectileBlocks != null && !projectileBlocks.isEmpty() ? projectileBlocks.get(0).nbt() : null;
				NavalLandingPodOps.applyNbt(pod, nbt);
				return pod;
			}
			if (projectile != null) {
				return projectile;
			}
		} catch (Throwable ignored) {
		}
		return super.getProjectile(level, projectileBlocks);
	}

	@Override
	public AbstractBigCannonProjectile getProjectile(Level level, ItemStack itemStack) {
		try {
			AbstractBigCannonProjectile projectile = this.getAssociatedEntityType().create(level);
			if (projectile instanceof NavalLandingPodProjectile pod) {
				try {
					pod.setTracer(ProjectileBlock.getTracerFromItemStack(itemStack));
				} catch (Throwable ignored) {
				}
				CompoundTag nbt = itemStack != null ? itemStack.getTagElement("BlockEntityTag") : null;
				NavalLandingPodOps.applyNbt(pod, nbt);
				return pod;
			}
			if (projectile != null) {
				return projectile;
			}
		} catch (Throwable ignored) {
		}
		return super.getProjectile(level, itemStack);
	}

	@Override
	public AbstractBigCannonProjectile getProjectile(Level level, BlockPos pos, BlockState state) {
		try {
			AbstractBigCannonProjectile projectile = this.getAssociatedEntityType().create(level);
			if (projectile instanceof NavalLandingPodProjectile pod) {
				try {
					pod.setTracer(ProjectileBlock.getTracerFromBlock(level, pos, state));
				} catch (Throwable ignored) {
				}
				NavalLandingPodBlockEntity be = NavalLandingPodOps.podBe(level, pos);
				if (be != null) {
					pod.setPen(be.getPen());
					pod.setPodId(be.getPodId());
				}
				return pod;
			}
			if (projectile != null) {
				return projectile;
			}
		} catch (Throwable ignored) {
		}
		return super.getProjectile(level, pos, state);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter world, List<Component> list, TooltipFlag flag) {
		list.add(Component.translatable("block.radaraddon.naval_landing_pod.description_0"));
		list.add(Component.translatable("block.radaraddon.naval_landing_pod.description_1"));
		list.add(Component.translatable("block.radaraddon.naval_landing_pod.description_2"));
		int pen = NavalLandingPodOps.penFromTag(stack != null ? stack.getTagElement("BlockEntityTag") : null);
		list.add(Component.translatable("message.radaraddon.naval_landing_pod.pen", pen));
	}
}
