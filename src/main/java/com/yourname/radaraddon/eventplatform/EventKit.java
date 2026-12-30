package com.yourname.radaraddon.eventplatform;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

final class EventKit {
    private static final String ISSUED="radaraddon_event_issue";
    private EventKit() {}

    static ItemStack stack(String name,int count) {
        ResourceLocation id=ResourceLocation.tryParse(name);
        if (id==null || !ForgeRegistries.ITEMS.containsKey(id)) return ItemStack.EMPTY;
        var item=ForgeRegistries.ITEMS.getValue(id);
        if (item==null) return ItemStack.EMPTY;
        var stack=new ItemStack(item);
        stack.setCount(Math.min(count,stack.getMaxStackSize()));
        return stack;
    }

    static String id(ItemStack stack) {
        var key=ForgeRegistries.ITEMS.getKey(stack.getItem());
        return key==null ? "" : key.toString();
    }

    static List<ItemStack> stacks(EventPlatformSavedData d) {
        List<ItemStack> result=new ArrayList<>();
        d.kit.forEach((id,n)-> {
            var stack=stack(id,n);
            if (!stack.isEmpty()) result.add(stack);
        });
        return result;
    }

    static boolean issued(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains(ISSUED);
    }

    static boolean carrying(ServerPlayer p) {
        var bag=p.getInventory();
        for (int i=0;i<bag.getContainerSize();i++) if (issued(bag.getItem(i))) return true;
        if (issued(p.containerMenu.getCarried()) || issued(p.inventoryMenu.getCarried())) return true;
        for (int i=1;i<=4;i++) if (issued(p.inventoryMenu.getSlot(i).getItem())) return true;
        return false;
    }

    static void purge(ServerPlayer p) {
        if (issued(p.inventoryMenu.getCarried())) p.inventoryMenu.setCarried(ItemStack.EMPTY);
        for (int i=1;i<=4;i++) {
            var slot=p.inventoryMenu.getSlot(i);
            if (issued(slot.getItem())) slot.set(ItemStack.EMPTY);
        }
        for (var container : List.<net.minecraft.world.Container>of(p.getInventory(),p.getEnderChestInventory())) {
            for (int i=0;i<container.getContainerSize();i++)
                if (issued(container.getItem(i))) container.setItem(i,ItemStack.EMPTY);
        }
        p.inventoryMenu.broadcastChanges();
    }

    static void configure(ServerPlayer p,EventPlatformSavedData d,CompoundTag req) {
        String key=req.getString("id");
        if (key.isBlank()) key=id(p.getMainHandItem());
        if (!req.contains("count",3)) return;
        int n=req.getInt("count");
        if (n==0) d.kit.remove(key);
        else {
            ItemStack item=stack(key,n);
            if (item.isEmpty() || n<1 || n>item.getMaxStackSize() || (!d.kit.containsKey(id(item)) && d.kit.size()>=EventRules.KIT_SIZE)) {
                EventPlatform.notice(p,"请检查物品编号、堆叠上限和配给栏空位");
                return;
            }
            d.kit.put(id(item),n);
        }
        d.setDirty();
    }

    static void issue(ServerPlayer p,EventPlatformSavedData d,String only) {
        if (!EventPlatform.atBase(p) || !p.isAlive() || p.isSpectator()) {
            EventPlatform.notice(p,"请先回到本方基地领取配给");
            return;
        }
        if (p.containerMenu!=p.inventoryMenu || !p.inventoryMenu.getCarried().isEmpty()
                || java.util.stream.IntStream.rangeClosed(1,4).anyMatch(i->p.inventoryMenu.getSlot(i).hasItem())) {
            EventPlatform.notice(p,"请先关闭容器并清空光标与合成栏");
            return;
        }
        var bag=p.getInventory();
        int issued=0;
        boolean full=false;
        for (var entry:d.kit.entrySet()) {
            if (!only.isEmpty() && !entry.getKey().equals(only)) continue;
            var item=stack(entry.getKey(),entry.getValue());
            if (item.isEmpty()) continue;
            int need=item.getCount();
            for (int i=0;i<bag.getContainerSize();i++) if (bag.getItem(i).is(item.getItem())) need-=bag.getItem(i).getCount();
            if (need<=0) continue;
            item.setCount(need);
            item.getOrCreateTag().putLong(ISSUED,d.round);
            bag.add(item);
            issued+=need-item.getCount();
            if (!item.isEmpty()) full=true;
        }
        p.inventoryMenu.broadcastChanges();
        EventPlatform.notice(p,"已补充 "+issued+" 件配给"+(full ? "，部分物资因背包已满未发放" : ""));
    }
}
