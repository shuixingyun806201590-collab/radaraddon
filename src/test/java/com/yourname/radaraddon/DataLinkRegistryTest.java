package com.yourname.radaraddon;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.Vec3;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class DataLinkRegistryTest {
    private static final BlockPos RECEIVER = new BlockPos(-161, 90, 320);
    private static final BlockPos SOURCE = new BlockPos(239, 72, -81);
    private UnloadedLevel level;

    @BeforeClass public static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Before public void prepare() throws Exception {
        // Neither vanilla constructor can run without a server, a chunk generator and world files.
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var allocator = (sun.misc.Unsafe) field.get(null);
        level = (UnloadedLevel) allocator.allocateInstance(UnloadedLevel.class);
        level.chunks = (UnloadedChunks) allocator.allocateInstance(UnloadedChunks.class);
        level.storage = new DimensionDataStorage(null, null);
        level.storage.set(IffSavedData.NAME, new IffSavedData());
    }

    @After public void clear() {
        if (level == null) return;
        for (String name : DataLinkRegistry.getAllChannels(level)) {
            DataLinkRegistry.unregister(level, DataLinkRegistry.getEntry(level, name).radarPos());
        }
        IffRegistry.clearDimension(level.dimension());
    }

    @Test public void snapshotChecksUnloadedReceiverOnlyOnceForMultipleLiveChannels() {
        DataLinkRegistry.register(level, SOURCE, List.of(1L));
        DataLinkRegistry.register(level, SOURCE.above(), List.of(2L));
        assertTrue(DataLinkRegistry.snapshot(level, RECEIVER, 0).isEmpty());
        assertEquals(1, level.chunks.reads);
        assertEquals(-11, level.chunks.x);
        assertEquals(20, level.chunks.z);
    }

    @Test public void remoteLinksCheckOnlyExistingRadarsAndNeverAcceptTwoUnknownCodes() {
        DataLinkRegistry.register(level, SOURCE, List.of(1L));
        var entry = DataLinkRegistry.getEntry(level, DataLinkRegistry.generateChannelName(level, SOURCE));
        assertFalse(DataLinkRegistry.linkAllows(level, RECEIVER, 0, 0, entry, false));
        assertEquals(1, level.chunks.reads);
        assertFalse(DataLinkRegistry.linkAllows(level, RECEIVER, 0, 42, entry, false));
        assertEquals(2, level.chunks.reads);
        assertEquals(14, level.chunks.x);
        assertEquals(-6, level.chunks.z);
        assertTrue(DataLinkRegistry.linkAllows(level, RECEIVER, 0, 0, entry, true));
        assertEquals(2, level.chunks.reads);
    }

    @Test public void campaignUsesOnlyVesselIffAndPublishedTargetsWithoutReadingPlayerBlock() {
        DataLinkRegistry.register(level, SOURCE, List.of(92L), Set.of(), DataLinkRegistry.Kind.SEARCH, 7L, "TX", 42);
        var entry = DataLinkRegistry.getEntry(level, DataLinkRegistry.generateChannelName(level, SOURCE));
        var links = DataLinkRegistry.campaignLinks(level, 7L, Vec3.atCenterOf(SOURCE));
        assertTrue(DataLinkRegistry.linkAllows(level, RECEIVER, 7L, 0, entry, false));
        assertTrue(links.apply(RECEIVER, 8L).isEmpty());
        IffRegistry.setTransient(level, 8L, 41);
        assertTrue(links.apply(RECEIVER, 8L).isEmpty());
        IffRegistry.setTransient(level, 8L, 42);
        assertEquals(Set.of(92L), links.apply(RECEIVER, 8L));
        assertTrue(links.apply(SOURCE, 8L).isEmpty());
        IffRegistry.setTransient(level, 8L, 0);
        assertTrue(links.apply(RECEIVER, 8L).isEmpty());
        assertEquals(0, level.chunks.reads);
    }

    @Test public void overflowRanksPerPlayerButProbesUnknownTransmitterOncePerScan() {
        DataLinkRegistry.register(level, SOURCE, List.of(92L), Set.of(), DataLinkRegistry.Kind.SEARCH, 7L, "TX", 42);
        for (int i = 1; i <= DataLinkRegistry.MAX_DIR; i++) {
            DataLinkRegistry.register(level, RECEIVER.east(i), List.of(100L + i), Set.of(),
                    DataLinkRegistry.Kind.SEARCH, 9L, "OTHER", 42);
        }
        DataLinkRegistry.register(level, SOURCE.above(30), List.of(2L));
        IffRegistry.setTransient(level, 8L, 42);
        var links = DataLinkRegistry.campaignLinks(level, 7L, Vec3.atCenterOf(SOURCE));
        assertTrue(links.apply(RECEIVER, 8L).isEmpty());
        assertEquals(Set.of(92L), links.apply(SOURCE.above(), 8L));
        assertEquals(1, level.chunks.reads);
        DataLinkRegistry.campaignLinks(level, 7L, Vec3.atCenterOf(SOURCE)).apply(RECEIVER, 8L);
        assertEquals(2, level.chunks.reads);
    }

    private static final class UnloadedLevel extends ServerLevel {
        private static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
                new ResourceLocation("radaraddon", "datalink_test"));
        UnloadedChunks chunks;
        DimensionDataStorage storage;
        private UnloadedLevel() { super(null,null,null,null,null,null,null,false,0,null,false,null); }
        @Override public ResourceKey<Level> dimension() { return KEY; }
        @Override public long getGameTime() { return 10L; }
        @Override public ServerChunkCache getChunkSource() { return chunks; }
        @Override public DimensionDataStorage getDataStorage() { return storage; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { throw new AssertionError("Blocking BE read " + pos); }
        @Override public LevelChunk getChunk(int x, int z) { throw new AssertionError("Blocking level chunk read"); }
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
            throw new AssertionError("Blocking level chunk read");
        }
    }

    private static final class UnloadedChunks extends ServerChunkCache {
        int reads, x, z;
        private UnloadedChunks() { super(null,null,null,null,null,null,0,0,false,null,null,null); }
        @Override public LevelChunk getChunkNow(int x, int z) {
            reads++;
            this.x = x;
            this.z = z;
            return null;
        }
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
            throw new AssertionError("Blocking cache chunk read");
        }
    }
}
