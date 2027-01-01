package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.ai.ship.ShipAttackLog;
import com.yourname.radaraddon.combat.LaunchIdentity;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public class FireBombCookoffTest {
    private TestLevel level;
    private Snowball projectile;

    @BeforeClass public static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Before public void prepare() throws Exception {
        // As in DataLinkRegistryTest, no world files or real chunk generator are needed.
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var allocator = (sun.misc.Unsafe) field.get(null);
        level = (TestLevel) allocator.allocateInstance(TestLevel.class);
        level.chunks = (TestChunks) allocator.allocateInstance(TestChunks.class);
        level.chunks.cell = (TestChunk) allocator.allocateInstance(TestChunk.class);
        projectile = (Snowball) allocator.allocateInstance(Snowball.class);
    }

    @Test public void launchGuardUnderstandsHostRackAndLegacyShipStamps() {
        assertEquals(0L, FireBombCookoff.launcher(null));
        assertEquals(0L, FireBombCookoff.launcher(projectile));
        var tag = projectile.getPersistentData();
        tag.putLong(ShipAttackLog.FROM, 41L);
        assertEquals(41L, FireBombCookoff.launcher(projectile));
        tag.putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, 52L);
        assertEquals(52L, FireBombCookoff.launcher(projectile));
        tag.putLong(LaunchIdentity.NBT_HOST_SHIP, 63L);
        assertEquals(63L, FireBombCookoff.launcher(projectile));
    }

    @Test public void impactRollKeepsThirtyPercentAndStandardFireBombScale() {
        assertTrue(FireBombCookoff.ignites(0));
        assertTrue(FireBombCookoff.ignites(Math.nextDown(0.3)));
        assertFalse(FireBombCookoff.ignites(0.3));
        assertFalse(FireBombCookoff.ignites(Double.NaN));
        assertEquals(6.0F, FireBombCookoff.POWER, 0);
        assertEquals(15, FireBombCookoff.FIRE_RADIUS);
    }

    @Test public void invalidCoordinatesAndNonServerLevelsNeverReadChunks() {
        FireBombexplodebyhitProcedure.execute(level, Double.NaN, 80, 1);
        FireBombexplodebyexplosionProcedure.execute(level, 1, 80, Double.POSITIVE_INFINITY);
        FireBombexplodebyhitProcedure.execute(null, 0, 80, 0);
        FireBombexplodebyexplosionProcedure.execute(null, 0, 80, 0);
        assertEquals(0, level.chunks.reads);
    }

    @Test public void missingSourceChunkStopsBothCallbacksAtTheFirstLookup() {
        level.chunks.cell = null;
        FireBombexplodebyhitProcedure.execute(level, -17, 72, 63);
        FireBombexplodebyexplosionProcedure.execute(level, -17, 72, 63);
        assertEquals(2, level.chunks.reads);
        assertEquals(-2, level.chunks.x);
        assertEquals(3, level.chunks.z);
    }

    @Test public void staleHitCannotConsumeAReplacementOrRollAgain() {
        FireBombexplodebyhitProcedure.execute(level, -17, 72, 63);
        assertEquals(1, level.chunks.reads);
        assertEquals(1, level.chunks.cell.reads);
    }

    @Test public void missingBorderColumnStopsExposureAndConsumption() {
        var pos = new BlockPos(-1, 72, 0);
        assertTrue(FireBombCookoff.loaded(level, pos, FireBombCookoff.FIRE_RADIUS));
        assertEquals(4, level.chunks.reads);
        level.chunks.missing = true;
        assertFalse(FireBombCookoff.loaded(level, pos, 1));
        assertFalse(FireBombCookoff.loaded(level, pos, FireBombCookoff.FIRE_RADIUS));
    }

    private static final class TestLevel extends ServerLevel {
        TestChunks chunks;
        private TestLevel() { super(null,null,null,null,null,null,null,false,0,null,false,null); }
        @Override public ServerChunkCache getChunkSource() { return chunks; }
        @Override public boolean removeBlock(BlockPos pos, boolean moving) { throw new AssertionError("removed " + pos); }
    }

    private static final class TestChunks extends ServerChunkCache {
        int x, z, reads;
        boolean missing;
        TestChunk cell;
        private TestChunks() { super(null,null,null,null,null,null,0,0,false,null,null,null); }
        @Override public LevelChunk getChunkNow(int x, int z) {
            reads++;
            this.x = x;
            this.z = z;
            return missing && x == 0 && z == -1 ? null : cell;
        }
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
            throw new AssertionError("blocking chunk read");
        }
    }

    private static final class TestChunk extends LevelChunk {
        int reads;
        private TestChunk() { super(null, null); }
        @Override public BlockState getBlockState(BlockPos pos) {
            reads++;
            return Blocks.STONE.defaultBlockState();
        }
    }
}
