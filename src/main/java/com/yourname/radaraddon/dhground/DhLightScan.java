package com.yourname.radaraddon.dhground;

import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraftforge.common.extensions.IForgeBlock;
import net.minecraftforge.common.extensions.IForgeBlockState;

/** DH 2.4.5 Forge only. The light list captures xyz immediately. No cache of chunks, poses or light values. */
public final class DhLightScan {
    private DhLightScan() {}

    // Do not assume that an air/solid block has constant light. Only bypass
    // Forge's position argument when *both* implementations are its defaults.
    private static final boolean DEFAULT_STATE = defaultMethod(BlockState.class,
            IForgeBlockState.class, BlockGetter.class, BlockPos.class);
    private static final ClassValue<Boolean> DEFAULT_BLOCK = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return defaultMethod(type, IForgeBlock.class, BlockState.class, BlockGetter.class, BlockPos.class);
        }
    };

    private static boolean defaultMethod(Class<?> type, Class<?> owner, Class<?>... params) {
        try {
            return type.getMethod("getLightEmission", params).getDeclaringClass() == owner;
        } catch (NoSuchMethodException | SecurityException | LinkageError unavailable) {
            return false;
        }
    }

    public static void collect(ChunkAccess chunk, BiConsumer<BlockPos, BlockState> out) {
        if (!DEFAULT_STATE || (chunk.getClass() != LevelChunk.class && chunk.getClass() != ProtoChunk.class)) {
            chunk.findBlockLightSources(out);
            return;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Predicate<BlockState> emits = state -> state != null && state.getLightEmission(chunk, BlockPos.ZERO) != 0;
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        Class<?> last = null;
        boolean standard = false;
        for (int section = chunk.getMinSection(); section < chunk.getMaxSection(); section++) {
            var blocks = chunk.getSection(chunk.getSectionIndexFromSectionY(section));
            if (blocks == null || !blocks.maybeHas(emits)) continue;
            // Same palette prefilter, Y/Z/X order and mutable consumer cursor as
            // Forge ChunkAccess.findBlocks. A custom getter can retain its input,
            // so it still receives a distinct immutable world position.
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState state = blocks.getBlockState(x, y, z);
                if (state == null) continue;
                Class<?> type = state.getBlock().getClass();
                if (type != last) {
                    last = type;
                    standard = DEFAULT_BLOCK.get(type);
                }
                if (standard && state.getClass() == BlockState.class) {
                    if (state.getLightEmission() == 0) continue;
                    pos.set(x0 + x, (section << 4) + y, z0 + z);
                } else {
                    pos.set(x0 + x, (section << 4) + y, z0 + z);
                    if (state.getLightEmission(chunk, pos.immutable()) == 0) continue;
                }
                out.accept(pos, state);
            }
        }
    }
}
