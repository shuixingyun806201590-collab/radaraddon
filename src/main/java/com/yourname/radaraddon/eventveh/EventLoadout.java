package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.blueprint.BlueprintInventoryStrip;
import com.yourname.radaraddon.bread.block.CombinedRackBlock;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.cannon.RackLoadMap;
import com.yourname.radaraddon.bread.block.RackRound;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.cannon.CannonSupplyItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Blueprint admission removes both stored items and payloads represented by a block variant. */
final class EventLoadout {
    private static final Set<String> STRIP = Set.of("ammo", "belt", "missileammo", "aa_ammo_kinds", "rounds",
            "rockets", "shellin", "shellinbore", "ammunition", "ammocount", "ammo_count", "missiles",
            "loaded", "loadedammo", "loadedround", "chamber", "chambered", "loadedprojectile",
            "loottable", "loottableseed", "projectile", "payload", "storeditems", "magazineitems",
            "hmgbelt", "bombstock", "mag", "gunammo", "heatammo", "smokeammo", "fleetmask",
            "fleetpending", "fleetremaining", "eventmask", "missile1ammo", "missile2ammo");

    static CompoundTag clean(CompoundTag source) {
        CompoundTag tag = BlueprintInventoryStrip.strippedCopy(source);
        scrub(tag);
        // Missing count means a newly built full belt. Explicit zero survives a blueprint round trip.
        if (source.contains("ammo")) tag.putInt("ammo", 0);
        if (source.contains("Ammo")) tag.putInt("Ammo", 0);
        return tag;
    }

    private static void scrub(Tag tag) {
        if (tag instanceof CompoundTag c) {
            // A round seated in a barrel is stored as a block state rather than an item stack.
            if (c.contains("Pos",Tag.TAG_LONG) && c.contains("State",Tag.TAG_COMPOUND)
                    && (c.contains("Connections") || c.contains("Welds"))) {
                c.remove("Pos");
                c.remove("State");
                c.remove("Data");
            }
            for (String k : List.copyOf(c.getAllKeys())) {
                if (STRIP.contains(k.toLowerCase(Locale.ROOT))) {
                    if (c.contains(k, Tag.TAG_ANY_NUMERIC)) c.putInt(k, 0);
                    else c.remove(k);
                } else scrub(c.get(k));
            }
        } else if (tag instanceof ListTag l) {
            for (Tag child : l) scrub(child);
        }
    }

    static BlockState empty(BlockState state) {
        var block = state.getBlock();
        if (block instanceof CombinedRackBlock rails) {
            for (int i = 1; i <= rails.capacity(); ++i) state = rails.remove(state, i);
            return state;
        }
        for (var prop : state.getProperties()) {
            if (prop instanceof IntegerProperty i && (i.getName().equals("ammo") || i.getName().equals("rounds"))
                    && i.getPossibleValues().contains(0)) state = state.setValue(i, 0);
            if (prop instanceof BooleanProperty flag && flag.getName().equals("loaded")) state = state.setValue(flag, false);
        }
        for (int i = 0; i < 64 && LaserPodRackScan.slotLoaded(state); i++) {
            BlockState next = MountableWeaponRack.nextAfterFire(state);
            if (next == null || state == next) throw new IllegalArgumentException("挂架无法安全卸载");
            state = next;
        }
        if (LaserPodRackScan.slotLoaded(state)) throw new IllegalArgumentException("挂架卸载校验失败");
        return state;
    }

    /** Replay only authorised insertions, never copy a saved loaded block without proving its ammunition. */
    static BlockState refill(BlockState clean, BlockState departure, List<ItemStack> supplies) {
        if (clean.getBlock() instanceof CombinedRackBlock rails && departure.is(rails)) {
            if (empty(departure) != clean) return clean;
            for (int i=1; i<=rails.capacity(); ++i) {
                RackRound round=rails.round(departure,i);
                if (round!=RackRound.EMPTY && supplies.stream().noneMatch(item->RackRound.of(item)==round))
                    departure=rails.remove(departure,i);
            }
            return departure;
        }
        for (var item : supplies) {
            BlockState state = clean;
            for (int i=0; i<64; ++i) {
                var candidate = RackLoadMap.nextLoaded(state,item);
                if (candidate == null || candidate == state) break;
                if (candidate == departure) return departure;
                state = candidate;
            }
        }
        return clean;
    }

    static void refillGun(AircraftCannonBlockEntity gun, byte[] issued, List<ItemStack> supplies) {
        boolean[] available = new boolean[6];
        for (ItemStack item : supplies) {
            if (item.getItem() instanceof CannonSupplyItem box && gun.profile.accepts(box.type)) {
                available[box.type.code] = true;
            }
        }
        byte[] belt = new byte[gun.profile.capacity];
        int kept = 0;
        for (byte code : issued) {
            if (code > 0 && code < available.length && available[code] && kept < belt.length) belt[kept++] = code;
        }
        if (kept == 0) return;
        for (int i = kept; i < belt.length; i++) belt[i] = belt[i % kept];
        CompoundTag tag = gun.saveWithoutMetadata();
        tag.putInt("ammo", belt.length);
        tag.putByteArray("belt", belt);
        tag.putInt("cannonHeat", 0);
        tag.putInt("cannonCooling", 0);
        gun.load(tag);
        gun.setChanged();
    }

    private EventLoadout() {}
}
