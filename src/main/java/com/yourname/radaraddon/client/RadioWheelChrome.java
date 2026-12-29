package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * 对讲机径向轮盘：半透明圆环带 / 细环 / 辐条 / 选中扇区。
 * 走 {@link GuiShaderSafeMesh} + {@code RenderType.gui()}。顶层类，禁止内部类型。
 */
public final class RadioWheelChrome {

	private RadioWheelChrome() {}

	public static void annulus(GuiGraphics g, float cx, float cy, float inner, float outer, int argb) {
		if (g == null || outer <= inner + 0.4f) return;
		int segs = Math.min(48, Math.max(24, (int) (outer * 0.28f)));
		float r = red(argb), gg = green(argb), b = blue(argb), a = alpha(argb);
		VertexConsumer vc = GuiShaderSafeMesh.quads(g);
		Matrix4f mat = g.pose().last().pose();
		for (int i = 0; i < segs; i++) {
			double a0 = (Math.PI * 2.0 * i) / segs;
			double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
			quadRing(vc, mat, cx, cy, inner, outer, a0, a1, r, gg, b, a);
		}
		GuiShaderSafeMesh.restoreAfterGuiMesh();
	}

	public static void wedge(GuiGraphics g, float cx, float cy, float inner, float outer,
			double a0, double a1, int argb) {
		if (g == null || outer <= inner + 0.4f) return;
		double span = a1 - a0;
		if (span < 1e-4) return;
		int segs = Math.min(24, Math.max(6, (int) Math.ceil(Math.abs(span) * 10.0)));
		float r = red(argb), gg = green(argb), b = blue(argb), a = alpha(argb);
		VertexConsumer vc = GuiShaderSafeMesh.quads(g);
		Matrix4f mat = g.pose().last().pose();
		for (int i = 0; i < segs; i++) {
			double t0 = a0 + span * i / segs;
			double t1 = a0 + span * (i + 1) / segs;
			quadRing(vc, mat, cx, cy, inner, outer, t0, t1, r, gg, b, a);
		}
		GuiShaderSafeMesh.restoreAfterGuiMesh();
	}

	public static void ring(GuiGraphics g, float cx, float cy, float radius, float thick, int argb) {
		if (radius < 1f || thick < 0.4f) return;
		float half = thick * 0.5f;
		annulus(g, cx, cy, Math.max(0.5f, radius - half), radius + half, argb);
	}

	public static void spoke(GuiGraphics g, float cx, float cy, float inner, float outer, double ang, int argb) {
		if (g == null) return;
		float c = (float) Math.cos(ang);
		float s = (float) Math.sin(ang);
		float nx = -s * 0.9f;
		float ny = c * 0.9f;
		float x0 = cx + c * inner;
		float y0 = cy + s * inner;
		float x1 = cx + c * outer;
		float y1 = cy + s * outer;
		float r = red(argb), gg = green(argb), b = blue(argb), a = alpha(argb);
		VertexConsumer vc = GuiShaderSafeMesh.quads(g);
		Matrix4f mat = g.pose().last().pose();
		GuiShaderSafeMesh.quad(vc, mat,
				x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny,
				r, gg, b, a);
		GuiShaderSafeMesh.restoreAfterGuiMesh();
	}

	public static void dot(GuiGraphics g, float cx, float cy, float r, int argb) {
		if (r < 0.4f) return;
		annulus(g, cx, cy, 0.2f, r, argb);
	}

	/** CS:GO 风简易矢量：BACK 箭头；其它 KIND 由 Overlay 走原版物品。 */
	public static void glyph(GuiGraphics g, int kind, float cx, float cy, float size, int argb) {
		if (g == null || size < 4f) return;
		float r = red(argb), gg = green(argb), b = blue(argb), a = alpha(argb);
		VertexConsumer vc = GuiShaderSafeMesh.quads(g);
		Matrix4f mat = g.pose().last().pose();
		float s = size * 0.5f;
		if (kind == 6) {
			tri(vc, mat, cx + s * 0.45f, cy - s * 0.55f, cx - s * 0.55f, cy, cx + s * 0.45f, cy + s * 0.55f, r, gg, b, a);
			bar(vc, mat, cx - s * 0.1f, cy - s * 0.16f, cx + s * 0.7f, cy + s * 0.16f, r, gg, b, a);
		} else {
			bar(vc, mat, cx - s * 0.08f, cy - s, cx + s * 0.08f, cy + s, r, gg, b, a);
			bar(vc, mat, cx - s, cy - s * 0.08f, cx + s, cy + s * 0.08f, r, gg, b, a);
		}
		GuiShaderSafeMesh.restoreAfterGuiMesh();
	}

