package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.bread.block.AGMmissilemixedRACKBlock;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * Insert one munition into a CBC cannon mount's assembled pylon / AA launcher,
 * or into the world rack sitting on an unassembled mount.
 */
public final class MountReload {

	private MountReload() {}

	/**
	 * @return remainder (may be the same stack if rejected); never null
	 */
	public static ItemStack insertAtMount(BlockEntity mountBe, ItemStack stack, boolean simulate) {
		try {
			if (mountBe != null && stack != null && stack.getItem() instanceof com.yourname.radaraddon.cannon.CannonSupplyItem) {
				if (stack.getCount() != 1 || mountBe.isRemoved() || !(mountBe.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return stack;
				PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mountBe);
				if (poce == null || !poce.isAlive() || poce.level() != level
						|| !(poce.getContraption() instanceof com.yourname.radaraddon.cannon.MountedAircraftCannonContraption gun)) {
					return stack;
				}
				// The arm only accounts for changes in stack count. Never commit an NBT-only remainder.
				if (!gun.insert(stack, true).isEmpty()) return stack;
				return simulate ? ItemStack.EMPTY : gun.insert(stack, false);
			}
			if (simulate && recentlyRejected(mountBe, stack)) {
				return stack;
			}
			ItemStack left = insertAtMountImpl(mountBe, stack, simulate);
			if (simulate) {
				rememberSimulation(mountBe, stack, left);
			}
			return left;
		} catch (Throwable ignored) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
	}

	/**
	 * spark OrwYZ1kC28：Create 机械臂每 tick 对炮座模拟塞弹（{@code ArmBlockEntity.searchForItem → simulateInsertion}），
	 * 每次都扫载具挂架 + 周围 10 格，约 3.7% 主线程。模拟被拒后同一炮座同一物品 {@value #MISS_TICKS} tick 内直接拒；
	 * 真塞入（非模拟）不走缓存。挂架打空后最多晚 1 秒补弹。
	 */
	static final int MISS_TICKS = 20;
	private static final java.util.Map<Level, java.util.Map<Long, MountInsertMiss>> MISSES = new java.util.WeakHashMap<>();

	static boolean recentlyRejected(@Nullable BlockEntity mountBe, @Nullable ItemStack stack) {
		if (mountBe == null || stack == null || stack.isEmpty() || mountBe.getLevel() == null || mountBe.getLevel().isClientSide()) {
			return false;
		}
		java.util.Map<Long, MountInsertMiss> m = MISSES.get(mountBe.getLevel());
		MountInsertMiss miss = m == null ? null : m.get(mountBe.getBlockPos().asLong());
		return miss != null && miss.item() == stack.getItem() && mountBe.getLevel().getGameTime() < miss.until();
	}

	static void rememberSimulation(@Nullable BlockEntity mountBe, @Nullable ItemStack stack, @Nullable ItemStack left) {
		if (mountBe == null || stack == null || stack.isEmpty() || mountBe.getLevel() == null || mountBe.getLevel().isClientSide()) {
			return;
		}
		Level level = mountBe.getLevel();
		java.util.Map<Long, MountInsertMiss> m = MISSES.computeIfAbsent(level, k -> new java.util.HashMap<>());
		long key = mountBe.getBlockPos().asLong();
		if (left != null && left.getCount() < stack.getCount()) {
			m.remove(key);
			return;
		}
		if (m.size() > 4096) {
			m.clear();
		}
		m.put(key, new MountInsertMiss(stack.getItem(), level.getGameTime() + MISS_TICKS));
	}

	private static ItemStack insertAtMountImpl(BlockEntity mountBe, ItemStack stack, boolean simulate) {
		if (mountBe == null || stack == null || stack.isEmpty()) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
		Level level = mountBe.getLevel();
		if (level == null) {
			return stack;
		}
		PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mountBe);
		if (poce != null && poce.isAlive()) {
			// ROT-2b: a giant rotary cannon on the mount takes CBCMS standard shells into its own magazine
			if (poce.getContraption() instanceof com.yourname.radaraddon.cannon.giant.MountedGiantContraption giant) {
				return giant.insertShells(poce, stack, simulate);
			}
			ItemStack near = ContraptionRackAccess.tryInsertNear(poce, mountBe.getBlockPos(), stack, simulate);
			if (near != null && near.getCount() < stack.getCount()) {
				return near;
			}
			ItemStack left = ContraptionRackAccess.tryInsert(poce, stack, simulate);
			if (left != null) {
				return left;
			}
		}
		return insertWorldAround(level, mountBe.getBlockPos(), stack, simulate);
	}

	public static ItemStack insertWorldAround(Level level, BlockPos mountPos, ItemStack stack, boolean simulate) {
		if (level == null || mountPos == null || stack == null || stack.isEmpty()) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
		BlockPos[] around = new BlockPos[]{
				mountPos.above(), mountPos.above(2),
				mountPos.relative(Direction.NORTH), mountPos.relative(Direction.SOUTH),
				mountPos.relative(Direction.EAST), mountPos.relative(Direction.WEST),
				mountPos.relative(Direction.NORTH).above(), mountPos.relative(Direction.SOUTH).above(),
				mountPos.relative(Direction.EAST).above(), mountPos.relative(Direction.WEST).above()
		};
		for (BlockPos p : around) {
			ItemStack left = insertWorldBlock(level, p, stack, simulate);
			if (left.getCount() < stack.getCount()) {
				return left;
			}
		}
		return stack;
	}

