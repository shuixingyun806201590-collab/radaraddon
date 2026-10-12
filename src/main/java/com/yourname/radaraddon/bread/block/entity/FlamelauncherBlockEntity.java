package com.yourname.radaraddon.bread.block.entity;

import com.yourname.radaraddon.bread.cannon.FlameFuel;
import com.yourname.radaraddon.bread.cannon.FlameHeat;
import com.yourname.radaraddon.bread.cannon.FlameLauncherOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.SidedInvWrapper;

import javax.annotation.Nullable;
import java.util.stream.IntStream;

public class FlamelauncherBlockEntity extends RandomizableContainerBlockEntity implements WorldlyContainer {
	private NonNullList<ItemStack> stacks = NonNullList.<ItemStack>withSize(9, ItemStack.EMPTY);
	private final LazyOptional<? extends IItemHandler>[] handlers = SidedInvWrapper.create(this, Direction.values());
	private final FluidTank tank = new FluidTank(FlameFuel.TANK_CAP) {
		@Override
		public boolean isFluidValid(FluidStack stack) {
			return FlameFuel.isFuel(stack);
		}

		@Override
		protected void onContentsChanged() {
			setChanged();
		}
	};
	private LazyOptional<IFluidHandler> fluidOpt = LazyOptional.of(() -> tank);
	private int heat;
	private int cool;
	private boolean lastOverheat;
	private final int[] heatScratch = new int[2];

	public FlamelauncherBlockEntity(BlockPos position, BlockState state) {
		super(MianbaosModernwarfareModBlockEntities.FLAMELAUNCHER.get(), position, state);
	}

	@Override
	public void load(CompoundTag compound) {
		super.load(compound);
		if (!this.tryLoadLootTable(compound)) {
			this.stacks = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
		}
		ContainerHelper.loadAllItems(compound, this.stacks);
		if (compound.contains("Fuel")) {
			this.tank.readFromNBT(compound.getCompound("Fuel"));
		}
		this.heat = compound.getInt("FlameHeat");
		this.cool = compound.getInt("FlameCool");
		this.lastOverheat = FlameHeat.overheat(this.cool);
	}

	@Override
	public void saveAdditional(CompoundTag compound) {
		super.saveAdditional(compound);
		if (!this.trySaveLootTable(compound)) {
			ContainerHelper.saveAllItems(compound, this.stacks);
		}
		compound.put("Fuel", this.tank.writeToNBT(new CompoundTag()));
		compound.putInt("FlameHeat", this.heat);
		compound.putInt("FlameCool", this.cool);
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
		return true;
	}

	@Override
	public Component getDefaultName() {
		return Component.translatable("block.radaraddon.flamelauncher");
	}

	@Override
	public int getMaxStackSize() {
		return 64;
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inventory) {
		return new ChestMenu(MenuType.GENERIC_9x1, id, inventory, this, 1);
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.radaraddon.flamelauncher");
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
		return true;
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

	public boolean drainFuel(int mb) {
		if (mb <= 0) {
			return true;
		}
		FluidStack sim = tank.drain(mb, IFluidHandler.FluidAction.SIMULATE);
		if (!FlameFuel.isFuel(sim) || sim.getAmount() < mb) {
			return false;
		}
		tank.drain(mb, IFluidHandler.FluidAction.EXECUTE);
		return true;
	}

	public boolean tickHeat(boolean wantFire) {
		this.heatScratch[0] = this.heat;
		this.heatScratch[1] = this.cool;
		boolean can = FlameHeat.tick(this.heatScratch, wantFire);
		this.heat = this.heatScratch[0];
		this.cool = this.heatScratch[1];
		setChanged();
		return can;
	}

	public void syncBarrelOverheat(ServerLevel sl, BlockPos pos, BlockState state) {
		boolean now = FlameHeat.overheat(this.cool);
		if (now == this.lastOverheat && !now) {
			return;
		}
		this.lastOverheat = now;
		FlameLauncherOps.paintWorldBarrels(sl, pos, FlameLauncherOps.facing(state), now);
	}

	public boolean tryFluidItem(Player player, InteractionHand hand) {
		if (player == null || hand == null) {
			return false;
		}
		boolean moved = FluidUtil.interactWithFluidHandler(player, hand, tank);
		if (moved) {
			setChanged();
		}
		return moved;
	}

	public void pullFromNeighbors(ServerLevel sl) {
		int space = tank.getSpace();
		if (space <= 0) {
			return;
		}
		for (int i = 0; i < stacks.size() && tank.getSpace() > 0; i++) {
			ItemStack st = stacks.get(i);
			if (st.isEmpty()) {
				continue;
			}
			var result = FluidUtil.tryEmptyContainer(st, tank, tank.getSpace(), null, true);
			if (result.isSuccess()) {
				stacks.set(i, result.getResult());
				setChanged();
			}
		}
		for (Direction d : Direction.values()) {
			if (tank.getSpace() <= 0) {
				return;
			}
			BlockEntity n = sl.getBlockEntity(worldPosition.relative(d));
			if (n == null || n instanceof FlamelauncherBlockEntity) {
				continue;
			}
			n.getCapability(ForgeCapabilities.FLUID_HANDLER, d.getOpposite()).ifPresent(h -> {
				FluidStack sim = h.drain(Math.min(250, tank.getSpace()), IFluidHandler.FluidAction.SIMULATE);
				if (!FlameFuel.isFuel(sim)) {
					return;
				}
				FluidStack got = h.drain(Math.min(250, tank.getSpace()), IFluidHandler.FluidAction.EXECUTE);
				if (!got.isEmpty()) {
					tank.fill(got, IFluidHandler.FluidAction.EXECUTE);
				}
			});
		}
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction facing) {
		if (!this.remove && capability == ForgeCapabilities.FLUID_HANDLER) {
			if (!fluidOpt.isPresent()) {
				fluidOpt = LazyOptional.of(() -> tank);
			}
			return fluidOpt.cast();
		}
		if (!this.remove && facing != null && capability == ForgeCapabilities.ITEM_HANDLER) {
			return handlers[facing.ordinal()].cast();
		}
		return super.getCapability(capability, facing);
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		fluidOpt.invalidate();
		for (LazyOptional<? extends IItemHandler> handler : handlers) {
			handler.invalidate();
		}
	}
}
