package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.worldgen.continent.TerraceBlock;
import java.nio.FloatBuffer;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

/** Render-thread receiver ring shared by both full-resolution weather composites. */
final class WetGroundMap {
    private static final int SIDE = 32, MASK = SIDE - 1, HALF = SIDE / 2, COUNT = SIDE * SIDE;
    private static final int[] ORDER = new int[COUNT], X = new int[COUNT], Z = new int[COUNT];
    private static final FloatBuffer DATA = BufferUtils.createFloatBuffer(2 * COUNT);
    private static FloatBuffer deck;
    private static int deckRevision,deckX,deckZ;
    private static boolean hadDeck;
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static final CloudPixelUnpack UNPACK = new CloudPixelUnpack();
    private static ClientLevel world;
    private static long tick;
    private static int texture, centerX, centerZ, fill, refresh;
    private static boolean dirty;

    static {
        int n = 0;
        for (int r = 0; r <= HALF; r++)
            for (int z = -r; z <= r && z < HALF; z++)
                for (int x = -r; x <= r && x < HALF; x++)
                    if (Math.max(Math.abs(x), Math.abs(z)) == r)
                        ORDER[n++] = (z + HALF) * SIDE + x + HALF;
    }

    private WetGroundMap() {}

    private static float response(BlockState state) {
        if (state.is(BlockTags.DIRT) || state.is(Blocks.MOSS_BLOCK)) return .37f;
        if (state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)) return .29f;
        if (state.is(Blocks.DIRT_PATH) || state.is(Blocks.CLAY)) return .57f;
        if (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.COBBLESTONE)
                || state.is(Blocks.MOSSY_COBBLESTONE) || state.is(Blocks.COBBLED_DEEPSLATE)) return .72f;
        if (state.is(BlockTags.STONE_BRICKS) || state.is(Blocks.BRICKS) || state.is(Blocks.SMOOTH_STONE)
                || state.is(Blocks.POLISHED_ANDESITE) || state.is(Blocks.POLISHED_DIORITE)
                || state.is(Blocks.POLISHED_GRANITE) || state.is(Blocks.DEEPSLATE_TILES)
                || state.is(Blocks.GRAY_CONCRETE) || state.is(Blocks.LIGHT_GRAY_CONCRETE)
                || state.is(Blocks.BLACK_CONCRETE)) return 1f;
        return 0f;
    }

    private static void sample(ClientLevel level, int i, int x, int z) {
        if (hadDeck && (X[i]!=x || Z[i]!=z)) dirty=true;
        X[i] = x;
        Z[i] = z;
        int index = i * 2;
        float oldTop = DATA.get(index), oldMaterial = DATA.get(index + 1);
        DATA.put(index + 1, 0f);
        measure(level, index, x, z);
        dirty |= oldTop != DATA.get(index) || oldMaterial != DATA.get(index + 1);
    }

    private static void measure(ClientLevel level, int index, int x, int z) {
        var chunk = RegionalWeatherAccess.loaded(level, x, z);
        if (chunk == null) {
            // Unknown columns must be retried, unlike a surveyed non-receiver.
            X[index / 2] = Integer.MIN_VALUE;
            DATA.put(index, 65504f);
            return;
        }
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
        // Even a non-receiving world roof (glass, water, metal) shelters the deck below.
        DATA.put(index, y + 1 - 128f);
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return;
        BlockState state = chunk.getBlockState(POS.set(x, y, z));
        if (!state.getFluidState().isEmpty() || state.hasBlockEntity()) return;
        float top = y + 1f;
        if (state.getBlock() instanceof TerraceBlock slice) {
            top = y + state.getValue(TerraceBlock.LAYERS) * .125f;
            state = slice.material().defaultBlockState();
        } else if (state.is(Blocks.DIRT_PATH)) top -= .0625f;
        else if (state.is(Blocks.MUD)) top -= .125f;
        else if (!state.isSolidRender(chunk, POS)) return;
        float material = response(state);
        if (material <= 0f) return;
        POS.set(x, y + 1, z);
        if (chunk.getNoiseBiome(x >> 2, (y + 1) >> 2, z >> 2).value().getPrecipitationAt(POS)
                != Biome.Precipitation.RAIN) return;
        // Shift [-64,320] to [-192,192] so RG16F retains every eighth-block
        // terrace, including high peaks where half-float spacing reaches 1/4.
        DATA.put(index, top - 128f).put(index + 1, material);
    }

    private static void update(ClientLevel level, Vec3 eye) {
        int cx = (int)Math.floor(eye.x), cz = (int)Math.floor(eye.z);
        long now = level.getGameTime();
        if (world != level || now < tick || now - tick > 80
                || Math.abs(cx-centerX) >= SIDE || Math.abs(cz-centerZ) >= SIDE) {
            world = level;
            tick = now - 1;
            fill = refresh = 0;
            Arrays.fill(X, Integer.MIN_VALUE);
            for (int i = 1; i < COUNT * 2; i += 2) DATA.put(i, 0f);
            dirty = true;
        }
        boolean moved = cx != centerX || cz != centerZ;
        if (moved) {
            centerX = cx;
            centerZ = cz;
            fill = 0;
            // Invalidate before consuming a new tick's allowance. A teleport
            // within one tick must not project stale roofs onto a new street.
            for (int i = 0; i < COUNT; i++) {
                if (X[i] < cx - HALF || X[i] >= cx + HALF || Z[i] < cz - HALF || Z[i] >= cz + HALF) {
                    X[i] = Integer.MIN_VALUE;
                    if (DATA.get(i * 2 + 1) != 0f) {
                        DATA.put(i * 2 + 1, 0f);
                        dirty = true;
                    }
                }
            }
        }
        if (now == tick && !moved) return;
        int budget = now == tick ? 0 : RegionalPrecipitationRenderer.wetColumns(level, 16);
        tick = now;
        // Newly visible columns first, leaving a share for changes underfoot.
        // Advance even with zero budget over already known cells after a camera step.
        while (fill < COUNT) {
            int key = ORDER[fill];
            int x = cx + (key & MASK) - HALF, z = cz + key / SIDE - HALF;
            int i = (z & MASK) * SIDE + (x & MASK);
            if (X[i] != x || Z[i] != z) {
                if (budget <= 2) break;
                sample(level, i, x, z);
                budget--;
                if (X[i] != x) break;
            }
            fill++;
        }
        while (budget-- > 0) {
            int i = refresh++ & (COUNT - 1);
            // Refresh must not paint stripes beyond the contiguous survey.
            if (X[i] == Integer.MIN_VALUE) continue;
            int x = X[i], z = Z[i];
            sample(level, i, x, z);
            if (X[i] == Integer.MIN_VALUE) {
                // A chunk unloaded. Keep the complete inner rings lit.
                int side = Math.max(0, 2 * Math.max(Math.abs(x-cx), Math.abs(z-cz)) - 1);
                fill = Math.min(fill, side * side);
            }
        }
    }

    // Never bake a moving roof into the slowly surveyed terrain ring. A vessel
    // leaving a column must reveal the underlying receiver immediately.
    private static FloatBuffer receivers(ClientLevel level, Vec3 eye) {
        ShipRainRoof roofs=ShipRainRoof.INSTANCE;
        boolean visible=roofs.update(level,eye);
        dirty |= visible!=hadDeck;
        hadDeck=visible;
        if (!visible) return DATA;
        if (!dirty && deckRevision==roofs.revision() && deckX==centerX && deckZ==centerZ) return deck;
        if (deck==null) deck=BufferUtils.createFloatBuffer(2*COUNT);
        deckRevision=roofs.revision(); deckX=centerX; deckZ=centerZ;
        for (int z=centerZ-HALF;z<centerZ+HALF;z++) for (int x=centerX-HALF;x<centerX+HALF;x++) {
            int i=2*((x&MASK)+(z&MASK)*SIDE);
            float roof=roofs.height(x,z)-128f;
            boolean above=X[i/2]==x && Z[i/2]==z && roof>DATA.get(i);
            deck.put(i,above?roof:DATA.get(i)).put(i+1,above?.62f:DATA.get(i+1));
        }
        dirty=true;
        return deck;
    }

    // The caller owns the current program and the surrounding texture/sampler scope.
    static void bind(CloudProgram program, int unit, Vec3 eye, float wetness) {
        var level = Minecraft.getInstance().level;
        boolean active = level != null && eye != null && Float.isFinite(wetness) && wetness > .001f
                && eye.y < level.getMaxBuildHeight() + HALF && eye.y >= level.getMinBuildHeight();
        // The sampler remains complete even on the first dry frame. Keep it
        // separate from scene depth and let CloudProgram cache both locations.
        program.integer("WetGround", unit);
        if (active) update(level, eye);
        else world = null;
        FloatBuffer current=active?receivers(level,eye):DATA;
        glActiveTexture(GL_TEXTURE0 + unit);
        if (texture == 0) {
            texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
            UNPACK.begin();
            try {
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RG16F, SIDE, SIDE, 0, GL_RG, GL_FLOAT, current);
                dirty = false;
            } finally { UNPACK.restore(); }
        } else {
            glBindTexture(GL_TEXTURE_2D, texture);
            if (active && dirty) {
                UNPACK.begin();
                try {
                    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, SIDE, SIDE, GL_RG, GL_FLOAT, current);
                    dirty = false;
                } finally { UNPACK.restore(); }
            }
        }
        if (!active) program.quartet("WetEye", 0, 0, 0, 0);
        else {
            // The next hole may be a whole block closer than its ring index
            // when the eye is near the positive edge of its cell.
            int radius = HALF - 1;
            if (fill < COUNT) {
                int next = ORDER[fill];
                int ring = Math.max(Math.abs((next & MASK) - HALF), Math.abs(next / SIDE - HALF));
                radius = Math.max(0, ring - 1);
            }
            program.scalar("WetRadius", radius);
            program.quartet("WetEye", (float)(eye.x - 4096 * Math.floor(eye.x / 4096)), (float)eye.y,
                    (float)(eye.z - 4096 * Math.floor(eye.z / 4096)), radius > 2 ? Math.min(1f, wetness) : 0f);
        }
    }

    static void release() {
        if (texture <= 0) { world = null; return; }
        glDeleteTextures(texture);
        texture = 0;
        world = null;
    }
}
