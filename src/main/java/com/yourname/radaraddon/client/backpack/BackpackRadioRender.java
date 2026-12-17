package com.yourname.radaraddon.client.backpack;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.io.BufferedReader;
import java.util.Optional;

/** 背负电台网格的加载与出顶点（背上、物品图标共用）。客户端，顶层类。 */
public final class BackpackRadioRender {
    public static final ResourceLocation TEXTURE = new ResourceLocation(RadarAddonMod.MOD_ID, "textures/entity/backpack_radio.png");
    public static final ResourceLocation MESH = new ResourceLocation(RadarAddonMod.MOD_ID, "meshes/backpack_radio.obj");

    private static BackpackRadioMesh mesh;
    private static boolean failed;

    private BackpackRadioRender() {}

    // Vanilla buffer supports the full vertex call. Keep chained dispatch for
    // custom consumers (foil, outlines and shader wrappers). Reuse the third
    // transformed corner and transform each triangle normal only once.
    static void emit(float[] t, int n, Matrix4f pm, Matrix3f nm, VertexConsumer vc,
                     int light, int overlay, float r, float g, float b, float a) {
        var xyz = new org.joml.Vector4f();
        var normal = new org.joml.Vector3f();
        for (int i = 0; i < n; i++) {
            int o = i * BackpackRadioMesh.STRIDE;
            nm.transform(normal.set(t[o+15], t[o+16], t[o+17]));
            for (int q = o; q <= o+10; q += 5) {
                pm.transform(xyz.set(t[q], t[q+1], t[q+2], 1f));
                vc.vertex(xyz.x, xyz.y, xyz.z, r,g,b,a, t[q+3],t[q+4],overlay,light,normal.x,normal.y,normal.z);
            }
            vc.vertex(xyz.x, xyz.y, xyz.z, r,g,b,a, t[o+13],t[o+14],overlay,light,normal.x,normal.y,normal.z);
        }
    }

    /** 第一次用时从资源包读；读不到只记一次日志，之后不画。 */
    @Nullable
    public static BackpackRadioMesh mesh() {
        if (mesh != null || failed) return mesh;
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(MESH);
            if (res.isEmpty()) throw new IllegalStateException("missing " + MESH);
            try (BufferedReader r = res.get().openAsReader()) {
                mesh = BackpackRadioMesh.parse(r);
            }
            RadarAddonMod.LOGGER.info("[backpack-radio] mesh {} triangles", mesh.count);
        } catch (Exception e) {
            failed = true;
            RadarAddonMod.LOGGER.error("[backpack-radio] cannot load {}", MESH, e);
        }
        return mesh;
    }

    /**
     * 按网格原坐标出顶点（三角形重复第三点成四边形，配 QUADS 的实体 / 盔甲渲染类型）。
     * {@code icon} = 不画鞭状天线（物品格里放不下 1 格多高的天线）。
     */
    public static void draw(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay,
                            float r, float g, float b, float a, boolean icon) {
        BackpackRadioMesh m = mesh();
        if (m == null) return;
        Matrix4f pm = pose.pose();
        Matrix3f nm = pose.normal();
        float[] t = m.tris;
        int n = icon ? m.iconCount : m.count;
        if (vc.getClass() == com.mojang.blaze3d.vertex.BufferBuilder.class) {
            emit(t, n, pm, nm, vc, light, overlay, r, g, b, a);
            return;
        }
        for (int i = 0; i < n; i++) {
            int o = i * BackpackRadioMesh.STRIDE;
            float nx = t[o + 15], ny = t[o + 16], nz = t[o + 17];
            for (int k = 0; k < 4; k++) {
                int q = o + Math.min(k, 2) * 5;
                vc.vertex(pm, t[q], t[q + 1], t[q + 2]).color(r, g, b, a).uv(t[q + 3], t[q + 4])
                        .overlayCoords(overlay).uv2(light).normal(nm, nx, ny, nz).endVertex();
            }
        }
    }
}
