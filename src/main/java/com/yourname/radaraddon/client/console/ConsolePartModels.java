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
    public static void draw(ConsolePart part, PoseStack pose, VertexConsumer vc, ConsoleMeshVertices out,
                            int light, int overlay, int detail, boolean powered) {
        out.begin(vc, pose.last(), light, overlay);
        ConsolePartMeshCache.draw(part, detail, powered, out);
    }

    static String formatDigits(float val, int fmt) {
        return ConsolePartMesh.formatDigits(val, fmt);
    }
}
