package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.client.model.data.ModelData;

import java.util.HashMap;
import java.util.Map;

/**
 * User 11-18 ("药包和炮弹模型就适配用 cbc 及其附属 mod 的模型"): a round in the carousel / on the lift tray is drawn with the
 * stored item's own model - a block item (CBC shells and cartridges, and any CBC add-on's, are blocks) as its block lying with
 * FACING north (the nose along -z), anything else as its item model laid flat. Fitted into the cell's box from the model's
 * measured bounds (once per state), bottom on y = 0, centred on x / z. Draws into the given buffer. Client only, top-level.
 */
public final class CrewRoundDraw {
    private CrewRoundDraw() {}

    /** Model bounds per block state, in block units: minX, minY, minZ, maxX, maxY, maxZ (render thread). */
    private static final Map<BlockState, float[]> BOUNDS = new HashMap<>();

    /** {@code s} lying along -z, inside {@code len} (z) x {@code wid} (x) x {@code hgt} (y), centred on x / z, bottom at 0. */
    public static void draw(ItemStack s, PoseStack pose, MultiBufferSource buf, int light, int overlay, float len, float wid, float hgt) {
        if (s == null || s.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        pose.pushPose();
        if (s.getItem() instanceof BlockItem bi) {
            BlockState st = lying(bi.getBlock().defaultBlockState());
            float[] b = BOUNDS.computeIfAbsent(st, CrewRoundDraw::measure);
            float dx = Math.max(1e-3f, b[3] - b[0]), dy = Math.max(1e-3f, b[4] - b[1]), dz = Math.max(1e-3f, b[5] - b[2]);
            float k = Math.min(len / dz, Math.min(wid / dx, hgt / dy));
            pose.scale(k, k, k);
            pose.translate(-(b[0] + b[3]) / 2f, -b[1], -(b[2] + b[5]) / 2f);
            mc.getBlockRenderer().renderSingleBlock(st, pose, buf, light, overlay, ModelData.EMPTY, null);
        } else {
            float k = Math.min(len, wid * 2f);
            pose.translate(0, Math.min(hgt, 0.05f) / 2f, 0);
            pose.mulPose(Axis.XP.rotationDegrees(90f));
            pose.scale(k, k, k);
            mc.getItemRenderer().renderStatic(s, ItemDisplayContext.FIXED, light, overlay, pose, buf, mc.level, 0);
        }
        pose.popPose();
    }

    /**
     * User 11-18: {@code s} at its REAL model size (no shrink-to-fit) lying nose -z, centred on x / z, bottom at y = 0. Block
     * items as their block (FACING north), other items as their item model laid flat at half a block.
     */
    public static void drawReal(ItemStack s, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        if (s == null || s.isEmpty()) return;
        float[] z = size(s);
        draw(s, pose, buf, light, overlay, z[0], z[1], z[2]);
    }

    /** The round's real size lying: {length along z, width x, height y} (block units). */
    public static float[] size(ItemStack s) {
        if (s == null || s.isEmpty()) return new float[]{0, 0, 0};
        if (!(s.getItem() instanceof BlockItem bi)) return new float[]{0.5f, 0.25f, 0.05f};
        float[] b = BOUNDS.computeIfAbsent(lying(bi.getBlock().defaultBlockState()), CrewRoundDraw::measure);
        return new float[]{Math.max(1e-3f, b[5] - b[2]), Math.max(1e-3f, b[3] - b[0]), Math.max(1e-3f, b[4] - b[1])};
    }

    /** The state lying nose -z: FACING / HORIZONTAL_FACING north when the block has one, else its default. */
    static BlockState lying(BlockState st) {
        if (st.hasProperty(BlockStateProperties.FACING)) return st.setValue(BlockStateProperties.FACING, Direction.NORTH);
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return st.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        return st;
    }

    /** The baked model's vertex bounds (block format: 8 ints a vertex, x / y / z floats first); a full block when it has no quads. */
    private static float[] measure(BlockState st) {
        BakedModel m = Minecraft.getInstance().getBlockRenderer().getBlockModel(st);
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        RandomSource r = RandomSource.create(42);
        Direction[] sides = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
        boolean any = false;
        for (Direction d : sides) {
            for (BakedQuad q : m.getQuads(st, d, r, ModelData.EMPTY, null)) {
                int[] v = q.getVertices();
                int stride = v.length / 4;
                for (int i = 0; i + 2 < v.length; i += stride) {
                    float x = Float.intBitsToFloat(v[i]), y = Float.intBitsToFloat(v[i + 1]), z = Float.intBitsToFloat(v[i + 2]);
                    b[0] = Math.min(b[0], x); b[1] = Math.min(b[1], y); b[2] = Math.min(b[2], z);
                    b[3] = Math.max(b[3], x); b[4] = Math.max(b[4], y); b[5] = Math.max(b[5], z);
                    any = true;
                }
            }
        }
        return any ? b : new float[]{0, 0, 0, 1, 1, 1};
    }
}
