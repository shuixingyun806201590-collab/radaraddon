package com.yourname.radaraddon.client.worldmap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.GrassBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Xaero 风格色：伪装材质 → 顶面贴图均色 × 群系染色。
 * Copycat / Copycats+ 的 MapColor 是 NONE，必须读 BE 里的 material。
 */
final class WorldMapAppearance {

    private static final int FALLBACK = 0x9AA3A8;
    private static final RandomSource RAND = RandomSource.create(42L);
    private static final Map<BlockState, int[]> TEX = new IdentityHashMap<>();
    private static final Map<Class<?>, Acc> ACC = new IdentityHashMap<>();

    private WorldMapAppearance() {}

    static int color(Level level, BlockPos pos, BlockState st, boolean worldBiome) {
        if (st == null || st.isAir()) return 0;
        BlockState look = camo(level, pos, st);
        int rgb = spriteRgb(look, worldBiome ? level : null, worldBiome ? pos : null);
        if (rgb == 0) rgb = mapRgb(look, worldBiome ? level : null, worldBiome ? pos : null);
        if (rgb == 0) rgb = FALLBACK;
        return rgb;
    }

    /** 未加载区块：贴图均色 × DH/生成器给的群系，不读世界。 */
    static int colorDetached(BlockState st, @Nullable Biome biome, int wx, int wz) {
        if (st == null || st.isAir()) return 0;
        int[] tex = TEX.computeIfAbsent(st, WorldMapAppearance::sampleTex);
        int rgb = tex[0];
        int tintIndex = tex[1];
        if (biome != null && (tintIndex >= 0 || st.getBlock() instanceof GrassBlock || st.is(BlockTags.LEAVES))) {
            int tint = st.is(BlockTags.LEAVES) ? biome.getFoliageColor() : biome.getGrassColor(wx, wz);
            rgb = rgb == 0 ? tint : mulTint(rgb, tint);
        }
        if (rgb == 0) rgb = mapRgb(st, null, new BlockPos(wx, 64, wz));
        if (rgb == 0 && biome != null) rgb = biome.getGrassColor(wx, wz);
        if (rgb == 0) rgb = FALLBACK;
        return rgb;
    }

    /** Create 结构块：不读世界，伪装走结构里自带的 BE。 */
    static int colorState(BlockState st, @Nullable BlockEntity be) {
        if (st == null || st.isAir()) return 0;
        BlockState look = st;
        if (be != null) {
            BlockState mat = materialOf(be);
            if (mat != null && !mat.isAir()) look = mat;
        }
        int rgb = spriteRgb(look, null, null);
        if (rgb == 0) rgb = mapRgb(look, null, BlockPos.ZERO);
        if (rgb == 0) rgb = FALLBACK;
        return rgb;
    }

