package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** One fresh box becomes one belt. A nonempty belt never consumes another box. */
public final class BreadHmgAmmo {
    private BreadHmgAmmo() {}
    public static boolean isBox(ItemStack stack) {return stack.is(MianbaosModernwarfareModItems.AMMOBOX_1.get());}
    public static boolean isFullBox(ItemStack stack) {return !stack.isEmpty()&&isBox(stack)&&stack.getDamageValue()==0;}
    public static int boxes(Container inventory) {
        int n=0;for(int i=0;i<inventory.getContainerSize();i++)if(isFullBox(inventory.getItem(i)))n+=inventory.getItem(i).getCount();return n;
    }
    public static boolean load(BreadHmgGun gun,ItemStack box,boolean creative) {
        if(!isFullBox(box)||BreadHmgRules.reloadTake(gun.belt(),box.getCount(),0)==0)return false;
        if(!creative)box.shrink(1);
        gun.setBelt(BreadHmgRules.BELT);gun.setReloadUntil(Long.MIN_VALUE);return true;
    }
    public static boolean loadInventory(BreadHmgGun gun,Container inventory,boolean creative) {
        for(int i=0;i<inventory.getContainerSize();i++)if(load(gun,inventory.getItem(i),creative)){inventory.setChanged();return true;}
        return false;
    }
    public static InteractionResult use(Level level,BlockPos pos,Player player,ItemStack box) {
        if(level.isClientSide)return InteractionResult.SUCCESS;
        if(!(level instanceof ServerLevel)||!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)
                ||!(BreadHmgAccess.block(level,pos) instanceof BreadHmgGun gun))return InteractionResult.PASS;
        String key=!isFullBox(box)?"message.radaraddon.hmg_full_box_required":gun.belt()>0?"message.radaraddon.hmg_belt_not_empty":null;
        if(key!=null){player.displayClientMessage(Component.translatable(key),true);return InteractionResult.CONSUME;}
        if(load(gun,box,player.getAbilities().instabuild)) {
            BreadHmgAccess.changed((net.minecraft.world.level.block.entity.BlockEntity)gun);
            player.displayClientMessage(Component.translatable("message.radaraddon.hmg_loaded",gun.belt()),true);
        }
        return InteractionResult.CONSUME;
    }
}
