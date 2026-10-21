package com.yourname.radaraddon.bread.block.entity;

import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.munition.MunitionLoad;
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
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.SidedInvWrapper;

import javax.annotation.Nullable;

public class MediumrocketpodBlockEntity extends RandomizableContainerBlockEntity implements WorldlyContainer {
	private NonNullList<ItemStack> stacks = NonNullList.<ItemStack>withSize(9, ItemStack.EMPTY);
	private final LazyOptional<? extends IItemHandler>[] handlers = SidedInvWrapper.create(this, Direction.values());

	public MediumrocketpodBlockEntity(BlockPos position, BlockState state) {
		super(MianbaosModernwarfareModBlockEntities.MEDIUMROCKETPOD.get(), position, state);
	}

	@Override
	public void load(CompoundTag compound) {
		super.load(compound);
		if (!this.tryLoadLootTable(compound)) {
			this.stacks = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
		}
		ContainerHelper.loadAllItems(compound, this.stacks);
		migrateChestToNbt();
	}

	private void migrateChestToNbt() {
		int extra = 0;
		for (int i = 0; i < stacks.size(); i++) {
			ItemStack st = stacks.get(i);
			if (RocketpodOps.isRocketAmmo(st)) {
				extra += st.getCount();
			}
			stacks.set(i, ItemStack.EMPTY);
		}
		if (extra <= 0) {
			return;
		}
		int n = RocketpodOps.mediumAmmo(this);
		getPersistentData().putDouble(RocketpodOps.MEDIUM_NBT,
				Math.min(RocketpodOps.MEDIUM_FULL, n + extra));
		setChanged();
	}

	@Override
	public void saveAdditional(CompoundTag compound) {
		super.saveAdditional(compound);
		if (!this.trySaveLootTable(compound)) {
			ContainerHelper.saveAllItems(compound, this.stacks);
		}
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
		return RocketpodOps.mediumAmmo(this) <= 0;
	}

	@Override
	public Component getDefaultName() {
		return Component.literal("mediumrocketpod");
	}

	@Override
	public int getMaxStackSize() {
		return RocketpodOps.MEDIUM_FULL;
	}

	@Override
	public ItemStack getItem(int index) {
		if (index != 0) {
			return ItemStack.EMPTY;
		}
		int n = RocketpodOps.mediumAmmo(this);
		if (n <= 0) {
			return ItemStack.EMPTY;
		}
		return new ItemStack(MianbaosModernwarfareModItems.ROCKETS.get(), Math.min(getMaxStackSize(), n));
	}

	@Override
	public void setItem(int index, ItemStack stack) {
		if (index != 0) {
			return;
		}
		int prev = RocketpodOps.mediumAmmo(this);
		int next = 0;
		if (RocketpodOps.isRocketAmmo(stack) && !stack.isEmpty()) {
			next = Math.min(RocketpodOps.MEDIUM_FULL, stack.getCount());
		}
		getPersistentData().putDouble(RocketpodOps.MEDIUM_NBT, next);
		if (!stacks.isEmpty()) {
			stacks.set(0, ItemStack.EMPTY);
		}
		setChanged();
		RocketpodOps.syncMediumModel(this);
		if (next > prev && getLevel() != null && !getLevel().isClientSide) {
			MunitionLoad.onInserted(getLevel(), getBlockPos());
		}
	}

	@Override
	public ItemStack removeItem(int index, int count) {
		if (index != 0 || count <= 0) {
			return ItemStack.EMPTY;
		}
		int n = RocketpodOps.mediumAmmo(this);
		int take = Math.min(count, n);
		if (take <= 0) {
			return ItemStack.EMPTY;
		}
		getPersistentData().putDouble(RocketpodOps.MEDIUM_NBT, n - take);
		setChanged();
		RocketpodOps.syncMediumModel(this);
		return new ItemStack(MianbaosModernwarfareModItems.ROCKETS.get(), take);
	}

	@Override
	public ItemStack removeItemNoUpdate(int index) {
		return removeItem(index, getMaxStackSize());
	}

	@Override
	public void clearContent() {
		getPersistentData().putDouble(RocketpodOps.MEDIUM_NBT, 0);
		for (int i = 0; i < stacks.size(); i++) {
			stacks.set(i, ItemStack.EMPTY);
		}
		setChanged();
		RocketpodOps.syncMediumModel(this);
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inventory) {
		return ChestMenu.threeRows(id, inventory);
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.radaraddon.mediumrocketpod");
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
		return index == 0 && RocketpodOps.isRocketAmmo(stack)
				&& RocketpodOps.mediumAmmo(this) < RocketpodOps.MEDIUM_FULL;
	}

	@Override
	public int[] getSlotsForFace(Direction side) {
		return new int[]{0};
	}

	@Override
	public boolean canPlaceItemThroughFace(int index, ItemStack itemstack, @Nullable Direction direction) {
		return this.canPlaceItem(index, itemstack);
	}

	@Override
	public boolean canTakeItemThroughFace(int index, ItemStack itemstack, Direction direction) {
		return index == 0 && RocketpodOps.mediumAmmo(this) > 0;
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction facing) {
		if (!this.remove && facing != null && capability == ForgeCapabilities.ITEM_HANDLER) {
			return handlers[facing.ordinal()].cast();
		}
		return super.getCapability(capability, facing);
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		for (LazyOptional<? extends IItemHandler> handler : handlers) {
			handler.invalidate();
		}
	}
}
