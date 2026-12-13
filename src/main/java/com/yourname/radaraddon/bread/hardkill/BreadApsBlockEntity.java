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
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;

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
	/** N90M/Z90M's one launcher has a sealed four-round magazine. -1 retains ordinary player/AI rules. */
	private int sealedRemaining = -1;
	/** NBT may arrive after onLoad (VMOD paste); reconcile on the next server tick, including while switched off. */
	private boolean roundsDirty = true;
	// B2A-2 3.2: head bearing relative to facing (degrees, 0 = ahead); NBT aps_yaw / aps_yaw_t
	private float headYaw;
	private float targetYaw;
	private float prevHeadYaw;
	/** Ticks with no candidate (not saved). */
	private int idle;
	/** Debug counter: block-entity update packets sent for the head (B2A-2 acceptance). */
	public static long yawSyncs;
	// B2A-2 3.3: launcher power (NBT aps_fe); bases forward their capability to the launcher above
	private final com.yourname.radaraddon.energy.RadarFeBuffer energy = new com.yourname.radaraddon.energy.RadarFeBuffer(
			BreadApsPower.CAPACITY, BreadApsPower.MAX_IN, BreadApsPower.CAPACITY, this::setChanged);
	private final net.minecraftforge.energy.IEnergyStorage insertOnly = new com.yourname.radaraddon.energy.InsertOnlyEnergy(energy);
	private net.minecraftforge.common.util.LazyOptional<net.minecraftforge.energy.IEnergyStorage> energyCap = net.minecraftforge.common.util.LazyOptional.of(() -> insertOnly);

	public BreadApsBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public void load(CompoundTag tag) {
		// Existing moving render BEs keep interpolating toward the new target; initial NBT is read before binding.
		boolean movingUpdate = level != null && level.isClientSide() && ContraptionWeapons.byBE(this) != null
				&& getBlockState().hasProperty(BreadApsLauncherBlock.POWERED) && getBlockState().getValue(BreadApsLauncherBlock.POWERED);
		float oldHead = headYaw, oldPrev = prevHeadYaw;
		super.load(tag);
		if (!tryLoadLootTable(tag)) {
			stacks = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
		}
		ContainerHelper.loadAllItems(tag, stacks);
		sealedRemaining = tag.getBoolean("aps_sealed") ? Math.max(0, Math.min(4, tag.getInt("aps_sealed_remaining"))) : -1;
		clampSealedRounds();
		cooldown = tag.getInt("aps_cd");
		signal = tag.getInt("aps_sig");
		headYaw = tag.getFloat("aps_yaw");
		prevHeadYaw = headYaw;
		targetYaw = tag.getFloat("aps_yaw_t");
		energy.setStored(tag.getInt("aps_fe"));
		if (movingUpdate) {
			headYaw = oldHead;
			prevHeadYaw = oldPrev;
		}
		// Do not write the world while loading. The BE may not have its final owner/state yet.
		roundsDirty = true;
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		if (!trySaveLootTable(tag)) {
			ContainerHelper.saveAllItems(tag, stacks);
		}
		tag.putInt("aps_cd", cooldown);
		tag.putInt("aps_sig", signal);
		tag.putFloat("aps_yaw", headYaw);
		tag.putFloat("aps_yaw_t", targetYaw);
		tag.putInt("aps_fe", energy.getEnergyStored());
		if (sealedMagazine()) {
			tag.putBoolean("aps_sealed", true);
			// Save the actual surviving rounds; removing ammunition is never a way to replenish it later.
			tag.putInt("aps_sealed_remaining", rounds());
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

	/** Later updates move only the target: the client turns its own head toward it, no jump. */
	@Override
	public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt) {
		CompoundTag tag = pkt.getTag();
		if (tag == null) return;
		float head = headYaw, prev = prevHeadYaw;
		load(tag);
		headYaw = head;
		prevHeadYaw = prev;
	}

	@Override
	public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(net.minecraftforge.common.capabilities.Capability<T> cap, @Nullable Direction side) {
		if (cap == net.minecraftforge.common.capabilities.ForgeCapabilities.ENERGY && !remove) {
			if (getBlockState().getBlock() instanceof BreadApsLauncherBlock) {
				return energyCap.cast();
			}
			if (getBlockState().getBlock() instanceof BreadApsBaseBlock base && level != null) {
				var mount = ContraptionWeapons.byBE(this);
				if (mount != null) {
					return ContraptionWeapons.call(mount, () -> energyAbove(cap, base, mount.original()));
				}
				return energyAbove(cap, base, worldPosition);
			}
			return net.minecraftforge.common.util.LazyOptional.empty();
		}
		return super.getCapability(cap, side);
	}

	private <T> net.minecraftforge.common.util.LazyOptional<T> energyAbove(net.minecraftforge.common.capabilities.Capability<T> cap,
			BreadApsBaseBlock base, BlockPos pos) {
		if (ContraptionWeapons.state(level, pos.above()).getBlock() instanceof BreadApsLauncherBlock launcher && launcher.color() == base.color()
				&& ContraptionWeapons.blockEntity(level, pos.above()) instanceof BreadApsBlockEntity above) {
			return above.getCapability(cap, Direction.DOWN);
		}
		return net.minecraftforge.common.util.LazyOptional.empty();
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		energyCap.invalidate();
	}

	@Override
	public void reviveCaps() {
		super.reviveCaps();
		energyCap = net.minecraftforge.common.util.LazyOptional.of(() -> insertOnly);
	}

	public int energy() {
		return energy.getEnergyStored();
	}

	public void setEnergy(int fe) {
		energy.setStored(fe);
		setChanged();
	}

	public float headYaw() {
		return headYaw;
	}

	public float targetYaw() {
		return targetYaw;
	}

	/** Interpolated head bearing for the renderer. */
	public float renderYaw(float partial) {
		return (float) (prevHeadYaw + BreadApsRules.wrap(headYaw - prevHeadYaw) * partial);
	}

	/** One tick of head turning toward the target (both sides; the server value is saved with the next setChanged). */
	public void turnHead() {
		prevHeadYaw = headYaw;
		headYaw = (float) BreadApsRules.step(headYaw, targetYaw, BreadApsRules.TURN_PER_TICK);
	}

	/** New aim. Sent to clients only when it moved by 5 degrees or more, or it is the return to ahead. */
	public void aimAt(float yaw) {
		boolean send = Math.abs(BreadApsRules.wrap(yaw - targetYaw)) >= 5.0 || (yaw == 0.0F && targetYaw != 0.0F);
		targetYaw = yaw;
		if (send && level != null && !level.isClientSide()) {
			yawSyncs++;
			if (!ContraptionWeapons.changed(this)) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
		}
	}

	/** Counts ticks without a candidate; after 40 the head goes back to ahead. */
	public void noCandidate() {
		if (idle < 40 && ++idle == 40 && targetYaw != 0.0F) {
			aimAt(0.0F);
		}
	}

	public void sawCandidate() {
		idle = 0;
	}

	/** Head straight ahead at once (switched off). */
	public void resetHead() {
		headYaw = prevHeadYaw = 0.0F;
		if (targetYaw != 0.0F) aimAt(0.0F);
		idle = 0;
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
		if (sealedMagazine()) return;
		stacks = items;
	}

	@Override
	public void setItem(int index, ItemStack stack) {
		if (sealedMagazine()) return;
		super.setItem(index, stack);
	}

	/** Hoppers / commands changing the slot also update the look. */
	@Override
	public void setChanged() {
		roundsDirty = true;
		if (ContraptionWeapons.changed(this)) {
			// The local BE address must never dirty or load a real-world chunk at those local coordinates.
			syncRounds();
			return;
		}
		super.setChanged();
		if (level != null && !level.isClientSide() && getBlockState().getBlock() instanceof BreadApsLauncherBlock l && getBlockState().hasProperty(l.roundsProperty())
				&& getBlockState().getValue(l.roundsProperty()) != Math.max(0, Math.min(l.capacity(), rounds()))) {
			syncLater();
		}
	}

	@Override
	public boolean canPlaceItem(int index, ItemStack stack) {
		if (sealedMagazine()) return false;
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
		int count = nativeRounds();
		return sealedMagazine() ? Math.min(sealedRemaining, count) : count;
	}

	private int nativeRounds() {
		ItemStack s = stacks.get(0);
		return s.is(MianbaosModernwarfareModItems.AP_SAMMO.get()) ? s.getCount() : 0;
	}

	public boolean sealedMagazine() {
		return sealedRemaining >= 0;
	}

	/** Guard-tank ownership is checked by the caller. Capture existing rounds once; never issue or refill ammunition. */
	public void sealMagazine() {
		if (sealedMagazine() || !(getBlockState().getBlock() instanceof BreadApsLauncherBlock launcher)
				|| launcher.color() != BreadApsColor.GREEN || launcher.capacity() != 4) return;
		sealedRemaining = Math.min(4, nativeRounds());
		clampSealedRounds();
		setChanged();
		syncRounds();
	}

	/** Restore a surviving vehicle's budget after re-materialization; this operation can only remove rounds. */
	public void capSealedRounds(int remaining) {
		sealMagazine();
		if (!sealedMagazine()) return;
		int limit = Math.max(0, Math.min(rounds(), remaining));
		if (sealedRemaining == limit && nativeRounds() == limit) return;
		sealedRemaining = limit;
		clampSealedRounds();
		setChanged();
		syncRounds();
	}

	private void clampSealedRounds() {
		if (!sealedMagazine()) return;
		int excess = nativeRounds() - sealedRemaining;
		if (excess > 0) stacks.get(0).shrink(excess);
	}

	/**
	 * BREAD-B2A-2: mirror the slot count into the launcher's "rounds" block state (appearance only). Flag 2: clients only,
	 * no neighbour updates. Nothing reads the property for behaviour.
	 */
	public void syncRounds() {
		if (level == null || level.isClientSide() || isRemoved() || !com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)) {
			return;
		}
		var mount = ContraptionWeapons.byBE(this);
		if (mount != null) {
			ContraptionWeapons.run(mount, () -> syncRoundsAt(mount.original()));
		} else {
			syncRoundsAt(worldPosition);
		}
	}

	/** Constant-time idle path: an off launcher never scans threats or draws power just to repair its model. */
	public void syncRoundsIfNeeded() {
		if (roundsDirty) syncRounds();
	}

	private void syncRoundsAt(BlockPos pos) {
		if (ContraptionWeapons.blockEntity(level, pos) != this) return;
		BlockState state = ContraptionWeapons.state(level, pos);
		if (!(state.getBlock() instanceof BreadApsLauncherBlock launcher)) {
			return;
		}
		net.minecraft.world.level.block.state.properties.IntegerProperty prop = launcher.roundsProperty();
		if (!state.hasProperty(prop)) {
			return;
		}
		roundsDirty = false;
		int want = Math.max(0, Math.min(launcher.capacity(), com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.displayedRounds(this, rounds())));
		// Expiry may have restored POWERED (and the displayed count) inside displayedRounds.
		// Never write the pre-restoration state back while updating this appearance-only property.
		if (ContraptionWeapons.blockEntity(level, pos) != this) return;
		state = ContraptionWeapons.state(level, pos);
		if (state.getBlock() != launcher || !state.hasProperty(prop)) return;
		if (state.getValue(prop) != want) {
			ContraptionWeapons.setState(level, pos, state.setValue(prop, want), 2);
		}
	}

	/** Queue reconciliation for a real tick; MinecraftServer.execute may run inline on the server thread. */
	private void syncLater() {
		roundsDirty = true;
	}

	@Override
	public void onLoad() {
		super.onLoad();
		com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.loaded(this);
		syncLater();
		if (ContraptionWeapons.byBE(this) != null) return;
		// B2A-2: sand bases had no block entity before; one under a launcher is created now so the client can draw it
		if (level instanceof net.minecraft.server.level.ServerLevel server && getBlockState().getBlock() instanceof BreadApsLauncherBlock) {
			BlockPos below = worldPosition.below();
			server.getServer().execute(() -> {
				if (server.getBlockState(below).getBlock() instanceof BreadApsBaseBlock && server.isLoaded(below)
						&& com.yourname.radaraddon.world.ExistingBlockEntities.get(server, below) == null && server.getBlockEntity(below) != null) {
					server.sendBlockUpdated(below, server.getBlockState(below), server.getBlockState(below), 2);
				}
			});
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public void setBlockState(BlockState state) {
		super.setBlockState(state);
		// a state written from an older copy (e.g. the auto switch-off after the last round) can carry a stale count
		if (level != null && !level.isClientSide() && state.getBlock() instanceof BreadApsLauncherBlock launcher && state.hasProperty(launcher.roundsProperty())
				&& state.getValue(launcher.roundsProperty()) != Math.max(0, Math.min(launcher.capacity(), com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.displayedRounds(this, rounds())))) {
			syncLater();
		}
	}

	public void addRounds(int n) {
		if (sealedMagazine()) return;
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
		if (sealedMagazine()) {
			sealedRemaining--;
			com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.roundSpent(this);
		}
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
