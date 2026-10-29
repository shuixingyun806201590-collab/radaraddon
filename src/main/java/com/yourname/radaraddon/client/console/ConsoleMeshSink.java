package com.yourname.radaraddon.client.console;

/**
 * 操作台 3D 网格的输出端（PL-008 A3，纯接口）：每 4 次 {@link #vertex} = 一个四边形（逆时针，从外看）。
 * 游戏里由 {@link ConsoleMeshVertices} 接到一个 {@code VertexConsumer}（方块图集，一次批画）；测试 / 离线预览接计数器或光栅器。
 */
public interface ConsoleMeshSink {

    /**
     * @param sprite 贴图（{@link ConsolePartSprite#ordinal()}）
     * @param u,v    贴图内坐标，0..16（与 {@code TextureAtlasSprite.getU/getV} 相同约定）
     * @param argb   顶点色（乘到贴图上；未通电压暗已乘进去）
     * @param glow   自发光（灯亮、表头数码）：游戏里用满亮度光照
     */
    void vertex(int sprite, float x, float y, float z, float u, float v, float nx, float ny, float nz, int argb, boolean glow);
}
