package com.yourname.radaraddon.bread.hardkill;

import java.util.stream.IntStream;

import javax.annotation.Nullable;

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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;

/**
 * One slot of ap_sammo, in bread 2.7.0's container NBT ("Items", RandomizableContainerBlockEntity), so old saves read as
 * they are. Shared by the green base and the six launchers. Appended keys only: aps_cd (cooldown ticks left) and
 * aps_sig (last redstone level, for the rising edge).
 */
public class BreadApsBlockEntity extends RandomizableContainerBlockEntity implements WorldlyContainer {
	private static final int[] SLOTS = IntStream.range(0, 1).toArray();
	private NonNullList<ItemStack> stacks = NonNullList.withSize(1, ItemStack.EMPTY);
	private int cooldown;
	private int signal;

	public BreadApsBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (!tryLoadLootTable(tag)) {
			stacks = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
		}
		ContainerHelper.loadAllItems(tag, stacks);
		cooldown = tag.getInt("aps_cd");
		signal = tag.getInt("aps_sig");
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		if (!trySaveLootTable(tag)) {
			ContainerHelper.saveAllItems(tag, stacks);
		}
		tag.putInt("aps_cd", cooldown);
		tag.putInt("aps_sig", signal);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag() {
		return saveWithFullMetadata();
	}

	/** Launcher capacity (2 / 4 / 2); the base holds a stack of 64 as in bread. */
	@Override
	public int getMaxStackSize() {
		return getBlockState().getBlock() instanceof BreadApsLauncherBlock l ? l.capacity() : 64;
	}

	@Override
	public int getContainerSize() {
		return stacks.size();
	}

	@Override
	public boolean isEmpty() {
		return stacks.get(0).isEmpty();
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

	/** Hoppers / commands changing the slot also update the look. */
	@Override
	public void setChanged() {
		super.setChanged();
		if (level != null && !level.isClientSide() && getBlockState().getBlock() instanceof BreadApsLauncherBlock l && getBlockState().hasProperty(l.roundsProperty())
				&& getBlockState().getValue(l.roundsProperty()) != Math.max(0, Math.min(l.capacity(), rounds()))) {
			syncLater();
		}
	}

	@Override
	public boolean canPlaceItem(int index, ItemStack stack) {
		return !(getBlockState().getBlock() instanceof BreadApsLauncherBlock) || stack.is(MianbaosModernwarfareModItems.AP_SAMMO.get());
	}

	@Override
	public int[] getSlotsForFace(Direction side) {
		return SLOTS;
	}

	@Override
	public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
		return canPlaceItem(index, stack);
	}

	@Override
	public boolean canTakeItemThroughFace(int index, ItemStack stack, Direction direction) {
		return false;
	}

	public int rounds() {
		ItemStack s = stacks.get(0);
		return s.is(MianbaosModernwarfareModItems.AP_SAMMO.get()) ? s.getCount() : 0;
	}

	/**
	 * BREAD-B2A-2: mirror the slot count into the launcher's "rounds" block state (appearance only). Flag 2: clients only,
	 * no neighbour updates. Nothing reads the property for behaviour.
	 */
	public void syncRounds() {
		if (level == null || level.isClientSide() || isRemoved() || level.getBlockEntity(worldPosition) != this) {
			return;
		}
		BlockState state = level.getBlockState(worldPosition);
		if (!(state.getBlock() instanceof BreadApsLauncherBlock launcher)) {
			return;
		}
		net.minecraft.world.level.block.state.properties.IntegerProperty prop = launcher.roundsProperty();
		if (!state.hasProperty(prop)) {
			return;
		}
		int want = Math.max(0, Math.min(launcher.capacity(), rounds()));
		if (state.getValue(prop) != want) {
			level.setBlock(worldPosition, state.setValue(prop, want), 2);
		}
	}

	/** Deferred sync: after a chunk load, or after someone else wrote a state with a stale count. */
	private void syncLater() {
		if (level instanceof net.minecraft.server.level.ServerLevel server) {
			server.getServer().execute(this::syncRounds);
		}
	}

	@Override
	public void onLoad() {
		super.onLoad();
		syncLater();
	}

	@Override
	@SuppressWarnings("deprecation")
	public void setBlockState(BlockState state) {
		super.setBlockState(state);
		// a state written from an older copy (e.g. the auto switch-off after the last round) can carry a stale count
		if (level != null && !level.isClientSide() && state.getBlock() instanceof BreadApsLauncherBlock launcher && state.hasProperty(launcher.roundsProperty())
				&& state.getValue(launcher.roundsProperty()) != Math.max(0, Math.min(launcher.capacity(), rounds()))) {
			syncLater();
		}
	}

	public void addRounds(int n) {
		ItemStack s = stacks.get(0);
		if (s.isEmpty()) {
			stacks.set(0, new ItemStack(MianbaosModernwarfareModItems.AP_SAMMO.get(), n));
		} else if (s.is(MianbaosModernwarfareModItems.AP_SAMMO.get())) {
			s.grow(n);
		}
		setChanged();
		syncRounds();
	}

	public boolean spendRound() {
		if (rounds() <= 0) {
			return false;
		}
		stacks.get(0).shrink(1);
		setChanged();
		syncRounds();
		return true;
	}

	public int cooldown() {
		return cooldown;
	}

	public void setCooldown(int ticks) {
		cooldown = ticks;
		setChanged();
	}

	/** One tick off the cooldown; saved with the block entity whenever it is next saved (no setChanged per tick). */
	public void tickCooldown() {
		if (cooldown > 0) {
			cooldown--;
		}
	}

	public int signal() {
		return signal;
	}

	public void setSignal(int s) {
		if (s != signal) {
			signal = s;
			setChanged();
		}
	}
}
