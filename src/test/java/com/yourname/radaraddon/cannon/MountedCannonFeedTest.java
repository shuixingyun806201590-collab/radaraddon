package com.yourname.radaraddon.cannon;

import com.simibubi.create.content.contraptions.Contraption;
import java.util.HashMap;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static org.junit.Assert.*;

public class MountedCannonFeedTest {
    private static sun.misc.Unsafe allocator;
    private static ServerLevel server;

    @BeforeClass public static void boot() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        allocator = (sun.misc.Unsafe) f.get(null);
        server = (ServerLevel) allocator.allocateInstance(ServerLevel.class);
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws Exception {
        var f = owner.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    // Bind only this stack. Do not unfreeze or modify the process-wide Forge item registry.
    private static ItemStack box(CannonAmmo ammo) throws Exception {
        var supply = (CannonSupplyItem) allocator.allocateInstance(CannonSupplyItem.class);
        set(CannonSupplyItem.class, supply, "type", ammo);
        ItemStack stack = new ItemStack(Items.STICK);
        set(ItemStack.class, stack, "item", supply);
        set(ItemStack.class, stack, "delegate", Holder.Reference.createIntrusive(BuiltInRegistries.ITEM.holderOwner(), supply));
        stack.getOrCreateTag().putString("marker", "original");
        assertSame(supply, stack.getItem());
        return stack;
    }

    // The offline fixture has no mod registry or remapped mount constructor.
    private static AircraftCannonBlockEntity gun(AircraftCannonProfile p, CompoundTag saved) throws Exception {
        var gun = (AircraftCannonBlockEntity) allocator.allocateInstance(AircraftCannonBlockEntity.class);
        set(AircraftCannonBlockEntity.class, gun, "profile", p);
        set(AircraftCannonBlockEntity.class, gun, "belt", new CannonMagazine(p));
        set(AircraftCannonBlockEntity.class, gun, "cycle", new CannonCycle(p));
        set(AircraftCannonBlockEntity.class, gun, "convergence", CannonConvergence.DEFAULT);
        gun.setLevel(server);
        gun.load(saved);
        return gun;
    }

    private static MountedAircraftCannonContraption mount(AircraftCannonBlockEntity gun) throws Exception {
        var mount = (MountedAircraftCannonContraption) allocator.allocateInstance(MountedAircraftCannonContraption.class);
        set(Contraption.class, mount, "blocks", new HashMap<>());
        mount.presentBlockEntities = new HashMap<>();
        mount.presentBlockEntities.put(BlockPos.ZERO, gun);
        return mount;
    }

    private static CannonMagazine belt(AircraftCannonBlockEntity gun) throws Exception {
        var f = AircraftCannonBlockEntity.class.getDeclaredField("belt");
        f.setAccessible(true);
        return (CannonMagazine) f.get(gun);
    }

    @Test public void fullBoxSurvivesSaveReloadAndFeedsExactly250Rounds() throws Exception {
        for (var p : new AircraftCannonProfile[]{SINGLE_20, SINGLE_30, SINGLE_40, SINGLE_57, SINGLE_75}) {
            var empty = new CompoundTag();
            empty.putInt("ammo", 0);
            var gun = gun(p, empty);
            var mount = mount(gun);
            var offer = box(CannonAmmo.APDS);
            var original = offer.getTag().copy();
            var before = gun.saveWithoutMetadata();
            assertSame(ItemStack.EMPTY, mount.insertFromMount(offer, true));
            assertEquals(before, gun.saveWithoutMetadata());
            assertEquals(original, offer.getTag());
            assertEquals(1, offer.getCount());
            assertSame(ItemStack.EMPTY, mount.insertFromMount(offer, false));
            assertEquals(p.capacity, mount.rounds());
            assertEquals(250 - p.capacity, gun.feedReserveRounds());
            var saved = gun.saveWithoutMetadata();
            var second = box(CannonAmmo.API);
            assertSame(second, mount.insertFromMount(second, true));
            assertSame(second, mount.insertFromMount(second, false));
            assertEquals(saved, gun.saveWithoutMetadata());

            var rounds = belt(gun);
            for (int remaining = 250; remaining > 0; remaining--) {
                if (remaining == 237) {
                    var checkpoint = gun.saveWithoutMetadata();
                    gun = gun(p, checkpoint);
                    assertEquals(checkpoint, gun.saveWithoutMetadata());
                    rounds = belt(gun);
                }
                assertEquals(Math.min(remaining, p.capacity), gun.rounds());
                assertEquals(Math.max(0, remaining - p.capacity), gun.feedReserveRounds());
                assertEquals(remaining > p.capacity ? CannonAmmo.APDS : null, gun.feedReserveType());
                assertSame(CannonAmmo.APDS, rounds.consume());
                assertEquals(remaining > p.capacity, gun.feedFromReserve());
            }
            assertEquals(0, gun.rounds() + gun.feedReserveRounds());
            assertFalse(gun.saveWithoutMetadata().contains("feedReserveRounds"));
            assertFalse(gun.saveWithoutMetadata().contains("feedReserveType"));
            assertSame(ItemStack.EMPTY, mount(gun).insertFromMount(second, false));
            assertSame(CannonAmmo.API, gun.nextAmmo());
        }
    }

    @Test public void halfFreeGateCountsTheExistingBeltAndPreservesItsOrder() throws Exception {
        var gun = gun(SINGLE_75, new CompoundTag());
        var mount = mount(gun);
        var rounds = belt(gun);
        var box = box(CannonAmmo.APDS);
        for (int i = 0; i < 17; i++) rounds.consume();
        assertSame(box, mount.insertFromMount(box, false));
        rounds.consume();
        var old = rounds.snapshot();
        assertSame(ItemStack.EMPTY, mount.insertFromMount(box, false));
        assertEquals(232, gun.feedReserveRounds());
        for (byte code : old) {
            assertEquals(code, rounds.consume().code);
            assertTrue(gun.feedFromReserve());
        }
        assertSame(CannonAmmo.APDS, gun.nextAmmo());
        assertEquals(250, gun.rounds() + gun.feedReserveRounds());
    }

    @Test public void reserveCannotBeRefilledOrCopiedAndUnloadsOnlyOnce() throws Exception {
        var empty = new CompoundTag();
        empty.putInt("ammo", 0);
        var gun = gun(SINGLE_40, empty);
        belt(gun).refill(CannonAmmo.API, 40);
        var mount = mount(gun);
        assertSame(ItemStack.EMPTY, mount.insertFromMount(box(CannonAmmo.APHE), false));
        var clean = com.yourname.radaraddon.blueprint.BlueprintInventoryStrip.strippedCopy(gun.saveWithoutMetadata());
        assertFalse(clean.contains("feedReserveRounds"));
        assertFalse(clean.contains("feedReserveType"));
        // Make enough space for a second box, before the next automatic feed.
        for (int i = 0; i < 40; i++) assertSame(CannonAmmo.API, belt(gun).consume());
        var second = box(CannonAmmo.HEI);
        assertSame(second, mount.insertFromMount(second, true));
        assertSame(second, mount.insertFromMount(second, false));
        int[] returned = gun.drainAmmo();
        assertEquals(250, returned[CannonAmmo.APHE.ordinal()]);
        assertEquals(250, java.util.Arrays.stream(returned).sum());
        assertEquals(0, java.util.Arrays.stream(gun.drainAmmo()).sum());
        assertNull(gun.feedReserveType());
    }

    @Test public void invalidBoxesLeaveStateUntouchedAndPartialBoxesKeepTheirCount() throws Exception {
        var empty = new CompoundTag();
        empty.putInt("ammo", 0);
        var gun = gun(SINGLE_30, empty);
        var mount = mount(gun);
        var before = gun.saveWithoutMetadata();
        var vt = box(CannonAmmo.VT);
        assertSame(vt, mount.insertFromMount(vt, false));
        var partial = box(CannonAmmo.API);
        partial.setCount(2);
        assertSame(partial, mount.insertFromMount(partial, false));
        partial.setCount(1);
        partial.getOrCreateTag().putInt("ammo", 0);
        assertSame(partial, mount.insertFromMount(partial, false));
        assertEquals(before, gun.saveWithoutMetadata());
        partial.getOrCreateTag().putInt("ammo", 41);
        assertSame(ItemStack.EMPTY, mount.insertFromMount(partial, false));
        assertEquals(41, gun.rounds());
        assertEquals(0, gun.feedReserveRounds());
    }
}
