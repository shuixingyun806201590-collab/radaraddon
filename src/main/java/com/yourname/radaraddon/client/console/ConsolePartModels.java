package com.yourname.radaraddon.client.console;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.console.ConsolePart;

/**
 * 部件渲染入口（PL-008 A3）：几何在纯类 {@link ConsolePartMesh}（A+ 3D 带贴图 UV），这里只把它接到 BER 的
 * {@code VertexConsumer}（经 {@link ConsolePartMeshCache}：状态不变只回放顶点）。一块面板的全部部件共用一个 {@link ConsoleMeshVertices} 与一个缓冲（一次批画，无 draw call 切换）。
 */
public final class ConsolePartModels {

    private ConsolePartModels() {}

    /**
     * @param pose    已变换到部件左下角、单位 = 1 格的 PoseStack
     * @param powered 面板是否有核心（无 → 压暗 55%，灯不亮）
     */
    public static void draw(ConsolePart part, net.minecraft.core.BlockPos pos, PoseStack pose, VertexConsumer vc, ConsoleMeshVertices out,
                            int light, int overlay, int detail, boolean powered) {
        out.begin(vc, pose.last(), light, overlay);
        if ("annunciator".equals(part.type.id) && part.state.getBoolean("Blink") && part.state.getBoolean("On")) {
            // 闪烁：2 Hz，暗相用 On=false 的缓存网格（两种状态各缓存一份）
            if ((System.currentTimeMillis() / 250L) % 2L == 1L) {
                net.minecraft.nbt.CompoundTag dark = part.state.copy();
                dark.putBoolean("On", false);
                ConsolePartMeshCache.draw(part.type, part.w, part.h, dark, detail, powered, out);
                return;
            }
        }
        if ("buzzer".equals(part.type.id) && powered && part.state.getBoolean("On")) ConsoleBuzzerSounds.note(pos, part.cell, part.state.getByte("Tone"));
        ConsolePartMeshCache.draw(part, detail, powered, out);
    }

    static String formatDigits(float val, int fmt) {
        return ConsolePartMesh.formatDigits(val, fmt);
    }
}
