package com.yourname.radaraddon.bread.block.entity;

import com.yourname.radaraddon.bread.block.BreadHmgFire;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class HeavymachinegunBlockEntity extends BlockEntity implements BreadHmgGun, WorldlyContainer, MenuProvider {
	private NonNullList<ItemStack> stacks = NonNullList.withSize(1, ItemStack.EMPTY);
	private double aimYaw, aimPitch, prevYaw, prevPitch;
	private int belt;
	private long reloadUntil = Long.MIN_VALUE, triggerUntil = Long.MIN_VALUE, lastShotTick;
	private UUID operator;
	private boolean firingFlash = true;

	public HeavymachinegunBlockEntity(BlockPos pos, BlockState state) {
		this(MianbaosModernwarfareModBlockEntities.HEAVYMACHINEGUN.get(), pos, state);
	}

	protected HeavymachinegunBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override public double aimYaw() { return aimYaw; }
	@Override public double aimPitch() { return aimPitch; }
	@Override public void setAim(double yaw, double pitch) { prevYaw = aimYaw; prevPitch = aimPitch; aimYaw = yaw; aimPitch = pitch; setChanged(); }
	public double prevYaw() { return prevYaw; }
	public double prevPitch() { return prevPitch; }
	@Override public int belt() { return belt; }
	@Override public void setBelt(int n) { belt = Math.max(0, Math.min(com.yourname.radaraddon.bread.block.BreadHmgRules.BELT,n)); setChanged(); }
	@Override public Container items() { return this; }
	@Override public UUID operator() { return operator; }
	@Override public void setOperator(UUID id) { operator = id; }
	@Override public long triggerUntil() { return triggerUntil; }
	@Override public void setTriggerUntil(long tick) { triggerUntil = tick; }
	@Override public long reloadUntil() { return reloadUntil; }
	@Override public void setReloadUntil(long tick) { reloadUntil = tick; setChanged(); }
	@Override public long lastShotTick() { return lastShotTick; }
	@Override public void setLastShotTick(long tick) { lastShotTick = tick; setChanged(); }
	@Override public int fireIntervalTicks() { return 3; }
	@Override public float damage() { return 3.0F; }
	@Override public boolean firingFlash() { return firingFlash; }
	@Override public void setFiringFlash(boolean on) { firingFlash = on; }
	@Override public ItemStack ammoStack() { return getItem(0); }

	@Override public int getContainerSize() { return 1; }
	@Override public boolean isEmpty() { return getItem(0).isEmpty(); }
	@Override public ItemStack getItem(int slot) { return slot == 0 ? stacks.get(0) : ItemStack.EMPTY; }
	@Override public ItemStack removeItem(int slot, int amount) { ItemStack out = ContainerHelper.removeItem(stacks, slot, amount); setChanged(); return out; }
	@Override public ItemStack removeItemNoUpdate(int slot) { ItemStack out = ContainerHelper.takeItem(stacks, slot); setChanged(); return out; }
	@Override public void setItem(int slot, ItemStack stack) { if (slot == 0) { stacks.set(0, stack); setChanged(); } }
	@Override public void setChanged() { super.setChanged(); }
	@Override public boolean stillValid(Player player) { return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5) < 256; }
	@Override public void clearContent() { stacks.clear(); }
	@Override public int[] getSlotsForFace(Direction side) { return new int[] { 0 }; }
	@Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction dir) { return canPlaceItem(slot, stack); }
	@Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) { return true; }
	@Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot == 0 && BreadHmgFire.isAmmo(stack); }
	@Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
	@Override public net.minecraft.world.phys.AABB getRenderBoundingBox() {
		// The raised support and the pitched barrel extend beyond the occupied block.
		return new net.minecraft.world.phys.AABB(worldPosition).inflate(3);
	}
	@Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new HeavymachinegunguiMenu(id, inv, this); }

	@Override protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		ContainerHelper.saveAllItems(tag, stacks);
		tag.putDouble("HmgYaw", aimYaw);
		tag.putDouble("HmgPitch", aimPitch);
		tag.putInt("HmgBelt", belt);
		tag.putLong("HmgShot", lastShotTick);
		tag.putLong("HmgReload", reloadUntil);
		tag.putBoolean("FIRING FLASH", firingFlash);
	}

	@Override public void load(CompoundTag tag) {
		super.load(tag);
		stacks = NonNullList.withSize(1, ItemStack.EMPTY);
		ContainerHelper.loadAllItems(tag, stacks);
		aimYaw = tag.getDouble("HmgYaw");
		aimPitch = tag.getDouble("HmgPitch");
		belt = Math.max(0,Math.min(com.yourname.radaraddon.bread.block.BreadHmgRules.BELT,tag.getInt("HmgBelt")));
		lastShotTick = tag.getLong("HmgShot");
		reloadUntil = tag.contains("HmgReload") ? tag.getLong("HmgReload") : Long.MIN_VALUE;
		firingFlash = !tag.contains("FIRING FLASH") || tag.getBoolean("FIRING FLASH");
		prevYaw = aimYaw;
		prevPitch = aimPitch;
	}

	@Override public CompoundTag getUpdateTag() {
		CompoundTag tag = super.getUpdateTag();
		ContainerHelper.saveAllItems(tag, stacks);
		tag.putBoolean("FIRING FLASH", firingFlash);
		tag.putDouble("HmgYaw", aimYaw);
		tag.putDouble("HmgPitch", aimPitch);
		tag.putInt("HmgBelt", belt);
		tag.putLong("HmgShot", lastShotTick);
		tag.putLong("HmgReload", reloadUntil);
		return tag;
	}

	@Override public void handleUpdateTag(CompoundTag tag) { load(tag); if (tag.contains("HmgReload")) reloadUntil = tag.getLong("HmgReload"); }
	@Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
