package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.network.RcwsShotPacket;
import com.yourname.radaraddon.cannon.CannonAmmo;
import com.yourname.radaraddon.cannon.CannonSupplyItem;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public class DualTurretTest {
    @BeforeClass public static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static DualTurretFeed feed() {
        return new DualTurretFeed(Items.ARROW, Items.CHEST, Items.SNOWBALL, i -> {});
    }

    // The offline bootstrap freezes registries. Isolate the target predicate from registration.
    private static net.minecraft.world.level.block.state.BlockState turretState() throws Exception {
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var allocator = (sun.misc.Unsafe)field.get(null);
        var state = (net.minecraft.world.level.block.state.BlockState)
                allocator.allocateInstance(net.minecraft.world.level.block.state.BlockState.class);
        var block = allocator.allocateInstance(DualTurretBlock.class);
        var owner = net.minecraft.world.level.block.state.StateHolder.class.getDeclaredField("owner");
        owner.setAccessible(true);
        owner.set(state, block);
        return state;
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws Exception {
        var f = owner.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    // Bind only this stack. Do not unfreeze or modify the process-wide Forge item registry.
    private static ItemStack box(CannonAmmo ammo) throws Exception {
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var allocator = (sun.misc.Unsafe)field.get(null);
        var supply = (CannonSupplyItem) allocator.allocateInstance(CannonSupplyItem.class);
        set(CannonSupplyItem.class, supply, "type", ammo);
        ItemStack stack = new ItemStack(Items.STICK);
        set(ItemStack.class, stack, "item", supply);
        set(ItemStack.class, stack, "delegate", Holder.Reference.createIntrusive(BuiltInRegistries.ITEM.holderOwner(), supply));
        stack.getOrCreateTag().putString("marker", "original");
        assertSame(supply, stack.getItem());
        return stack;
    }

    @Test public void armTargetAndRouting() throws Exception {
        DualTurretArmType arm = new DualTurretArmType();
        assertTrue(arm.canCreatePoint(null, BlockPos.ZERO, turretState()));
        assertFalse(arm.canCreatePoint(null, BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        var f = feed();
        assertEquals(2, f.getSlots());
        assertEquals(-1, f.slot(new ItemStack(Items.STICK)));
        assertEquals(-1, f.slot(new ItemStack(Items.SNOWBALL)));
        for (CannonAmmo type : CannonAmmo.values()) {
            var offer = box(type);
            int target = type == CannonAmmo.HEI ? 1 : type == CannonAmmo.VT ? -1 : 0;
            assertEquals(target, f.slot(offer));
            if (target < 0) continue;
            assertSame(offer, f.insertItem(1-target, offer, false));
            assertTrue(f.insertItem(target, offer, true).isEmpty());
            assertFalse(f.ready(target));
        }
    }

    @Test public void partialSupplyAndPriority() throws Exception {
        var f = feed();
        var offer = box(CannonAmmo.HEI);
        assertEquals(1, DualTurretFeed.manualSlot(CannonAmmo.HEI,false));
        assertEquals(0, DualTurretFeed.manualSlot(CannonAmmo.HEI,true));
        assertEquals(1, f.slot(offer));
        f.setStackInSlot(1, offer);
        assertEquals(0, f.slot(offer));
        for (int n=250; n>0; n--) {
            assertTrue(f.ready(1));
            assertEquals(n, CannonSupplyItem.rounds(f.getStackInSlot(1)));
            f.consume(1);
        }
        assertFalse(f.ready(1));
        var empty = box(CannonAmmo.HEI);
        empty.getOrCreateTag().putInt("ammo",0);
        assertEquals(-1, f.slot(empty));
    }

    @Test public void everySignalDebitsOnlyAcceptedShots() {
        for (int s=0; s<=15; s++) {
            var f = feed();
            var c = new DualTurretCycle();
            f.setStackInSlot(0, new ItemStack(Items.ARROW));
            f.setStackInSlot(1, new ItemStack(Items.SNOWBALL));
            int mask = DualTurretCycle.selection(s);
            for (int i=0; i<2; i++) {
                boolean fire = s == 15 || (i == 0 ? s >= 1 && s <= 7 : s >= 8);
                assertFalse(c.fire(i, f, slot -> false));
                assertTrue(f.ready(i));
                assertEquals(fire, (mask & (1<<i)) != 0 && c.fire(i, f, slot -> true));
                assertEquals(!fire, f.ready(i));
                if (fire) {
                    for (int k=0; k<5; k++) c.advance();
                    assertFalse(c.fire(i, f, slot -> { throw new AssertionError(); }));
                }
            }
        }
    }

    @Test public void independentCooldownAndRecoil() {
        var c = new DualTurretCycle();
        var f = feed();
        f.setStackInSlot(0, new ItemStack(Items.ARROW, 8));
        f.setStackInSlot(1, new ItemStack(Items.SNOWBALL, 8));
        assertTrue(c.fire(0, f, i -> true));
        assertTrue(c.fire(1, f, i -> true));
        assertTrue(c.recoil(1,0) > c.recoil(0,0));
        for (int i=0; i<5; i++) {
            assertTrue(c.recoil(1,.5f) <= c.recoil(1,0));
            assertFalse(c.fire(1, f, slot -> true));
            c.advance();
            if (i == 1) {
                assertEquals(0, c.recoil(0,0), 0);
                assertTrue(c.fire(0, f, slot -> true));
            }
        }
        assertEquals(0, c.recoil(0,0), 0);
        assertEquals(0, c.recoil(1,0), 0);
        assertTrue(c.fire(1, f, i -> true));
    }

    @Test public void openBeltSurvivesReload() {
        var f = feed();
        f.setStackInSlot(0, new ItemStack(Items.CHEST));
        f.consume(0);
        var loaded = feed();
        loaded.deserializeNBT(f.serializeNBT());
        int rounds = 1;
        while (loaded.ready(0) && rounds <= BreadHmgRules.BELT) {
            loaded.consume(0);
            rounds++;
        }
        assertEquals(BreadHmgRules.BELT, rounds);
        assertTrue(loaded.drainBelt().isEmpty());
    }

    @Test public void alignedMuzzlesAndArc() {
        Vec3 mg = DualTurretEntity.muzzle(BlockPos.ZERO, 0, 0, false, 0);
        assertEquals(11.25, mg.x*16, 1e-6);
        assertEquals(-15.66, mg.z*16, 1e-6);
        Vec3 gl = DualTurretEntity.muzzle(BlockPos.ZERO, 90, 0, true, 0);
        assertEquals(24.4, gl.x*16, 1e-6);
        assertEquals(-2.45, gl.z*16, 1e-6);
        assertEquals(9, gl.y*16, 1e-6);
        var v = new RcwsBallistics.Vec3d(90, 0, 0);
        assertTrue(RcwsBallistics.stepVel(v, RcwsRound.spec(RcwsRound.DUAL_GL)).y() < 0);
    }

    @Test public void sourceAndVelocityRoundTrip() {
        for (byte weapon=0; weapon<=3; weapon++) {
            FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
            try {
                RcwsShotPacket.encode(new RcwsShotPacket(19, weapon, Vec3.ZERO, 3, 1, -95, 100, 123), b);
                var p = RcwsShotPacket.decode(b);
                assertEquals(weapon >= 2 ? 123 : 0, p.source);
                assertEquals(-95, p.dz, 0);
                assertEquals(0, b.readableBytes());
            } finally { b.release(); }
        }
    }

    private static DualTurretFeed quadFeed() {
        return new DualTurretFeed(Items.ARROW, Items.CHEST, Items.SNOWBALL, i -> {}, true);
    }

    @Test public void quadGrenadesOnly() throws Exception {
        var state = turretState();
        set(DualTurretBlock.class, state.getBlock(), "quad", true);
        assertTrue(new DualTurretArmType().canCreatePoint(null, BlockPos.ZERO, state));
        var f = quadFeed();
        assertEquals(1, f.getSlots());
        for (var type : CannonAmmo.values()) {
            var offer = box(type);
            boolean hei = type == CannonAmmo.HEI;
            assertEquals(hei ? 0 : -1, f.slot(offer));
            assertEquals(hei, f.insertItem(0, offer, true).isEmpty());
            assertFalse(f.ready(0));
            if (!hei) {
                assertSame(offer, f.insertItem(0, offer, false));
                assertEquals(0, f.refill(0, offer));
            }
        }
        assertEquals(-1, f.slot(new ItemStack(Items.SNOWBALL)));
        var full = box(CannonAmmo.HEI);
        // Synthetic supplies cannot be copied by the frozen offline registry.
        assertTrue(f.insertItem(0, full, true).isEmpty());
        f.setStackInSlot(0, full);
        assertEquals(-1, f.slot(full));
        f.consume(0);
        assertEquals(249, CannonSupplyItem.rounds(f.getStackInSlot(0)));
        assertSame(full, f.insertItem(0, full, false));
        var partial = box(CannonAmmo.HEI);
        set(ItemStack.class, partial, "item", full.getItem());
        set(ItemStack.class, partial, "delegate", Holder.Reference.createIntrusive(
                BuiltInRegistries.ITEM.holderOwner(), full.getItem()));
        partial.getOrCreateTag().putInt("ammo", 1);
        assertTrue(f.insertItem(0, partial, true).isEmpty());
        assertEquals(249, CannonSupplyItem.rounds(f.getStackInSlot(0)));
    }

    @Test public void quadSequenceCooldownAndReload() throws Exception {
        var f = quadFeed();
        var stack = box(CannonAmmo.HEI);
        stack.getOrCreateTag().putInt("ammo", 8);
        f.setStackInSlot(0, stack);
        var q = new QuadTurretCycle();
        assertFalse(q.tick(0, f, i -> true));
        assertFalse(q.tick(15, f, i -> false));
        int count = 0;
        for (int tick = 0; tick < 55; tick++) {
            int next = count % 4;
            boolean fired = q.tick(1 + tick % 15, f, barrel -> {
                assertEquals(next, barrel);
                return true;
            });
            assertEquals(tick < 40 && tick % 5 == 0, fired);
            if (fired) count++;
            if (tick == 11) {
                var tag = new net.minecraft.nbt.CompoundTag();
                q.save(tag);
                q = new QuadTurretCycle();
                q.load(tag);
            }
        }
        assertEquals(8, count);
        assertTrue(f.getStackInSlot(0).isEmpty());
        q.kick(2);
        assertTrue(q.recoil(2, 0) > 0);
        assertEquals(0, q.recoil(1, 0), 0);
        for (int t=0; t<5; t++) q.advance();
        assertEquals(0, q.recoil(2, 0), 0);
    }

    @Test public void quadArcAndFourMuzzles() {
        var spec = RcwsBallistics.QUAD_GL;
        var dir = DualTurretEntity.axis(0, -QuadTurretCycle.ELEVATION);
        Vec3 center = new Vec3(.5, QuadTurretCycle.PIVOT_Y, QuadTurretCycle.PIVOT_Z);
        for (int i = 0; i < 4; i++) {
            var a = DualTurretEntity.quadMuzzle(BlockPos.ZERO, 0, i).subtract(center).scale(16);
            assertEquals(i % 2 == 0 ? 1.75 : -1.75, a.x, 1e-6);
            assertEquals(7.47, a.dot(dir), 1e-6);
            assertEquals(i < 2 ? 1.29 : -1.29, a.dot(DualTurretEntity.axis(0, -145)), 1e-6);
            var b = DualTurretEntity.quadMuzzle(BlockPos.ZERO, 90, i);
            assertEquals(.5 + a.x / 16, b.z, 1e-6);
            byte code = (byte)(RcwsRound.QUAD_FIRST+i);
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                RcwsShotPacket.encode(new RcwsShotPacket(1, code, Vec3.ZERO, 0,39,-28,11,123), buf);
                var p = RcwsShotPacket.decode(buf);
                assertEquals(123, p.source);
                assertEquals(i, p.weapon-RcwsRound.QUAD_FIRST);
                assertSame(spec, RcwsRound.spec(p.weapon));
                assertTrue(RcwsRound.grenade(p.weapon));
                assertEquals(0, buf.readableBytes());
            } finally { buf.release(); }
        }
        var pos = RcwsBallistics.Vec3d.ZERO;
        var vel = new RcwsBallistics.Vec3d(0,dir.y,dir.z).scale(spec.speedMps());
        double traveled = 0, peak = 0;
        for (int i=0; i<spec.lifeTicks(); i++) {
            var s = RcwsBallistics.advance(pos,vel,spec,traveled);
            assertFalse(s.expired());
            pos=s.pos();
            vel=s.vel();
            traveled=s.traveled();
            peak=Math.max(peak,pos.y());
            if (pos.y() <= 0) break;
        }
        assertTrue(pos.y() <= 0 && peak > 52 && peak < 56);
        assertTrue(-pos.z() > 150 && -pos.z() < 158);
    }
}
