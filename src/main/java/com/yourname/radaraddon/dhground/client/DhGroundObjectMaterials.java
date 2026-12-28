package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectBiomeTint;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Client-thread resource-pack albedo bake. Workers receive immutable numerical faces, never models or images. */
final class DhGroundObjectMaterials {
    static final int MAX_MATERIALS = 8192;
    private static final Direction[] FACES = {Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};
    private static final Map<String, DhGroundObjectFaceMaterial> CACHE = new HashMap<>();
    private static final Map<TextureAtlasSprite, float[]> SPRITES = new IdentityHashMap<>();
    private static final Map<String, String> IDENTITIES = new HashMap<>();
    private static long identityBytes;
    private static Map<String, DhGroundObjectFaceMaterial> immutable = Map.of();
    private static Field sourceImage;
    private static boolean imageBound, dirty, warned;
    private static long baked;
    private static Object epoch = new Object();
    private DhGroundObjectMaterials() {}
    static String canonical(String id) {
        if (id.isEmpty()) return "";
        String known = IDENTITIES.get(id); if (known != null) return known;
        long bytes = 80L + id.length() * 2L;
        if (IDENTITIES.size() < MAX_MATERIALS && identityBytes + bytes <= (2L << 20)) {
            IDENTITIES.put(id, id); identityBytes += bytes;
        }
        return id;
    }
    static long identityBytes(String id) { return id.isEmpty() || IDENTITIES.get(id) == id ? 0 : 40L + id.length() * 2L; }

    static boolean prepare(DhGroundObjectChunk[] chunks) {
        long deadline = System.nanoTime() + 500_000L;
        int made = 0;
        for (DhGroundObjectChunk chunk : chunks) if (chunk != null) for (int i = 0; i < chunk.materialCount(); i++) {
            String id = chunk.materialName(i);
            if (id.isEmpty() || CACHE.containsKey(id) || CACHE.size() >= MAX_MATERIALS) continue;
            if (made >= 8 || (made > 0 && System.nanoTime() >= deadline)) return false;
            bake(id); made++;
        }
        return true;
    }

    static boolean prepare(DhGroundObjectCoarseChunk[] chunks) {
        long deadline = System.nanoTime() + 500_000L;
        int made = 0;
        for (DhGroundObjectCoarseChunk chunk : chunks) if (chunk != null && chunk.preparedMaterials != epoch) {
            for (int columnIndex = 0; columnIndex < (chunk.compact ? 1 : 4); columnIndex++) for (String id : chunk.columns[columnIndex].materials) {
                if (id.isEmpty() || CACHE.containsKey(id) || CACHE.size() >= MAX_MATERIALS) continue;
                if (made >= 8 || (made > 0 && System.nanoTime() >= deadline)) return false;
                bake(id); made++;
            }
            chunk.preparedMaterials = epoch;
        }
        return true;
    }

    static Map<String, DhGroundObjectFaceMaterial> snapshot() {
        if (dirty) { immutable = Map.copyOf(CACHE); dirty = false; }
        return immutable;
    }

