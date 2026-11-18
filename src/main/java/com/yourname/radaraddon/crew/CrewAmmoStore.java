package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CREW-P3 (card 3.1, TK-018 #12 / #17): the CBC rounds the vehicle carries - AP shots, fuzed HE shells and full big cartridges
 * in the ship's storage (card review 8.4 L2: vanilla containers - chests, barrels, shulker boxes - and Create item vaults, not
 * every block with an item handler: no cannon mount, CBC block, funnel or machine), read through {@link ExistingBlockEntities}
 * (loaded chunks only, no getBlockEntity probing). Counts are refreshed every {@link #SCAN_TICKS}; {@link #take} really
 * extracts one item, looking the block entities up again each time (no kept handles, 8.3 M7). Item ids only (no CBC classes):
 * a full cartridge is {@code createbigcannons:big_cartridge} with root tag {@code Power} == {@link #FULL_POWER} (8.3 M2: a
 * smaller charge would fly short of what the fire control solves for; CBC 5.8 BigCartridgeBlockItem.getPower); an HE shell
 * counts only with a fuze ({@code BlockEntityTag.Fuze}, as CBC's FuzedProjectileBlockItem reads it; Q8b: an unfuzed shell is
 * a dud). Server thread; memory only, by ship id, dropped with the ship (TK-018 #1). Top-level.
 */
public final class CrewAmmoStore {
    private CrewAmmoStore() {}

    public static final ResourceLocation AP_SHOT = new ResourceLocation("createbigcannons", "ap_shot");
    public static final ResourceLocation HE_SHELL = new ResourceLocation("createbigcannons", "he_shell");
    public static final ResourceLocation CARTRIDGE = new ResourceLocation("createbigcannons", "big_cartridge");
    static final long SCAN_TICKS = 20;
    /** The cartridge power the fire control solves for (GroundGunLoader.CARTRIDGE_POWER: 4 = 8 blocks/tick). */
    public static final int FULL_POWER = 4;

    /** Counts {ap, he, full cartridges} of one ship at the last scan. */
    record Counts(int ap, int he, int carts, long at) {}

    private static final Map<Long, Counts> COUNTS = new HashMap<>();

    /** The kind of an item: CrewAmmoRules.AP / HE / CARTRIDGE, or NONE. */
    public static int kind(ItemStack s) {
        if (s == null || s.isEmpty()) return CrewAmmoRules.NONE;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
        if (AP_SHOT.equals(id)) return CrewAmmoRules.AP;
        if (HE_SHELL.equals(id)) return CrewAmmoRules.HE;           // user 11-18 Q8b: with or without a fuze, an HE shell is a round
        if (CARTRIDGE.equals(id)) {
            CompoundTag t = s.getTag();
            return t != null && t.getInt("Power") == FULL_POWER ? CrewAmmoRules.CARTRIDGE : CrewAmmoRules.NONE;
        }
        return CrewAmmoRules.NONE;
    }

    /** {ap, he, carts} aboard, rescanned at most every SCAN_TICKS (or now when {@code fresh}). */
    public static int[] counts(ServerLevel yard, Object ship, long now, boolean fresh) {
        long id = VsPhysics.shipId(ship);
        Counts c = COUNTS.get(id);
        if (fresh || c == null || now - c.at() >= SCAN_TICKS) {
            int[] n = new int[4];
            for (IItemHandler h : handlers(yard, ship)) {
                for (int i = 0; i < h.getSlots(); i++) {
                    ItemStack s = h.getStackInSlot(i);
                    n[kind(s)] += s.getCount();
                }
            }
            c = new Counts(n[CrewAmmoRules.AP], n[CrewAmmoRules.HE], n[CrewAmmoRules.CARTRIDGE], now);
            COUNTS.put(id, c);
        }
        return new int[]{c.ap(), c.he(), c.carts()};
    }

    /** Takes one item of {@code kind} out of a container on the ship; empty if none. */
    public static ItemStack take(ServerLevel yard, Object ship, int kind) {
        if (kind == CrewAmmoRules.NONE) return ItemStack.EMPTY;
        for (IItemHandler h : handlers(yard, ship)) {
            for (int i = 0; i < h.getSlots(); i++) {
                if (kind(h.getStackInSlot(i)) != kind) continue;
                ItemStack got = h.extractItem(i, 1, false);
                if (!got.isEmpty()) {
                    COUNTS.remove(VsPhysics.shipId(ship));            // next counts() rescans
                    return got;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** A copy of one item of {@code kind} in the ship's storage, nothing taken (CBC's dry run uses it); empty if none. */
    public static ItemStack peek(ServerLevel yard, Object ship, int kind) {
        if (kind == CrewAmmoRules.NONE) return ItemStack.EMPTY;
        for (IItemHandler h : handlers(yard, ship)) {
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack s = h.getStackInSlot(i);
                if (kind(s) == kind) return s.copyWithCount(1);
            }
        }
        return ItemStack.EMPTY;
    }

    /** Puts an item into the first container on the ship with room; returns what did not fit. */
    public static ItemStack putBack(ServerLevel yard, Object ship, ItemStack stack) {
        ItemStack left = stack;
        for (IItemHandler h : handlers(yard, ship)) {
            for (int i = 0; i < h.getSlots() && !left.isEmpty(); i++) left = h.insertItem(i, left, false);
            if (left.isEmpty()) break;
        }
        COUNTS.remove(VsPhysics.shipId(ship));
        return left;
    }

    private static List<IItemHandler> handlers(ServerLevel yard, Object ship) {
        List<IItemHandler> out = new ArrayList<>();
        AABB b = VsPhysics.localBounds(ship);
        if (b == null) return out;
        ExistingBlockEntities.forEachBox(yard, (int) Math.floor(b.minX), (int) Math.floor(b.minY), (int) Math.floor(b.minZ),
                (int) Math.floor(b.maxX), (int) Math.floor(b.maxY), (int) Math.floor(b.maxZ), be -> handler(be, out));
        return out;
    }

    /**
     * Code review r1 M1: each container counted once. A vanilla container through its own slots only (a double chest's
     * capability on either half is the merged chest: both halves would count it twice); a Create vault through its
     * controller only (every block of it hands out the whole vault).
     */
    private static void handler(@Nullable BlockEntity be, List<IItemHandler> out) {
        if (be == null || be.isRemoved() || !storage(be)) return;
        if (be instanceof net.minecraft.world.Container c) {
            out.add(new net.minecraftforge.items.wrapper.InvWrapper(c));
            return;
        }
        if (be instanceof com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity v && !v.isController()) return;
        be.getCapability(ForgeCapabilities.ITEM_HANDLER, (Direction) null).ifPresent(out::add);
    }

    /** Storage only (L2): vanilla containers (chest, barrel, shulker box, ...) and Create item vaults. */
    static boolean storage(BlockEntity be) {
        if (be instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity c) return !(c instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)
                && !(c instanceof net.minecraft.world.level.block.entity.BrewingStandBlockEntity) && !(c instanceof net.minecraft.world.level.block.entity.HopperBlockEntity);
        return be instanceof com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
    }

    /** Ship deleted / pooled, or the server stops. */
    public static void forget(long shipId) {
        COUNTS.remove(shipId);
    }

    public static void clear() {
        COUNTS.clear();
    }

    /** Debug: is this block position a container with rounds (for the bench log). */
    public static boolean holdsRounds(ServerLevel yard, BlockPos p) {
        BlockEntity be = ExistingBlockEntities.get(yard, p);
        List<IItemHandler> one = new ArrayList<>();
        handler(be, one);
        for (IItemHandler h : one) for (int i = 0; i < h.getSlots(); i++) if (kind(h.getStackInSlot(i)) != CrewAmmoRules.NONE) return true;
        return false;
    }
}
