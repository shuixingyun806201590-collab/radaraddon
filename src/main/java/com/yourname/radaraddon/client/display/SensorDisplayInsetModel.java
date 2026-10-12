package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.SensorDisplayBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/**
 * 按 {@link SensorDisplayBlock#INSET} 把已烘焙墙屏沿朝向反向（格内）平移。独立顶层类。
 */
public final class SensorDisplayInsetModel implements BakedModel {

    private final BakedModel inner;

    public SensorDisplayInsetModel(BakedModel inner) {
        this.inner = inner;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
        return shift(inner.getQuads(state, side, rand), state);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData data, @Nullable RenderType type) {
        return shift(inner.getQuads(state, side, rand, data, type), state);
    }

    private static List<BakedQuad> shift(List<BakedQuad> src, @Nullable BlockState state) {
        int px = SensorDisplayBlock.insetPx(state);
        if (px <= 0 || src == null || src.isEmpty()) return src;
        Direction facing = state != null && state.hasProperty(SensorDisplayBlock.FACING)
                ? state.getValue(SensorDisplayBlock.FACING) : Direction.NORTH;
        Direction into = facing.getOpposite();
        float dx = into.getStepX() * (px / 16.0f);
        float dy = into.getStepY() * (px / 16.0f);
        float dz = into.getStepZ() * (px / 16.0f);
        List<BakedQuad> out = new ArrayList<>(src.size());
        for (BakedQuad q : src) {
            out.add(shift(q, dx, dy, dz));
        }
        return out;
    }

    private static BakedQuad shift(BakedQuad q, float dx, float dy, float dz) {
        int[] v = q.getVertices().clone();
        for (int i = 0; i < 4; i++) {
            int o = i * 8;
            if (dx != 0f) {
                v[o] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o]) + dx);
            }
            if (dy != 0f) {
                v[o + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o + 1]) + dy);
            }
            if (dz != 0f) {
                v[o + 2] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o + 2]) + dz);
            }
        }
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade());
    }

    @Override
    public boolean useAmbientOcclusion() {
        return inner.useAmbientOcclusion();
    }

    @Override
    public boolean isGui3d() {
        return inner.isGui3d();
    }

    @Override
    public boolean usesBlockLight() {
        return inner.usesBlockLight();
    }

    @Override
    public boolean isCustomRenderer() {
        return inner.isCustomRenderer();
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return inner.getParticleIcon();
    }

    @Override
    public ItemOverrides getOverrides() {
        return inner.getOverrides();
    }

    @Override
    public ItemTransforms getTransforms() {
        return inner.getTransforms();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        return inner.getRenderTypes(state, rand, data);
    }
}
