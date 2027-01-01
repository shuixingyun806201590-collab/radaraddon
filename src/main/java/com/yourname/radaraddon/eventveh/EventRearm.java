package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.CombinedRackBlock;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.cannon.MountReload;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.AaLauncherAmmo;
import com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps;
import com.yourname.radaraddon.bread.cannon.RackLoadMap;
import com.yourname.radaraddon.bread.cannon.RackStateSwap;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.cannon.AircraftCannonRules;
import com.yourname.radaraddon.cannon.CannonSupplyItem;
import com.yourname.radaraddon.cannon.EventCannonSupply;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** All hulls share a single allowance. Never grant physical inventory or remove a live load. */
final class EventRearm {
    private EventRearm() {}

    static int budget(int items, int perItem, int aboard) {
        return (int)Math.min(Integer.MAX_VALUE, Math.max(0L, (long)Math.max(0, items) * Math.max(0, perItem)
                - Math.max(0, aboard)));
    }

    static int requested(int issued,int total,int capacity,int aboard,int remaining) {
        if (issued<=0 || remaining<=0) return 0;
        if (total<=issued) return remaining;
        int target=capacity>0 ? (int)Math.ceil(issued*(double)capacity/total) : issued;
        return Math.min(remaining,Math.max(0,target-aboard));
    }

    private static String key(ItemStack stack) {
        return Objects.requireNonNull(ForgeRegistries.ITEMS.getKey(stack.getItem())).toString();
    }

    static void record(ServerLevel level,BlockPos pos,List<ItemStack> kit,CompoundTag load) {
        for (var item:kit) {
            if (item.isEmpty()) continue;
            int count=aboard(level,pos,item);
            if (count>0) load.putInt(key(item),count);
        }
    }

    static void restock(ServerPlayer p,Map<BlockPos,CompoundTag> mounts,List<ItemStack> kit) {
        if (mounts.isEmpty() || kit.isEmpty()) return;
        var level=p.serverLevel();
        for (var item:kit) {
            if (item.isEmpty()) continue;
            String key=key(item);
            boolean belt=item.getItem() instanceof CannonSupplyItem;
            var stack=new ItemStack(item.getItem());
            int remaining=budget(item.getCount(),belt ? AircraftCannonRules.CAPACITY : 1,0);
            // Debit all surviving stores, including other sub-ships and stations not due for service.
            for (var pos:mounts.keySet()) {
                remaining=Math.max(0,remaining-aboard(level,pos,stack));
                if (remaining==0) break;
            }
            for (var entry:mounts.entrySet()) {
                if (remaining==0) break;
                var departure=entry.getValue();
                if (departure.getInt(key)<=0) continue;
                var pos=entry.getKey();
                int total=0;
                if (departure.size()>1) for (var type:kit) total+=departure.getInt(key(type));
                int capacity=belt && level.getBlockEntity(pos) instanceof AircraftCannonBlockEntity gun ? gun.profile.capacity : 0;
                int wanted=requested(departure.getInt(key),total,capacity,aboard(level,pos,stack),remaining);
                if (wanted>0) remaining-=fill(p,pos,stack,wanted);
            }
        }
    }

