package com.yourname.radaraddon.cannon.giant.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.cannon.giant.GiantCasingBlockEntity;
import com.yourname.radaraddon.cannon.giant.GiantColumn;
import com.yourname.radaraddon.cannon.giant.GiantLayout;
import com.yourname.radaraddon.cannon.giant.GiantMaster;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * ROT-2b muzzle effects we draw ourselves (as approved in the showcase, user 11-17): per round a pixel star flash, a flame
 * tongue and a glow, fading over 0.12 s, and a shock ring expanding across the bore. Textures in
 * {@code textures/fx/rotary_giant/} (tools/ai/rotary/realgame/fx_textures.py.txt + the ring formula). Called by
 * {@link GiantRenderer} in the gun's axis frame (already turned to the gun's facing). Top-level class (render).
 */
public final class GiantFlash {
    static final ResourceLocation[] FLASH = new ResourceLocation[4];
    static final ResourceLocation TONGUE = tex("tongue"), GLOW = tex("glow"), RING = tex("ring");
    static final double LIFE = 0.12;
    static final int FULL = 0xF000F0;

    static {
        for (int i = 0; i < 4; i++) FLASH[i] = tex("flash_" + i);
    }

    private GiantFlash() {}

    static ResourceLocation tex(String n) {
        return new ResourceLocation("radaraddon", "textures/fx/rotary_giant/" + n + ".png");
    }

    static void draw(GiantCasingBlockEntity be, GiantLayout lay, PoseStack ps, MultiBufferSource buf, float pt, float yawDeg) {
        if (be.getLevel() == null || be.recentShots.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        long now = be.getLevel().getGameTime();
        Vec3 camWorld = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 rel = camWorld.subtract(Vec3.atCenterOf(be.getBlockPos()));
        double yr = Math.toRadians(yawDeg);                       // world -> gun axis frame (undo the renderer's yaw)
        Vector3f cp = new Vector3f((float) (rel.x * Math.cos(yr) - rel.z * Math.sin(yr)), (float) rel.y, (float) (rel.x * Math.sin(yr) + rel.z * Math.cos(yr)));
        Quaternionf cam = new Quaternionf().rotationY((float) -yr).mul(mc.getEntityRenderDispatcher().cameraOrientation());
        int fire = lay.feedDeg() + 180;
        double a = Math.toRadians(fire);
        Vector3f dir = new Vector3f(0, 0, -1);
        for (long[] s : be.recentShots) {
            double since = (now - s[0] + pt) / 20.0;
            if (since < 0 || since >= LIFE) continue;
            GiantColumn col = GiantClientHooks.column(lay, (int) s[1]);
            if (col == null) continue;
            Vector3f muzzle = new Vector3f((float) (GiantMaster.RB * Math.cos(a)), (float) (GiantMaster.RB * Math.sin(a)), (float) (-col.length() - 0.6));
            float k = (float) (1 - since / LIFE);
            double h = GiantClientHooks.hash(s[0] * 7 + s[1]);
            float size = (2.6f + 0.8f * (float) h) * (0.6f + 0.4f * k);
            Vector3f star = soft(new Vector3f(dir).mul(0.3f + 0.45f * size).add(muzzle), cp, 0.25f * size);
            billboard(ps, buf.getBuffer(RenderType.entityTranslucentEmissive(FLASH[(int) ((s[0] + s[1]) & 3)])), star, size, (float) (h * 6.28), cam,
                    1f, 1f, 1f, k);
            float gs = 6f + 1.5f * (float) h;
            billboard(ps, buf.getBuffer(RenderType.eyes(GLOW)), soft(new Vector3f(dir).mul(1.6f).add(muzzle), cp, 0.45f * gs), gs, 0, cam,
                    .8f * k, .55f * k, .28f * k, 1f);
            float len = (2.8f + 1.2f * (float) GiantClientHooks.hash(s[0] + 7)) * (0.5f + 0.5f * k);
            ribbon(ps, buf.getBuffer(RenderType.entityTranslucentEmissive(TONGUE)), new Vector3f(muzzle), new Vector3f(dir).mul(len).add(muzzle), 1.3f, cp, k);
            float rr = (float) (0.6 + 2.4 * (since / LIFE));
            ring(ps, buf.getBuffer(RenderType.entityTranslucentEmissive(RING)), new Vector3f(dir).mul(0.25f + 0.8f * (float) (since / LIFE)).add(muzzle), rr, k * 0.85f);
        }
    }

    static void billboard(PoseStack ps, VertexConsumer vc, Vector3f c, float size, float roll, Quaternionf cam, float r, float g, float b, float a) {
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        Quaternionf q = new Quaternionf(cam).rotateZ(roll);
        float h = size / 2;
        float[][] corner = {{-h, -h, 0, 1}, {h, -h, 1, 1}, {h, h, 1, 0}, {-h, h, 0, 0}};
        for (float[] e : corner) {
            Vector3f v = q.transform(new Vector3f(e[0], e[1], 0)).add(c);
            vc.vertex(m, v.x, v.y, v.z).color(r, g, b, a).uv(e[2], e[3]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL).normal(n, 0, 1, 0).endVertex();
        }
    }

    /** Flat ring across the bore (x-y plane), both sides. */
    static void ring(PoseStack ps, VertexConsumer vc, Vector3f c, float r, float a) {
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        float[][] q = {{-r, -r, 0, 1}, {r, -r, 1, 1}, {r, r, 1, 0}, {-r, r, 0, 0}};
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < 4; i++) {
                float[] e = q[pass == 0 ? i : 3 - i];
                vc.vertex(m, c.x + e[0], c.y + e[1], c.z).color(1f, 1f, 1f, a).uv(e[2], e[3]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL)
                        .normal(n, 0, 0, pass == 0 ? -1 : 1).endVertex();
            }
    }

    /** Moves a sprite centre toward the camera (so it does not cut into the barrels as a straight line). */
    static Vector3f soft(Vector3f c, Vector3f cam, float d) {
        Vector3f to = new Vector3f(cam).sub(c);
        float len = to.length();
        if (len < 1e-4f) return c;
        return to.mul(Math.min(d, Math.max(0, len - 0.3f)) / len).add(c);
    }

    static void ribbon(PoseStack ps, VertexConsumer vc, Vector3f a, Vector3f b, float w, Vector3f cam, float alpha) {
        Vector3f ax = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(ax).cross(new Vector3f(cam).sub(a));
        if (side.lengthSquared() < 1e-8) return;
        side.normalize().mul(w / 2);
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        Vector3f[] v = {new Vector3f(a).sub(side), new Vector3f(a).add(side), new Vector3f(b).add(side), new Vector3f(b).sub(side)};
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 4; i++)
            vc.vertex(m, v[i].x, v[i].y, v[i].z).color(1f, 1f, 1f, alpha).uv(uv[i][0], uv[i][1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL).normal(n, 0, 1, 0).endVertex();
        for (int i = 3; i >= 0; i--)
            vc.vertex(m, v[i].x, v[i].y, v[i].z).color(1f, 1f, 1f, alpha).uv(uv[i][0], uv[i][1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL).normal(n, 0, 1, 0).endVertex();
    }
}
