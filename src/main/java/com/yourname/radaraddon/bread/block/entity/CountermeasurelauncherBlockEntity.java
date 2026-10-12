package com.yourname.radaraddon.bread.block.entity;

import com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.SidedInvWrapper;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

public class CountermeasurelauncherBlockEntity extends RandomizableContainerBlockEntity implements WorldlyContainer {
	private static final java.util.Map<Integer, Set<BlockPos>> INDEX = new ConcurrentHashMap<>();
	private NonNullList<ItemStack> stacks = NonNullList.withSize(9, ItemStack.EMPTY);
	private final LazyOptional<? extends IItemHandler>[] handlers = SidedInvWrapper.create(this, Direction.values());
	private int ammo;
	private long lastFireTick = Long.MIN_VALUE / 4;
	private long reloadLockUntil = 0L;

	public CountermeasurelauncherBlockEntity(BlockPos position, BlockState state) {
		super(MianbaosModernwarfareModBlockEntities.COUNTERMEASURELAUNCHER.get(), position, state);
	}

	public int getAmmo() {
		return ammo;
	}

	public void setAmmo(int value) {
		int n = Math.max(0, Math.min(CountermeasureLauncherOps.MAX_AMMO, value));
		if (this.ammo != n) {
			this.ammo = n;
			getPersistentData().putDouble("ammo", n);
			setChanged();
		}
	}

	public long getLastFireTick() {
		return lastFireTick;
	}

	public void setLastFireTick(long tick) {
		this.lastFireTick = tick;
		setChanged();
	}

	public long getReloadLockUntil() {
		return reloadLockUntil;
	}

	public void setReloadLockUntil(long tick) {
		this.reloadLockUntil = tick;
		setChanged();
	}

	public boolean isReloadLocked() {
		Level l = getLevel();
		if (l == null) {
			return false;
		}
		return l.getGameTime() < reloadLockUntil;
	}

	/** 抛洒时打断漏斗/机械臂刚塞进格子、还没转成发数的弹药（掉回世界）。 */
	public void abortPendingLoad() {
		Level world = getLevel();
		boolean changed = false;
		for (int i = 0; i < stacks.size(); i++) {
			ItemStack st = stacks.get(i);
			if (st.isEmpty() || !CountermeasureLauncherOps.isAmmo(st)) {
				continue;
			}
			if (world != null && !world.isClientSide) {
				net.minecraft.world.Containers.dropItemStack(
						world,
						worldPosition.getX() + 0.5,
						worldPosition.getY() + 0.5,
						worldPosition.getZ() + 0.5,
						st.copy());
			}
			stacks.set(i, ItemStack.EMPTY);
			changed = true;
		}
		if (changed) {
			setChanged();
		}
	}

	public int analogSignal() {
		if (ammo <= 0) {
			return 0;
		}
		return 1 + (ammo * 14) / CountermeasureLauncherOps.MAX_AMMO;
	}

	/** 漏斗塞进来的弹药转成 NBT 发数。装填冷却中不转。 */
	public void absorbHopperAmmo() {
		if (isReloadLocked()) {
			return;
		}
		boolean changed = false;
		for (int i = 0; i < stacks.size() && ammo < CountermeasureLauncherOps.MAX_AMMO; i++) {
			ItemStack st = stacks.get(i);
			if (!CountermeasureLauncherOps.isAmmo(st)) {
				continue;
			}
			int room = CountermeasureLauncherOps.MAX_AMMO - ammo;
			int take = Math.min(room, st.getCount());
			if (take <= 0) {
				continue;
			}
			st.shrink(take);
			ammo += take;
			changed = true;
		}
		if (changed) {
			getPersistentData().putDouble("ammo", ammo);
			setChanged();
		}
	}