    private static int aboard(ServerLevel level, BlockPos pos, ItemStack stack) {
        var state = level.getBlockState(pos);
        if (stack.getItem() instanceof CannonSupplyItem supply) {
            if (!(level.getBlockEntity(pos) instanceof AircraftCannonBlockEntity gun)) return 0;
            int count = gun.feedReserveType() == supply.type ? gun.feedReserveRounds() : 0;
            for (int i = 0; i < gun.rounds(); i++) if (gun.beltRound(i) == supply.type) count++;
            return count;
        }
        var block = state.getBlock();
        if (FarRocketOps.isHead(block)) {
            var kind=FarRocketOps.kindOf(stack);
            return kind!=null && level.getBlockEntity(pos) instanceof com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity head
                    ? head.get(kind) : 0;
        }
        if (block instanceof CombinedRackBlock rack) {
            int count = 0;
            for (int rail = 1; rail <= rack.capacity(); rail++)
                if (rack.round(state, rail).item() == stack.getItem()) count++;
            return count;
        }
        if (RocketpodOps.isFamily(block)) {
            if (!RocketpodOps.isRocketAmmo(stack)) return 0;
            return RocketpodOps.isMedium(block) ? RocketpodOps.mediumAmmo(level.getBlockEntity(pos))
                    : RocketpodOps.lightAmmo(block);
        }
        if (LaserPodRackScan.isAaLauncher(block)) {
            int variant = AaLauncherAmmo.variantOf(stack);
            var be = level.getBlockEntity(pos);
            if (be == null || variant == 0) return 0;
            var order = be.getPersistentData().getList(AaLauncherAmmo.KINDS_KEY, net.minecraft.nbt.Tag.TAG_BYTE);
            int aboard = AaLauncherAmmo.ammoCount(be);
            int count = variant == 2 ? Math.max(0, aboard - order.size()) : 0;
            for (int i = 0; i < Math.min(aboard, order.size()); i++)
                if (((net.minecraft.nbt.ByteTag)order.get(i)).getAsByte() == variant) count++;
            return count;
        }
        if (CountermeasureLauncherOps.isLauncher(block)) {
            var counter = LaserPodRackScan.classify(state, pos, level.getBlockEntity(pos));
            return CountermeasureLauncherOps.isAmmo(stack) && counter != null ? counter.count() : 0;
        }
        if (LaserPodRackScan.kindOf(state) == 9) {
            // A shared bank may hold one of two mutually exclusive loads, with several interchangeable items.
            var be = level.getBlockEntity(pos);
            if (be == null) return 0;
            var data = be.getPersistentData();
            if (data.getDouble("missile1ammo") + data.getDouble("missile2ammo") <= 0) return 0;
            // Ask the usual loader to classify one round in a detached bank, never the live one.
            if (!(block instanceof net.minecraft.world.level.block.EntityBlock bank)) return 0;
            var sample = bank.newBlockEntity(pos, state);
            if (sample == null || !MountReload.tryMixedAgm(sample, state, stack, false)) return 0;
            String key = sample.getPersistentData().getDouble("missile1ammo") > 0 ? "missile1ammo" : "missile2ammo";
            return Math.max(0, data.getInt(key));
        }
        var slot = LaserPodRackScan.classify(state, pos);
        if (slot == null || !slot.loaded() || slot.count() < 1) return 0;
        // Reverse one insertion and compare the exact state, including payload subtype and rail count.
        BlockState prev = MountableWeaponRack.nextAfterFire(state);
        if (state.equals(RackLoadMap.nextLoaded(prev, stack))) return slot.count();
        BlockState empty = EventLoadout.empty(state);
        if (empty.getBlock() == block) {
            BlockState first = RackLoadMap.nextLoaded(empty, stack);
            if (first != null && first.getBlock() == block
                    && LaserPodRackScan.kindOf(first) == slot.kind()) return slot.count();
        }
        return 0;
    }

    private static int fill(ServerPlayer p, BlockPos pos, ItemStack stack, int remaining) {
        var level = p.serverLevel();
        var be = level.getBlockEntity(pos);
        int added = 0;
        if (stack.getItem() instanceof CannonSupplyItem supply) {
            if (!(be instanceof AircraftCannonBlockEntity gun)) return 0;
            while (added < remaining) {
                int n = EventCannonSupply.load(p, gun, supply, remaining - added);
                if (n <= 0) break;
                added += n;
            }
            return added;
        }
        var state = level.getBlockState(pos);
        if (FarRocketOps.isHead(state) || RocketpodOps.isMedium(state.getBlock()) || LaserPodRackScan.isAaLauncher(state.getBlock())
                || CountermeasureLauncherOps.isLauncher(state.getBlock()) || LaserPodRackScan.kindOf(state) == 9) {
            while (added < remaining && added < 64 && MountReload.insertWorldBlock(level, pos, stack, false).isEmpty()) added++;
            if (added > 0 && be != null) be.setChanged();
        } else {
            var next = state;
            while (added < remaining && added < 64) {
                var loaded = RackLoadMap.nextLoaded(next, stack);
                if (loaded == null || loaded.equals(next)) break;
                next = loaded;
                added++;
            }
            if (added > 0) {
                RackStateSwap.setKeepingData(level, pos, next);
                if (!level.getBlockState(pos).equals(next)) throw EventLoadout.bad("挂点补给未能完成");
            }
        }
        if (added > 0) {
            MunitionLoad.onInserted(level, pos);
            LaserPodRackScan.invalidateCacheNear(pos);
        }
        return added;
    }
}