    private static void bake(String id) {
        if (CACHE.size() >= MAX_MATERIALS) return;
        DhGroundObjectFaceMaterial result = null;
        try {
            BlockState state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), id, false).blockState();
            BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            // Fluid faces are emitted by the liquid renderer. Their particle sprite has no tinted BakedQuad.
            // A waterlogged solid must still use its own model and particle.
            boolean water = state.getBlock() instanceof LiquidBlock && state.getFluidState().is(FluidTags.WATER);
            float[][] out = new float[6][6];
            float[][] sums = new float[6][7];
            for (int face = 0; face < 6; face++) {
                for (BakedQuad q : model.getQuads(state, FACES[face], RandomSource.create(42)))
                    accumulate(q, sums[face]);
            }
            // The same seeded, unculled list used to be fetched once per side.
            // Preserve the order of additions within each face, including tinted quads.
            for (BakedQuad q : model.getQuads(state, null, RandomSource.create(42))) {
                for (int face = 0; face < 6; face++) if (q.getDirection() == FACES[face]) {
                    accumulate(q, sums[face]);
                    break;
                }
            }
            for (int face = 0; face < 6; face++) {
                float[] sum = sums[face];
                if (sum[6] < 1e-5f) {
                    DhGroundObjectFaceMaterial.particle(sum, sprite(model.getParticleIcon()), state.is(BlockTags.LEAVES), water);
                }
                for (int c = 0; c < 6; c++) out[face][c] = sum[c] / sum[6];
            }
            result = new DhGroundObjectFaceMaterial(out, true, water ? sprite(model.getParticleIcon()) : null);
            baked++;
        } catch (Exception ex) {
            if (!warned) { warned = true; RadarAddonMod.LOGGER.warn("[DhGround] Object material bake unavailable; preserving fallback albedo", ex); }
        }
        // A transparent numerical sentinel avoids retrying a bad custom model every frame.
        if (result == null) result = new DhGroundObjectFaceMaterial(new float[6][6], false);
        CACHE.put(id, result); dirty = true;
    }

    private static void accumulate(BakedQuad quad, float[] sum) throws IllegalAccessException {
        float[] sample = sprite(quad.getSprite());
        float weight = sample[3];
        int offset = quad.isTinted() ? 3 : 0;
        for (int c = 0; c < 3; c++) sum[offset + c] += sample[c] * weight;
        sum[6] += weight;
    }

    private static float[] sprite(TextureAtlasSprite sprite) throws IllegalAccessException {
        float[] cached = SPRITES.get(sprite);
        if (cached != null) return cached;
        if (!imageBound) {
            imageBound = true;
            // Type binding survives Mojmap/SRG names; the image is only read while the resource is owned by this client.
            for (Field field : SpriteContents.class.getDeclaredFields()) if (field.getType() == NativeImage.class) {
                field.setAccessible(true); sourceImage = field; break;
            }
        }
        if (sourceImage == null) throw new IllegalStateException("Sprite source image API unavailable");
        SpriteContents contents = sprite.contents();
        NativeImage image = (NativeImage) sourceImage.get(contents);
        int width = Math.min(contents.width(), image.getWidth()), height = Math.min(contents.height(), image.getHeight());
        float[] out = average(image, width, height);
        if (SPRITES.size() < MAX_MATERIALS * 6) SPRITES.put(sprite, out);
        return out;
    }

    /** Deterministic bounded alpha-weighted sample of the first animation frame; no GL readback or resource I/O. */
    static float[] average(NativeImage image, int width, int height) {
        double r = 0, g = 0, b = 0, a = 0; int samples = 0;
        int sx = Math.max(1, (width + 15) / 16), sy = Math.max(1, (height + 15) / 16);
        for (int y = sy / 2; y < height; y += sy) for (int x = sx / 2; x < width; x += sx) {
            int rgba = image.getPixelRGBA(x, y); double alpha = (rgba >>> 24) / 255.0;
            r += (rgba & 255) * alpha; g += ((rgba >>> 8) & 255) * alpha; b += ((rgba >>> 16) & 255) * alpha;
            a += alpha; samples++;
        }
        return a == 0 ? new float[]{0, 0, 0, 0} : new float[]{(float) (r / a), (float) (g / a), (float) (b / a), (float) (a / samples)};
    }

    static int airColor(Map<String, DhGroundObjectFaceMaterial> materials, String id, int face, int fallback, int tint) {
        DhGroundObjectFaceMaterial material = materials.get(id);
        if (material != null && material.valid) {
            int water = material.airWater(DhGroundObjectBiomeTint.resolve(fallback, tint));
            if (water != 0) return water;
        }
        return color(materials, id, face, fallback, tint);
    }

    static int color(Map<String, DhGroundObjectFaceMaterial> materials, String id, int face, int fallback, int tint) {
        fallback = DhGroundObjectBiomeTint.resolve(fallback, tint);
        DhGroundObjectFaceMaterial material = materials.get(id);
        if (material == null || !material.valid) return fallback;
        return material.color(face, fallback, tint != 0);
    }
    static void reset() { epoch = new Object(); CACHE.clear(); SPRITES.clear(); IDENTITIES.clear(); identityBytes = 0; immutable = Map.of(); dirty = warned = false; }
    static String status() { return "materials " + CACHE.size() + " baked " + baked; }
}