	public void dropStoredAmmo(net.minecraft.world.level.Level world, BlockPos pos) {
		absorbHopperAmmo();
		int leftover = ammo;
		ammo = 0;
		getPersistentData().putDouble("ammo", 0);
		if (world == null || leftover <= 0) {
			return;
		}
		var ammoItem = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
				new net.minecraft.resources.ResourceLocation("radaraddon", "countermeasureammo"));
		if (ammoItem == null) {
			return;
		}
		ItemStack pack = new ItemStack(ammoItem, leftover);
		net.minecraft.world.Containers.dropItemStack(world, pos.getX(), pos.getY(), pos.getZ(), pack);
	}

	@Override
	public void load(CompoundTag compound) {
		super.load(compound);
		if (!this.tryLoadLootTable(compound)) {
			this.stacks = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
		}
		ContainerHelper.loadAllItems(compound, this.stacks);
		if (compound.contains("Ammo")) {
			this.ammo = compound.getInt("Ammo");
		} else if (getPersistentData().contains("ammo")) {
			this.ammo = (int) getPersistentData().getDouble("ammo");
		}
		this.ammo = Math.max(0, Math.min(CountermeasureLauncherOps.MAX_AMMO, this.ammo));
		if (compound.contains("LastFireTick")) {
			this.lastFireTick = compound.getLong("LastFireTick");
		}
		if (compound.contains("ReloadLockUntil")) {
			this.reloadLockUntil = compound.getLong("ReloadLockUntil");
		}
	}

	@Override
	public void saveAdditional(CompoundTag compound) {
		super.saveAdditional(compound);
		if (!this.trySaveLootTable(compound)) {
			ContainerHelper.saveAllItems(compound, this.stacks);
		}
		compound.putInt("Ammo", ammo);
		compound.putLong("LastFireTick", lastFireTick);
		compound.putLong("ReloadLockUntil", reloadLockUntil);
		getPersistentData().putDouble("ammo", ammo);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag() {
		return this.saveWithFullMetadata();
	}

	@Override
	public int getContainerSize() {
		return stacks.size();
	}

	@Override
	public boolean isEmpty() {
		for (ItemStack itemstack : this.stacks) {
			if (!itemstack.isEmpty()) {
				return false;
			}
		}
		return ammo <= 0;
	}

	@Override
	public Component getDefaultName() {
		return Component.translatable("block.radaraddon.countermeasurelauncher");
	}

	@Override
	public int getMaxStackSize() {
		return 64;
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inventory) {
		return ChestMenu.threeRows(id, inventory);
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.radaraddon.countermeasurelauncher");
	}

	@Override
	protected NonNullList<ItemStack> getItems() {
		return this.stacks;
	}

	@Override
	protected void setItems(NonNullList<ItemStack> stacks) {
		this.stacks = stacks;
	}

	@Override
	public boolean canPlaceItem(int index, ItemStack stack) {
		return CountermeasureLauncherOps.isAmmo(stack)
				&& ammo < CountermeasureLauncherOps.MAX_AMMO
				&& !isReloadLocked();
	}

	@Override
	public int[] getSlotsForFace(Direction side) {
		return IntStream.range(0, this.getContainerSize()).toArray();
	}

	@Override
	public boolean canPlaceItemThroughFace(int index, ItemStack itemstack, @Nullable Direction direction) {
		return this.canPlaceItem(index, itemstack);
	}

	@Override
	public boolean canTakeItemThroughFace(int index, ItemStack itemstack, Direction direction) {
		return true;
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction facing) {
		if (!this.remove && capability == ForgeCapabilities.ITEM_HANDLER) {
			int idx = facing != null ? facing.ordinal() : Direction.DOWN.ordinal();
			return handlers[idx].cast();
		}
		return super.getCapability(capability, facing);
	}

	public static Set<BlockPos> indexed(Level level) {
		if (level == null) {
			return Collections.emptySet();
		}
		Set<BlockPos> set = INDEX.get(System.identityHashCode(level));
		return set == null ? Collections.emptySet() : set;
	}

	public static void clearLevel(Level level) {
		if (level != null) {
			INDEX.remove(System.identityHashCode(level));
		}
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (level != null && !level.isClientSide) {
			INDEX.computeIfAbsent(System.identityHashCode(level), k -> ConcurrentHashMap.newKeySet())
					.add(worldPosition.immutable());
		}
	}

	@Override
	public void setRemoved() {
		if (level != null) {
			Set<BlockPos> set = INDEX.get(System.identityHashCode(level));
			if (set != null) {
				set.remove(worldPosition);
			}
		}
		super.setRemoved();
		for (LazyOptional<? extends IItemHandler> handler : handlers) {
			handler.invalidate();
		}
	}
}
