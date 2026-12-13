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
	public final com.yourname.radaraddon.contraption.weapon.WeaponAddress mounted;

	public HeavymachinegunguiMenu(int id, Inventory inv, FriendlyByteBuf buf) {
		this(id, inv, readBlock(inv.player,buf));
	}

	public HeavymachinegunguiMenu(int id, Inventory inv, BlockEntity be) {
		super(MianbaosModernwarfareModMenus.HEAVYMACHINEGUNGUI.get(), id);
		this.block = be;
		var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(be);
		this.mounted=mount==null?null:mount.address();
		net.minecraft.world.Container c=be instanceof net.minecraft.world.Container actual?actual:new net.minecraft.world.SimpleContainer(1);
		{
			addSlot(new Slot(c, 0, 25, 50) {
				@Override public boolean mayPlace(ItemStack stack) { return BreadHmgFire.isAmmo(stack); }
			});
		}
		for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
		for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, 8 + col * 18, 142));
	}

	private static BlockEntity readBlock(Player player,FriendlyByteBuf buf) {
        var pos=buf.readBlockPos();
        if(buf.readableBytes()>0&&buf.readBoolean()) {
            var address=com.yourname.radaraddon.contraption.weapon.WeaponAddress.read(buf);
            var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.resolve(player.level(),address);
            return mount==null?null:mount.blockEntity();
        }
        return com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(player.level(),pos);
    }
    public net.minecraft.core.BlockPos position() {
        return block==null?net.minecraft.core.BlockPos.ZERO:com.yourname.radaraddon.bread.block.BreadHmgAccess.position(block);
    }
    @Override public boolean stillValid(Player player) {
        if(block==null||block.isRemoved())return false;
        if(mounted!=null) {
            var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.resolve(player.level(),mounted);
            if(mount==null||mount.blockEntity()!=block)return false;
        } else if(com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(player.level(),block.getBlockPos())!=block)return false;
        return com.yourname.radaraddon.bread.block.BreadHmgAccess.with(block,()->{
            var level=com.yourname.radaraddon.bread.block.BreadHmgAccess.level(block);
            if(level==null)return false;
            var pos=position();Vec3 at=Vec3.atCenterOf(pos);
            if(block instanceof BreadHmgGun gun&&block.getBlockState().hasProperty(BreadHmgBlock.FACING))
                at=BreadHmgAim.pose(level,pos,block.getBlockState().getValue(BreadHmgBlock.FACING),gun.aimYaw(),gun.aimPitch())[0];
            else at=BreadHmgAim.toWorld(level,pos,at);
            return player.distanceToSqr(at)<=64.0;
        });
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
