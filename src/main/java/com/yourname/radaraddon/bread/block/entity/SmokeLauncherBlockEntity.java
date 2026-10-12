package com.yourname.radaraddon.bread.block.entity;

import com.yourname.radaraddon.bread.block.SmokeLauncherBlock;
import com.yourname.radaraddon.bread.cannon.SmokeLauncherOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SmokeLauncherBlockEntity extends BlockEntity {
	private int ammo;
	private long lastFireTick = Long.MIN_VALUE / 4;
	private final LazyOptional<IItemHandler> itemCap = LazyOptional.of(this::handler);

	public SmokeLauncherBlockEntity(BlockPos pos, BlockState state) {
		super(MianbaosModernwarfareModBlockEntities.SMOKE_LAUNCHER.get(), pos, state);
	}

	public int getAmmo() {
		return ammo;
	}

	public int maxAmmo() {
		if (getBlockState().getBlock() instanceof SmokeLauncherBlock launcher) {
			return launcher.kind().maxAmmo();
		}
		return 4;
	}

	public void setAmmo(int value) {
		int n = Math.max(0, Math.min(maxAmmo(), value));
		if (this.ammo != n) {
			this.ammo = n;
			getPersistentData().putDouble("smokeammo", n);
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

	private IItemHandler handler() {
		return new IItemHandler() {
			@Override
			public int getSlots() {
				return 1;
			}

			@Override
			public @NotNull ItemStack getStackInSlot(int slot) {
				return ItemStack.EMPTY;
			}

			@Override
			public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
				if (!SmokeLauncherOps.isAmmo(stack)) {
					return stack;
				}
				int room = maxAmmo() - ammo;
				if (room <= 0) {
					return stack;
				}
				int take = Math.min(room, stack.getCount());
				if (!simulate) {
					setAmmo(ammo + take);
				}
				return ItemHandlerHelper.copyStackWithSize(stack, stack.getCount() - take);
			}

			@Override
			public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
				return ItemStack.EMPTY;
			}

			@Override
			public int getSlotLimit(int slot) {
				return 64;
			}

			@Override
			public boolean isItemValid(int slot, @NotNull ItemStack stack) {
				return SmokeLauncherOps.isAmmo(stack);
			}
		};
	}

	@Override
	public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
		if (cap == ForgeCapabilities.ITEM_HANDLER) {
			return itemCap.cast();
		}
		return super.getCapability(cap, side);
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		itemCap.invalidate();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putInt("Ammo", ammo);
		tag.putLong("LastFire", lastFireTick);
		tag.putDouble("smokeammo", ammo);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains("Ammo")) {
			ammo = tag.getInt("Ammo");
		} else if (tag.contains("smokeammo")) {
			ammo = (int) tag.getDouble("smokeammo");
		} else if (getPersistentData().contains("smokeammo")) {
			ammo = (int) getPersistentData().getDouble("smokeammo");
		}
		if (tag.contains("LastFire")) {
			lastFireTick = tag.getLong("LastFire");
		}
	}

	@Override
	public CompoundTag getUpdateTag() {
		return saveWithoutMetadata();
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
