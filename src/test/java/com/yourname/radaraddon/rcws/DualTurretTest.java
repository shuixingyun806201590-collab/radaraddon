package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.network.RcwsShotPacket;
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

    @Test public void armTargetAndRouting() throws Exception {
        DualTurretArmType arm = new DualTurretArmType();
        assertTrue(arm.canCreatePoint(null, BlockPos.ZERO, turretState()));
        assertFalse(arm.canCreatePoint(null, BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        var f = feed();
        assertEquals(2, f.getSlots());
        assertEquals(-1, f.slot(new ItemStack(Items.STICK)));
        for (int i=0; i<2; i++) {
            ItemStack offer = new ItemStack(i == 0 ? Items.ARROW : Items.SNOWBALL, 3);
            assertEquals(i, f.slot(offer));
            assertSame(offer, f.insertItem(1-i, offer, false));
            assertTrue(f.insertItem(i, offer, true).isEmpty());
            assertFalse(f.ready(i));
            assertTrue(f.insertItem(i, offer, false).isEmpty());
            assertEquals(3, f.getStackInSlot(i).getCount());
        }
    }

    @Test public void everySignalDebitsOnlyAcceptedShots() {
        for (int s=0; s<=15; s++) {
            var f = feed();
            var c = new DualTurretCycle();
            f.insertItem(0, new ItemStack(Items.ARROW), false);
            f.insertItem(1, new ItemStack(Items.SNOWBALL), false);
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
        f.insertItem(0, new ItemStack(Items.ARROW, 8), false);
        f.insertItem(1, new ItemStack(Items.SNOWBALL, 8), false);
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
        assertTrue(f.insertItem(0, new ItemStack(Items.CHEST), false).isEmpty());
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
        assertEquals(21.9, gl.x*16, 1e-6);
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
}
