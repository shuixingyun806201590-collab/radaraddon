package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.factory.FactoryBlocks;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.item.ItemStack;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.registries.*;

/** Standalone test JVM only. ForgeGradle's headless classpath has no transformed event bus.
 * Run the real DeferredRegister callbacks against its private bootstrap registries. */
public final class ModuleLimitCheck {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var add=DeferredRegister.class.getDeclaredMethod("addEntries",RegisterEvent.class);
        add.setAccessible(true);
        var event=RegisterEvent.class.getDeclaredConstructor(ResourceKey.class,ForgeRegistry.class,Registry.class);
        event.setAccessible(true);
        for(var reg:java.util.List.of(ForgeRegistries.BLOCKS,ForgeRegistries.ITEMS)){
            var registry=(ForgeRegistry<?>)reg;
            registry.unfreeze();
            var wrapper=BuiltInRegistries.REGISTRY.get(registry.getRegistryName());
            var thaw=wrapper.getClass().getMethod("unfreeze");
            thaw.setAccessible(true);
            thaw.invoke(wrapper);
            var field=FactoryBlocks.class.getDeclaredField(reg==ForgeRegistries.ITEMS?"ITEMS":"BLOCKS");
            field.setAccessible(true);
            add.invoke(field.get(null),event.newInstance(registry.getRegistryKey(),registry,wrapper));
            registry.freeze();
        }
        for(var entry:java.util.List.of(FactoryBlocks.MATERIALS_ITEM,FactoryBlocks.FUEL_ITEM)){
            if(entry.get().getMaxStackSize()!=1)throw new AssertionError(entry.getId());
            var post=new SupplyPost(UUID.randomUUID(),UUID.randomUUID(),true);
            String key=entry.getId().toString();
            post.add(key,SupplyRules.STOCK-2);
            var stack=new ItemStack(entry.get(),5);
            var legacy=ItemStack.of(stack.save(new net.minecraft.nbt.CompoundTag()));
            var receipt=StockDeposit.transfer(post,key,0,List.of(legacy),0,Warehouse::key,ItemStack::getCount,ItemStack::shrink);
            if(receipt.taken()!=2||legacy.getCount()!=3||post.get(key)!=SupplyRules.STOCK)throw new AssertionError(receipt);
            var full=StockDeposit.transfer(post,key,0,List.of(legacy),0,Warehouse::key,ItemStack::getCount,ItemStack::shrink);
            if(full.taken()!=0||legacy.getCount()!=3||!"仓位不足".equals(full.message()))throw new AssertionError(full);
            System.out.println(entry.getId()+" max stack = "+entry.get().getMaxStackSize()+" legacy NBT 5 -> 3, deposited 2");
        }
    }
}
