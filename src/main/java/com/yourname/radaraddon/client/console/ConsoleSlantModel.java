package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsolePanelBlock;
import com.yourname.radaraddon.console.ConsolePanelKind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 斜台 {@code console_panel_slant} 的烘焙模型（PL-008 A3 梯形台，用户定 30°）：真正的楔形——正面是从前下沿向后仰
 * {@link ConsolePanelKind#SLANT_DEG}° 的平面（与 {@code ConsoleFaceFrame} SLANT 同一平面，部件贴得上），两侧是梯形，
 * 顶深 1 − tan30。替换原 JSON 的 4 级台阶外观；碰撞箱仍是台阶（{@code ConsolePanelBlock}），不影响点击换算。
 * 四个朝向的面片在首次取用时用方块图集算出并缓存（资源重载会重新包一层，缓存随之作废）。顶层类。
 */
public final class ConsoleSlantModel implements BakedModel {

    private static final ResourceLocation FACE = new ResourceLocation("radaraddon", "block/console/panel_face");
    private static final ResourceLocation SIDE = new ResourceLocation("radaraddon", "block/console/panel_side");

    private final BakedModel inner;
    private final Map<Direction, List<BakedQuad>> cache = new EnumMap<>(Direction.class);

    public ConsoleSlantModel(BakedModel inner) {
        this.inner = inner;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
        if (side != null) return List.of(); // 斜面不是整面，不参与邻面剔除；全部走无朝向列表
        Direction facing = state != null && state.hasProperty(ConsolePanelBlock.FACING) ? state.getValue(ConsolePanelBlock.FACING) : Direction.NORTH;
        if (!facing.getAxis().isHorizontal()) facing = Direction.NORTH;
        synchronized (cache) {
            return cache.computeIfAbsent(facing, ConsoleSlantModel::build);
        }
    }

    /** 楔形六面（朝北作图后绕方块中心转到 facing）。 */
    static List<BakedQuad> build(Direction facing) {
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite face = atlas.apply(FACE), side = atlas.apply(SIDE);
        float[][] q = ConsoleSlantGeometry.faces();
        int turns = ConsoleSlantGeometry.turns(facing);
        List<BakedQuad> out = new ArrayList<>(6);
        for (int f = 0; f < q.length; f++) {
            float[] p = ConsoleSlantGeometry.rotate(q[f], turns);
            float[] n = ConsoleSlantGeometry.normal(p);
            TextureAtlasSprite sp = f == 0 ? face : side;
            float[] uv = ConsoleSlantGeometry.uv(f);
            int[] v = new int[32];
            for (int i = 0; i < 4; i++) {
                int o = i * 8;
                v[o] = Float.floatToRawIntBits(p[i * 3]);
                v[o + 1] = Float.floatToRawIntBits(p[i * 3 + 1]);
                v[o + 2] = Float.floatToRawIntBits(p[i * 3 + 2]);
                v[o + 3] = -1;
                v[o + 4] = Float.floatToRawIntBits(sp.getU(uv[i * 2]));
                v[o + 5] = Float.floatToRawIntBits(sp.getV(uv[i * 2 + 1]));
                v[o + 6] = 0;
                v[o + 7] = (((int) (n[0] * 127)) & 255) | ((((int) (n[1] * 127)) & 255) << 8) | ((((int) (n[2] * 127)) & 255) << 16);
            }
            out.add(new BakedQuad(v, -1, Direction.getNearest(n[0], n[1], n[2]), sp, true));
        }
        return out;
    }

    @Override
    public boolean useAmbientOcclusion() {
        return false;
    }

    @Override
    public boolean isGui3d() {
        return true;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return inner.getParticleIcon();
    }

    @Override
    public ItemTransforms getTransforms() {
        return inner.getTransforms();
    }

    @Override
    public ItemOverrides getOverrides() {
        return inner.getOverrides();
    }
}
