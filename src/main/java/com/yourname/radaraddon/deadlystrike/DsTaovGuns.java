package com.yourname.radaraddon.deadlystrike;

import com.verr1.taov.blocks.gun.single.GunBlockEntity;
import com.verr1.taov.blocks.gun.ammo.GunAmmoBlockEntity;
import com.verr1.taov.blocks.gun.ammo.GunAmmoInventory;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandlerModifiable;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/** TAOV gun's linked physical magazine and native projectile factory, admitted as a real CBC body. */
public final class DsTaovGuns implements DsPhysicalGunProvider {
    private static final String NEXT = "radaraddon_ds_gun_next";
    private static final String REFUND = "radaraddon_ds_reserved_round";
    public DsTaovGuns() {}
    @Override public boolean recognizes(BlockEntity block) { return supports(block); }
    @Override public Object store(BlockEntity block) { return magazine(block); }
    @Override public int rounds(Object store) { return store instanceof GunAmmoBlockEntity magazine ? ammunition(magazine) : -1; }
    @Override public int launch(BlockEntity block, Object ship, long host, Vec3 aim) { return fire(block, ship, host, aim); }
    @Override public int launch(BlockEntity block, Object ship, long host, Vec3 aim, double minDot) { return fire(block, ship, host, aim, minDot); }
    @Override public int stock(BlockEntity block, int min) { return stockMagazine(magazine(block), min); }

    /**
     * Campaign gunships carry their own gun rounds: the bundled helicopter blueprints ship with empty gun_ammo boxes (default-rseji-AGM:
     * both "Items:[]"), so the strafing run found no round and never fired (user 10-24 "这个直升机还是不会打我人"). Fills with the
     * first item TAOV's magazine takes, a machine-gun round preferred.
     */
    public static int stockMagazine(GunAmmoBlockEntity store, int min) {
        if (store == null || !(store.inventory() instanceof IItemHandlerModifiable inventory)) return 0;
        int have = ammunition(store);
        if (have >= min) return 0;
        net.minecraft.world.item.Item item = roundItem();
        if (item == null) return 0;
        ItemStack rest = net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(inventory, new ItemStack(item, item.getMaxStackSize()), false);
        store.setChanged();
        return item.getMaxStackSize() - rest.getCount();
    }

