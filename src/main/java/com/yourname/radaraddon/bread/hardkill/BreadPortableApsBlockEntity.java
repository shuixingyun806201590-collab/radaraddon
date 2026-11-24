package com.yourname.radaraddon.bread.hardkill;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Portable APS. Bread's 9-slot container is kept (unused, same NBT); the kill count stays in ForgeData "life2" and the
 * range display switch in ForgeData "partical" (0 = shown), as in bread 2.7.0.
 */
public class BreadPortableApsBlockEntity extends RandomizableContainerBlockEntity {
	public static final int LIFE = 4;
	private NonNullList<ItemStack> stacks = NonNullList.withSize(9, ItemStack.EMPTY);

	public BreadPortableApsBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (!tryLoadLootTable(tag)) {
			stacks = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
		}
		ContainerHelper.loadAllItems(tag, stacks);
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		if (!trySaveLootTable(tag)) {
			ContainerHelper.saveAllItems(tag, stacks);
		}
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag() {
		return saveWithFullMetadata();
	}

	@Override
	public int getContainerSize() {
		return stacks.size();
	}

	@Override
	public boolean isEmpty() {
		for (ItemStack s : stacks) if (!s.isEmpty()) return false;
		return true;
	}

	@Override
	protected Component getDefaultName() {
		return Component.literal("APS");
	}

	@Override
	protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
		return null;
	}

	@Override
	protected NonNullList<ItemStack> getItems() {
		return stacks;
	}

	@Override
	protected void setItems(NonNullList<ItemStack> items) {
		stacks = items;
	}

	/** Counts one kill; returns the new total. */
	public int countKill() {
		double n = getPersistentData().getDouble("life2") + 1;
		getPersistentData().putDouble("life2", n);
		setChanged();
		return (int) n;
	}

	/** Every 20 ticks a 16-point ring at the 15-block range, unless switched off with the drill (bread's "partical"). */
	public void showRange(ServerLevel level, BlockPos pos) {
		if (getPersistentData().getDouble("partical") != 0 || (level.getGameTime() + pos.asLong()) % 20 != 0) {
			return;
		}
		for (int i = 0; i < 16; i++) {
			double a = i * Math.PI / 8;
			level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5 + Math.cos(a) * BreadApsRules.PORTABLE_RANGE, pos.getY() + 1.0,
					pos.getZ() + 0.5 + Math.sin(a) * BreadApsRules.PORTABLE_RANGE, 1, 0, 0, 0, 0);
		}
	}
}