    /** Top view, nose up. Uses the same GUI mesh as the radio wheel. */
    public static void aircraft(GuiGraphics g, int cx, int cy, int model, int color) {
        float r = red(color), v = green(color), b = blue(color), a = alpha(color);
        VertexConsumer vc = GuiShaderSafeMesh.quads(g);
        Matrix4f mat = g.pose().last().pose();
        if (model == 3 || model == 5) {
            int w = model == 5 ? 4 : 2;
            bar(vc, mat, cx - w, cy - 8, cx + w, cy + 4, r, v, b, a);
            bar(vc, mat, cx - 1, cy + 4, cx + 1, cy + 12, r, v, b, a);
            bar(vc, mat, cx - 4, cy + 10, cx + 4, cy + 11, r, v, b, a);
            for (int sign = -1; sign <= 1; sign += 2) {
                GuiShaderSafeMesh.quad(vc, mat, cx - 10, cy - 4 - 8 * sign, cx + 10, cy - 4 + 8 * sign,
                        cx + 10, cy - 2 + 8 * sign, cx - 10, cy - 2 - 8 * sign, r, v, b, a);
            }
        } else {
            int wing = model == 1 || model == 2 ? 10 : 13;
            tri(vc, mat, cx, cy - 13, cx + 2, cy - 4, cx - 2, cy - 4, r, v, b, a);
            bar(vc, mat, cx - 2, cy - 4, cx + 2, cy + 11, r, v, b, a);
            for (int side = -1; side <= 1; side += 2) {
                tri(vc, mat, cx, cy - 5, cx + wing * side, cy + 5, cx, cy + 3, r, v, b, a);
                tri(vc, mat, cx, cy + 5, cx + 6 * side, cy + 11, cx, cy + 10, r, v, b, a);
            }
        }
        GuiShaderSafeMesh.restoreAfterGuiMesh();
    }

	public static void item(GuiGraphics g, ItemStack stack, int cx, int cy) {
		if (g == null || stack == null || stack.isEmpty()) return;
		g.renderItem(stack, cx - 8, cy - 8);
	}

	private static void quadRing(VertexConsumer vc, Matrix4f mat, float cx, float cy,
			float inner, float outer, double a0, double a1,
			float r, float gg, float b, float a) {
		float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
		float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
		GuiShaderSafeMesh.quad(vc, mat,
				cx + c0 * inner, cy + s0 * inner,
				cx + c0 * outer, cy + s0 * outer,
				cx + c1 * outer, cy + s1 * outer,
				cx + c1 * inner, cy + s1 * inner,
				r, gg, b, a);
	}

	private static void tri(VertexConsumer vc, Matrix4f mat,
			float x0, float y0, float x1, float y1, float x2, float y2,
			float r, float gg, float b, float a) {
		GuiShaderSafeMesh.tri(vc, mat, x0, y0, x1, y1, x2, y2, r, gg, b, a);
	}

	private static void bar(VertexConsumer vc, Matrix4f mat,
			float x0, float y0, float x1, float y1,
			float r, float gg, float b, float a) {
		GuiShaderSafeMesh.quad(vc, mat, x0, y0, x1, y0, x1, y1, x0, y1, r, gg, b, a);
	}

	private static float alpha(int argb) {
		return ((argb >>> 24) & 255) / 255f;
	}

	private static float red(int argb) {
		return ((argb >>> 16) & 255) / 255f;
	}

	private static float green(int argb) {
		return ((argb >>> 8) & 255) / 255f;
	}

	private static float blue(int argb) {
		return (argb & 255) / 255f;
	}
}