    private static net.minecraft.world.item.Item round;
    private static boolean roundResolved;
    static net.minecraft.world.item.Item roundItem() {
        if (roundResolved) return round;
        roundResolved = true;
        int best = -1;
        for (net.minecraft.world.item.Item item : net.minecraftforge.registries.ForgeRegistries.ITEMS.getValues()) {
            if (!GunAmmoInventory.isAmmo(item)) continue;
            var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item);
            String path = key == null ? "" : key.getPath();
            int score = path.contains("machine_gun") ? 3 : path.contains("ap_autocannon") ? 2 : path.contains("autocannon") ? 1 : 0;
            if (score > best) { best = score; round = item; }
        }
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign gunship gun round: {}", round == null ? "none (TAOV takes no item)"
                : net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(round));
        return round;
    }
    public static boolean supports(BlockEntity block) { return block instanceof GunBlockEntity; }

    public static GunAmmoBlockEntity magazine(BlockEntity block) {
        if (!(block instanceof GunBlockEntity gun) || !(gun.getLevel() instanceof ServerLevel level)
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || gun.trackedAmmoOffset() == null) return null;
        var pos = gun.getBlockPos().offset(gun.trackedAmmoOffset());
        if (!level.hasChunkAt(pos)) return null;
        var ammo = ExistingBlockEntities.get(level, pos);
        long own = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, gun.getBlockPos()));
        return ammo instanceof GunAmmoBlockEntity store && own > 0
                && VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, pos)) == own ? store : null;
    }

    public static int ammunition(GunAmmoBlockEntity magazine) {
        if (magazine == null) return -1;
        var inventory = magazine.inventory(); int total = 0;
        for (int slot = 0; slot < Math.min(64, inventory.getSlots()); slot++) {
            ItemStack item = inventory.getStackInSlot(slot);
            if (!item.isEmpty() && GunAmmoInventory.isAmmo(item.getItem())) total += item.getCount();
        }
        return total;
    }

    public static int fire(BlockEntity block, Object ship, long host, Vec3 aim) { return fire(block, ship, host, aim, 0.99); }

    /**
     * minDot below 0.99: the gun fires once the aim is inside that cone and the round goes out along the aim at the gun's speed, like a
     * slewing chin gun. Campaign gunships strafe a person on foot this way (user 10-24: "武装直升机是会攻击地面玩家的"; a fixed gun
     * never lined up within 8 degrees on a target below).
     */
    public static int fire(BlockEntity block, Object ship, long host, Vec3 aim, double minDot) {
        if (!(block instanceof GunBlockEntity gun) || !(gun.getLevel() instanceof ServerLevel level)
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return miss("not a live TAOV gun");
        if (gun.shouldFire()) return miss("TAOV is firing it itself");
        long now = level.getGameTime();
        if (now < gun.getPersistentData().getLong(NEXT)) return 0;
        GunAmmoBlockEntity store = magazine(gun);
        if (store == null || !(store.inventory() instanceof IItemHandlerModifiable inventory)) return miss("no linked magazine");
        if (store.getPersistentData().contains(REFUND)) {
            ItemStack reserved = ItemStack.of(store.getPersistentData().getCompound(REFUND));
            ItemStack remaining = net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(inventory, reserved, false);
            if (remaining.isEmpty()) store.getPersistentData().remove(REFUND);
            else store.getPersistentData().put(REFUND, remaining.save(new net.minecraft.nbt.CompoundTag()));
            store.setChanged();
            if (!remaining.isEmpty()) return miss("magazine full of a refund");
        }
        Vec3 from = VsPhysics.pointToWorld(ship, gun.tossPosition(), false);
        Vec3 velocity = VsPhysics.directionToWorld(ship, gun.tossVelocity(), false);
        if (from == null || velocity == null || aim == null || velocity.lengthSqr() < 1e-8
                || !Double.isFinite(from.lengthSqr()) || !Double.isFinite(velocity.lengthSqr())) return miss("no muzzle pose");
        Vec3 desired = aim.subtract(from);
        if (desired.lengthSqr() < 1 || desired.lengthSqr() > velocity.lengthSqr() * 80 * 80)
            return miss(String.format(java.util.Locale.ROOT, "target %.0f blocks, gun reach %.0f", desired.length(), velocity.length() * 80));
        double dot = desired.normalize().dot(velocity.normalize());
        if (dot < minDot) return miss(String.format(java.util.Locale.ROOT, "target %.0f deg off the gun line (allowed %.0f)",
                Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot)))), Math.toDegrees(Math.acos(minDot))));
        if (minDot < 0.99) velocity = desired.normalize().scale(velocity.length());
        var obstruction = WorldShipRayClip.clip(level, from, aim, host);
        if (obstruction != null && obstruction.shipId() > 0 && (obstruction.shipId() == host
                || IffRegistry.isFriend(level, host, obstruction.shipId())
                || TaovAllyIff.isSameTeamOrAlly(level, host, obstruction.shipId())))
            return miss(String.format(java.util.Locale.ROOT, "line blocked by %s %.1f blocks from the muzzle", obstruction.shipId() == host ? "its own hull" : "a friendly ship",
                    obstruction.location() == null ? -1 : obstruction.location().distanceTo(from)));
        int slot = -1;
        for (int i = 0; i < Math.min(64, inventory.getSlots()); i++)
            if (!inventory.getStackInSlot(i).isEmpty() && GunAmmoInventory.isAmmo(inventory.getStackInSlot(i).getItem())) { slot = i; break; }
        if (slot < 0) return miss("magazine empty");
        ItemStack before = inventory.getStackInSlot(slot).copy();
        AbstractAutocannonProjectile round = null;
        boolean admitted = false;
        try {
            // poll preserves the native ammunition item, tracer and flak fuze; there is no AP+flak pair.
            round = store.poll();
            if (round == null) return 0;
            round.setLifetime(80); round.setPos(from);
            round.shoot(velocity.x, velocity.y, velocity.z, (float)velocity.length(), 0.5F);
            Vec3 carrierVelocity = VsPhysics.pointVelocity(ship, from);
            if (carrierVelocity != null && Double.isFinite(carrierVelocity.lengthSqr()))
                round.setDeltaMovement(round.getDeltaMovement().add(carrierVelocity.scale(1.0 / 20.0)));
            round.getPersistentData().putLong(DsLaunchContext.NBT_HOST_SHIP, host);
            admitted = level.addFreshEntity(round);
        } catch (RuntimeException failure) {
            admitted = round != null && level.getEntity(round.getUUID()) == round;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("AI physical TAOV gun {} failed: {}", gun.getBlockPos(), failure.toString());
        } finally {
            if (!admitted) refund(store, inventory, slot, before);
            store.setChanged();
        }
        if (!admitted) return 0;
        gun.getPersistentData().putLong(NEXT, now + 1); gun.setChanged();
        long shot = DsShotReceipts.admitted(level, host, 0, round.getUUID(), "taov-gun");
        DsLearnHits.stamp(round, shot);
        return 1;
    }

    /** Notes why this gun did not fire (DsMountedGuns.lastMiss, read by the gunship gun-run log). */
    private static int miss(String why) {
        DsMountedGuns.lastMiss = why;
        return 0;
    }

    private static void refund(GunAmmoBlockEntity store, IItemHandlerModifiable inventory, int slot, ItemStack before) {
        ItemStack current = inventory.getStackInSlot(slot), expected = before.copy(); expected.shrink(1);
        if (ItemStack.isSameItemSameTags(current, before) && current.getCount() == before.getCount()) return;
        if ((current.isEmpty() && expected.isEmpty()) || ItemStack.isSameItemSameTags(current, expected)
                && current.getCount() == expected.getCount()) { inventory.setStackInSlot(slot, before); return; }
        // Reentrant foreign inventory edits are preserved, never overwritten by a snapshot rollback.
        ItemStack one = before.copy(); one.setCount(1);
        ItemStack remainder = inventory.insertItem(slot, one, false);
        if (!remainder.isEmpty()) {
            // Persist the exact extracted item, not a counter or a new firing source. Settle it before retrying.
            store.getPersistentData().put(REFUND, remainder.save(new net.minecraft.nbt.CompoundTag()));
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("AI gun refund deferred after inventory edit; reserved rounds={}", remainder.getCount());
        }
    }
}