    static boolean skippable(BlockState st) {
        if (st == null || st.isAir()) return true;
        if (!st.getFluidState().isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(st.getBlock());
        if (id == null) return false;
        String p = id.getPath();
        return p.equals("barrier") || p.equals("light") || p.equals("structure_void")
                || p.equals("air") || p.contains("particle");
    }

    private static BlockState camo(Level level, BlockPos pos, BlockState st) {
        if (!st.hasBlockEntity()) return st;
        BlockEntity be = existingBe(level, pos);
        if (be == null) return st;
        BlockState mat = materialOf(be);
        return (mat != null && !mat.isAir()) ? mat : st;
    }

    /** 只读已有 BE，绝不 getBlockEntity 创建（会 AttachCapabilities，部分模组构造未完成会 NPE）。 */
    @Nullable
    private static BlockEntity existingBe(Level level, BlockPos pos) {
        try {
            if (level == null || pos == null || !level.hasChunkAt(pos)) return null;
            if (!(level.getChunk(pos) instanceof LevelChunk chunk)) return null;
            return chunk.getBlockEntities().get(pos.immutable());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static BlockState materialOf(BlockEntity be) {
        Acc acc = ACC.computeIfAbsent(be.getClass(), Acc::bind);
        try {
            if (acc.storage != null) {
                Object storage = acc.storage.invoke(be);
                if (storage != null) {
                    Object all = storage.getClass().getMethod("getAllMaterials").invoke(storage);
                    if (all instanceof Collection<?> c) {
                        BlockState any = null;
                        for (Object o : c) {
                            if (!(o instanceof BlockState s) || s.isAir()) continue;
                            if (!isCopycatShell(s)) return s;
                            any = s;
                        }
                        if (any != null) return any;
                    }
                }
            }
            if (acc.material != null) {
                Object r = acc.material.invoke(be);
                if (r instanceof BlockState s && !s.isAir() && !isCopycatShell(s)) return s;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean isCopycatShell(BlockState st) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(st.getBlock());
        if (id == null) return false;
        String p = id.getPath();
        return p.contains("copycat_base") || p.equals("copycat");
    }

    // Map only. Reuse a blended grass tint in a 2x2 cell on the same horizontal
    // surface for this tick. Never approximate custom tints or unblended biomes.
    private static final long[] grassCells=new long[64];
    private static final int[] grassTints=new int[64];
    private static long grassTick=Long.MIN_VALUE;
    private static int grassWorld;
    private static int tint(BlockState st, BlockAndTintGetter view, BlockPos pos, int index) {
        Minecraft mc=Minecraft.getInstance();
        if (view instanceof Level level && pos!=null && index==0
                && st.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)
                && mc.options.biomeBlendRadius().get()>=2 && mc.isSameThread()) {
            int world=System.identityHashCode(level);
            long tick=level.getGameTime();
            if(grassWorld!=world || grassTick!=tick){
                grassWorld=world;grassTick=tick;
                java.util.Arrays.fill(grassCells,Long.MIN_VALUE);
            }
            int x=pos.getX()>>1,z=pos.getZ()>>1,slot=(x&7)|((z&7)<<3);
            long key=BlockPos.asLong(x,pos.getY(),z);
            if(grassCells[slot]==key)return grassTints[slot];
            int color=mc.getBlockColors().getColor(st,view,pos,index);
            grassTints[slot]=color;grassCells[slot]=key;
            return color;
        }
        return mc.getBlockColors().getColor(st,view,pos,index);
    }

    private static int spriteRgb(BlockState st, BlockAndTintGetter level, BlockPos pos) {
        int[] tex = TEX.computeIfAbsent(st, WorldMapAppearance::sampleTex);
        int rgb = tex[0];
        int tintIndex = tex[1];
        if (rgb == 0) return 0;
        if (tintIndex < 0) return rgb;
        int tint = -1;
        try {
            tint = tint(st, level, pos, tintIndex);
        } catch (Throwable ignored) {
        }
        if (tint < 0) {
            if (st.getBlock() instanceof GrassBlock) tint = 0x91BD59;
            else return rgb;
        }
        return mulTint(rgb, tint);
    }

    /** [rgb, tintIndex]；tintIndex=-1 表示贴图已带色。 */
    private static int[] sampleTex(BlockState st) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getBlockRenderer() == null) return new int[]{0, -1};
            BakedModel model = mc.getBlockRenderer().getBlockModel(st);
            List<BakedQuad> quads = model.getQuads(st, Direction.UP, RAND);
            if (quads == null || quads.isEmpty()) {
                quads = model.getQuads(st, null, RAND);
            }
            if (quads == null || quads.isEmpty()) return new int[]{0, -1};
            BakedQuad q = quads.get(0);
            TextureAtlasSprite sprite = q.getSprite();
            if (sprite == null) return new int[]{0, -1};
            int rgb = averageSprite(sprite);
            int tint = q.isTinted() ? q.getTintIndex() : -1;
            return new int[]{rgb, tint};
        } catch (Throwable t) {
            return new int[]{0, -1};
        }
    }

    private static int averageSprite(TextureAtlasSprite sprite) {
        int w = sprite.contents().width();
        int h = sprite.contents().height();
        if (w <= 0 || h <= 0) return 0;
        int step = Math.max(1, Math.min(w, h) / 8);
        long r = 0, g = 0, b = 0, n = 0;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int abgr = sprite.getPixelRGBA(0, x, y);
                int a = (abgr >>> 24) & 0xFF;
                if (a < 16) continue;
                r += abgr & 0xFF;
                g += (abgr >>> 8) & 0xFF;
                b += (abgr >>> 16) & 0xFF;
                n++;
            }
        }
        if (n == 0) return 0;
        return ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
    }

    private static int mapRgb(BlockState st, Level level, BlockPos pos) {
        try {
            MapColor mc = st.getMapColor(level != null ? level : net.minecraft.world.level.EmptyBlockGetter.INSTANCE,
                    pos != null ? pos : BlockPos.ZERO);
            if (mc == null || mc == MapColor.NONE) return 0;
            if (st.getBlock() instanceof GrassBlock || mc == MapColor.GRASS || mc == MapColor.PLANT) {
                if (level != null && pos != null) return level.getBiome(pos).value().getGrassColor(pos.getX(), pos.getZ());
                return 0x91BD59;
            }
            if (st.is(net.minecraft.tags.BlockTags.LEAVES)) {
                if (level != null && pos != null) return level.getBiome(pos).value().getFoliageColor();
                return mc.col;
            }
            return mc.col;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static int mulTint(int rgb, int tint) {
        int r = ((rgb >>> 16) & 0xFF) * ((tint >>> 16) & 0xFF) / 255;
        int g = ((rgb >>> 8) & 0xFF) * ((tint >>> 8) & 0xFF) / 255;
        int b = (rgb & 0xFF) * (tint & 0xFF) / 255;
        return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
    }

    private static final class Acc {
        final Method material;
        final Method storage;

        Acc(Method material, Method storage) {
            this.material = material;
            this.storage = storage;
        }

        static Acc bind(Class<?> c) {
            Method material = null;
            Method storage = null;
            try {
                storage = c.getMethod("getMaterialItemStorage");
            } catch (Throwable ignored) {
            }
            try {
                material = c.getMethod("getMaterial");
            } catch (Throwable ignored) {
            }
            return new Acc(material, storage);
        }
    }
}
