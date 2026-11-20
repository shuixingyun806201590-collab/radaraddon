package com.yourname.radaraddon.bread.world.inventory;

import com.yourname.radaraddon.bread.block.BreadHmgAim;
import com.yourname.radaraddon.bread.block.BreadHmgBlock;
import com.yourname.radaraddon.bread.block.BreadHmgFire;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** One ammo slot. Distance uses the block position; the turret case is checked again by the screen staying open while the block exists. */
public class HeavymachinegunguiMenu extends AbstractContainerMenu {
	public final BlockEntity block;

	public HeavymachinegunguiMenu(int id, Inventory inv, FriendlyByteBuf buf) {
		this(id, inv, inv.player.level().getBlockEntity(buf.readBlockPos()));
	}

	public HeavymachinegunguiMenu(int id, Inventory inv, BlockEntity be) {
		super(MianbaosModernwarfareModMenus.HEAVYMACHINEGUNGUI.get(), id);
		this.block = be;
		if (be instanceof net.minecraft.world.Container c) {
			addSlot(new Slot(c, 0, 25, 50) {
				@Override public boolean mayPlace(ItemStack stack) { return BreadHmgFire.isAmmo(stack); }
			});
		}
		for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
		for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, 8 + col * 18, 142));
	}

	@Override public boolean stillValid(Player player) {
		if (block == null || block.isRemoved() || block.getLevel() == null) return false;
		Vec3 at = Vec3.atCenterOf(block.getBlockPos());
		if (block instanceof BreadHmgGun gun && block.getBlockState().hasProperty(BreadHmgBlock.FACING)) {
			at = BreadHmgAim.pose(block.getLevel(), block.getBlockPos(), block.getBlockState().getValue(BreadHmgBlock.FACING), gun.aimYaw(), gun.aimPitch())[0];
		} else {
			at = BreadHmgAim.toWorld(block.getLevel(), block.getBlockPos(), at);
		}
		return player.distanceToSqr(at) <= 64.0;
	}

	@Override public ItemStack quickMoveStack(Player player, int index) {
		ItemStack result = ItemStack.EMPTY;
		Slot slot = slots.get(index);
		if (slot != null && slot.hasItem()) {
			ItemStack stack = slot.getItem();
			result = stack.copy();
			if (index == 0) {
				if (!moveItemStackTo(stack, 1, slots.size(), true)) return ItemStack.EMPTY;
			} else if (!moveItemStackTo(stack, 0, 1, false)) {
				return ItemStack.EMPTY;
			}
			if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
			else slot.setChanged();
		}
		return result;
	}
}