	public static ItemStack insertWorldBlock(Level level, BlockPos pos, ItemStack stack, boolean simulate) {
		if (level == null || pos == null || stack == null || stack.isEmpty()) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
		BlockState state = ExistingBlockEntities.blockState(level, pos);
		if (FarRocketOps.isAmmo(stack) && FarRocketOps.isHead(state)) {
			BlockEntity be = ExistingBlockEntities.get(level, pos);
			if (be instanceof com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity head) {
				ItemStack left = FarRocketOps.insert(head, stack, simulate);
				if (left.getCount() < stack.getCount()) {
					if (!simulate) {
						level.sendBlockUpdated(pos, state, state, 3);
					}
					return left;
				}
			}
		}
		if (CountermeasureLauncherOps.isAmmo(stack) && CountermeasureLauncherOps.isLauncher(state.getBlock())) {
			return CountermeasureLauncherOps.insertStack(level, pos, stack, simulate);
		}
		if (AaLauncherAmmo.isAaAmmo(stack) && state.getBlock() instanceof MountableAaLauncher) {
			BlockEntity be = ExistingBlockEntities.get(level, pos);
			int cap = com.yourname.radaraddon.munition.MunitionLoad.aaCap(state);
			if (be == null || AaLauncherAmmo.ammoCount(be) >= cap) {
				return stack;
			}
			if (!simulate) {
				AaLauncherAmmo.pushLoad(be, AaLauncherAmmo.variantOf(stack));
				level.sendBlockUpdated(pos, state, state, 3);
				com.yourname.radaraddon.munition.MunitionLoad.onInserted(level, pos);
			}
			return copyRemainder(stack);
		}
		if (tryMixedAgm(ExistingBlockEntities.get(level, pos), state, stack, simulate)) {
			if (!simulate) {
				level.sendBlockUpdated(pos, state, state, 3);
				com.yourname.radaraddon.munition.MunitionLoad.onInserted(level, pos);
			}
			return copyRemainder(stack);
		}
		if (RocketpodOps.tryInsertMedium(ExistingBlockEntities.get(level, pos), stack, simulate)) {
			if (!simulate) {
				level.sendBlockUpdated(pos, state, state, 3);
				com.yourname.radaraddon.munition.MunitionLoad.onInserted(level, pos);
			}
			return copyRemainder(stack);
		}
		BlockState next = RackLoadMap.nextLoaded(state, stack);
		if (next == null) {
			return stack;
		}
		if (!simulate) {
			RackStateSwap.setKeepingData(level, pos, next);
			com.yourname.radaraddon.munition.MunitionLoad.onInserted(level, pos);
		}
		return copyRemainder(stack);
	}

	public static boolean tryMixedAgm(@Nullable BlockEntity be, BlockState state, ItemStack stack, boolean simulate) {
		if (be == null || state == null || stack == null || stack.isEmpty()) {
			return false;
		}
		if (!(state.getBlock() instanceof AGMmissilemixedRACKBlock rack)) {
			return false;
		}
		int cap = rack.ammoCap();
		Item item = stack.getItem();
		CompoundTag data = be.getPersistentData();
		double m1 = data.getDouble("missile1ammo");
		double m2 = data.getDouble("missile2ammo");
		boolean type1 = item == MianbaosModernwarfareModItems.ANTITANKMISSILE_1.get()
				|| item == MianbaosModernwarfareModItems.AGMMISSILE_1.get()
				|| item == MianbaosModernwarfareModItems.AGMMISSILE_3.get();
		boolean type2 = item == MianbaosModernwarfareModItems.ANTITANKMISSILE_2.get()
				|| item == MianbaosModernwarfareModItems.AGMMISSILE_2.get()
				|| item == MianbaosModernwarfareModItems.AGMMISSILE_4.get();
		if (type1 && m2 == 0 && m1 < cap) {
			if (!simulate) {
				data.putDouble("missile1ammo", m1 + 1);
				be.setChanged();
			}
			return true;
		}
		if (type2 && m1 == 0 && m2 < cap) {
			if (!simulate) {
				data.putDouble("missile2ammo", m2 + 1);
				be.setChanged();
			}
			return true;
		}
		return false;
	}

	public static boolean tryAaBe(@Nullable BlockEntity be, ItemStack stack, boolean simulate) {
		if (be == null || !AaLauncherAmmo.isAaAmmo(stack)) {
			return false;
		}
		int cap = com.yourname.radaraddon.munition.MunitionLoad.aaCap(be.getBlockState());
		if (AaLauncherAmmo.ammoCount(be) >= cap) {
			return false;
		}
		if (!simulate) {
			AaLauncherAmmo.pushLoad(be, AaLauncherAmmo.variantOf(stack));
		}
		return true;
	}

	private static ItemStack copyRemainder(ItemStack stack) {
		ItemStack left = stack.copy();
		left.shrink(1);
		return left.isEmpty() ? ItemStack.EMPTY : left;
	}
}
