package com.yourname.radaraddon.bread.block.entity;

import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.FarRocketOps.Kind;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class FarrocketslauncherheadBlockEntity extends BlockEntity {

	private int he;
	private int fire;
	private int wp;
	private int cluster;
	private int guided;
	private int aps;
	private int cooldown;
	private long lastFireGameTime;
	private final LazyOptional<IItemHandler> handler = LazyOptional.of(HeadHandler::new);

	public FarrocketslauncherheadBlockEntity(BlockPos pos, BlockState state) {
		super(MianbaosModernwarfareModBlockEntities.FARROCKETSLAUNCHERHEAD.get(), pos, state);
	}

	public static void serverTick(Level level, BlockPos pos, BlockState state, FarrocketslauncherheadBlockEntity be) {
		if (be.cooldown > 0) {
			be.cooldown--;
			be.setChanged();
		}
	}

	public int getCooldown() {
		return cooldown;
	}

	public void setCooldown(int ticks) {
		this.cooldown = Math.max(0, ticks);
		setChanged();
	}

	public long getLastFireGameTime() {
		return lastFireGameTime;
	}

	/** 装在炮座上时 ticker 可能不跑；旧存档 cooldown 卡死时 lastFire=0，允许立刻再射。 */
	public boolean canFireAt(long gameTime) {
		if (lastFireGameTime <= 0L) {
			return true;
		}
		return gameTime - lastFireGameTime >= FarRocketOps.WORLD_COOLDOWN;
	}

	public void markFired(long gameTime) {
		lastFireGameTime = gameTime;
		setCooldown(FarRocketOps.WORLD_COOLDOWN);
	}

	public int get(Kind kind) {
		if (kind == null) {
			return 0;
		}
		return switch (kind) {
			case HE -> he;
			case FIRE -> fire;
			case WP -> wp;
			case CLUSTER -> cluster;
			case GUIDED -> guided;
			case APS -> aps;
		};
	}

	public void set(Kind kind, int n) {
		if (kind == null) {
			return;
		}
		int v = Mth.clamp(n, 0, FarRocketOps.MAX_AMMO);
		switch (kind) {
			case HE -> he = v;
			case FIRE -> fire = v;
			case WP -> wp = v;
			case CLUSTER -> cluster = v;
			case GUIDED -> guided = v;
			case APS -> aps = v;
		}
		setChanged();
	}

	public void add(Kind kind, int n) {
		set(kind, get(kind) + n);
	}

	public int total() {
		return he + fire + wp + cluster + guided + aps;
	}

	@Nullable
	public Kind loaded() {
		for (Kind kind : Kind.values()) {
			if (get(kind) > 0) {
				return kind;
			}
		}
		return null;
	}

	public boolean canAccept(Kind kind) {
		if (kind == null) {
			return false;
		}
		Kind have = loaded();
		if (have != null && have != kind) {
			return false;
		}
		return get(kind) < FarRocketOps.MAX_AMMO;
	}

	@Nullable
	public Kind consumeOne() {
		Kind kind = loaded();
		if (kind == null) {
			return null;
		}
		set(kind, get(kind) - 1);
		return kind;
	}

	public int analog() {
		return Mth.clamp(total() * 15 / FarRocketOps.MAX_AMMO, 0, 15);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		he = readCount(tag, "he", "高爆");
		fire = readCount(tag, "fire", "火焰");
		wp = readCount(tag, "wp", "白磷");
		cluster = readCount(tag, "cluster", "集束");
		guided = readCount(tag, "guided", "制导");
		aps = readCount(tag, "aps", "反导");
		cooldown = tag.getInt("cooldown");
		lastFireGameTime = tag.getLong("lastFireAt");
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		writeCount(tag, Kind.HE, he);
		writeCount(tag, Kind.FIRE, fire);
		writeCount(tag, Kind.WP, wp);
		writeCount(tag, Kind.CLUSTER, cluster);
		writeCount(tag, Kind.GUIDED, guided);
		writeCount(tag, Kind.APS, aps);
		tag.putInt("cooldown", cooldown);
		tag.putLong("lastFireAt", lastFireGameTime);
	}

	private static int readCount(CompoundTag tag, String ascii, String cn) {
		int a = tag.contains(ascii) ? tag.getInt(ascii) : 0;
		int c = tag.contains(cn) ? (int) tag.getDouble(cn) : 0;
		if (tag.contains(cn) && tag.get(cn) instanceof net.minecraft.nbt.NumericTag) {
			c = (int) tag.getDouble(cn);
		}
		return Mth.clamp(Math.max(a, c), 0, FarRocketOps.MAX_AMMO);
	}

	private static void writeCount(CompoundTag tag, Kind kind, int n) {
		tag.putInt(kind.ascii, n);
		tag.putDouble(kind.cn, n);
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
	public void invalidateCaps() {
		super.invalidateCaps();
		handler.invalidate();
	}

	@Override
	public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
		if (cap == ForgeCapabilities.ITEM_HANDLER) {
			return handler.cast();
		}
		return super.getCapability(cap, side);
	}

	private final class HeadHandler implements IItemHandler {
		@Override
		public int getSlots() {
			return 1;
		}

		@Override
		public @NotNull ItemStack getStackInSlot(int slot) {
			Kind kind = loaded();
			return kind == null ? ItemStack.EMPTY : FarRocketOps.stackOf(kind, get(kind));
		}

		@Override
		public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
			return FarRocketOps.insert(FarrocketslauncherheadBlockEntity.this, stack, simulate);
		}

		@Override
		public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
			return ItemStack.EMPTY;
		}

		@Override
		public int getSlotLimit(int slot) {
			return FarRocketOps.MAX_AMMO;
		}

		@Override
		public boolean isItemValid(int slot, @NotNull ItemStack stack) {
			return FarRocketOps.isAmmo(stack);
		}
	}
}
