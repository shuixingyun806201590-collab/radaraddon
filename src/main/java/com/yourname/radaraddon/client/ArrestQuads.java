package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * AG-1 渲染小工具（客户端，顶层类）：沿线段画细长方盒（钢索、弓形支架）、画单面发光方片（透镜灯）。
 * 顶点格式按方块层（{@code RenderType.cutout()}：位置、颜色、UV、光照、法线），贴图取方块图集里的 {@code radaraddon:block/arrest} 的某一格。
 */
public final class ArrestQuads {
	public static final ResourceLocation TEX = new ResourceLocation("radaraddon", "block/arrest");
	/** 贴图 128×64，8×4 格（art/arrest/texture.py）；钢索 / 弓形支架 / 白光片在第几格（tools/ai/test_arrest_assets.py 核对）。 */
	public static final int TEX_W = 128, TEX_H = 64, COLS = 8;
	public static final int TILE_CABLE = 3, TILE_SUPPORT = 4, TILE_LIGHT = 11;

	private ArrestQuads() {}

	public static TextureAtlasSprite sprite() {
		return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(TEX);
	}

	/** 第 tile 格内 (u, v) px（0..16）→ 图集 UV。 */
	public static float u(TextureAtlasSprite s, int tile, double px) {
		return s.getU(((tile % COLS) * 16 + px) * 16.0 / TEX_W);
	}

	public static float v(TextureAtlasSprite s, int tile, double px) {
		return s.getV(((tile / COLS) * 16 + px) * 16.0 / TEX_H);
	}

	/** 从 a 到 b 的方截面细盒（半宽 hw，单位 m，本地坐标），四个侧面，贴第 tile 格。 */
	public static void beam(VertexConsumer vc, PoseStack ms, Vec3 a, Vec3 b, double hw, int tile, int light, int argb) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len < 1e-4) return;
		d = d.scale(1.0 / len);
		Vec3 up = Math.abs(d.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 s1 = d.cross(up).normalize().scale(hw), s2 = s1.cross(d).normalize().scale(hw);
		Vec3[] off = {s1.add(s2), s1.subtract(s2), s1.scale(-1).subtract(s2), s1.scale(-1).add(s2)};
		TextureAtlasSprite sp = sprite();
		float u0 = u(sp, tile, 0), u1 = u(sp, tile, 16), v0 = v(sp, tile, 0), v1 = v(sp, tile, Math.min(16.0, 2.0 + len * 4.0));
		for (int i = 0; i < 4; i++) {
			Vec3 o0 = off[i], o1 = off[(i + 1) % 4];
			Vec3 n = o0.add(o1).normalize();
			quad(vc, ms, a.add(o0), a.add(o1), b.add(o1), b.add(o0), n, u0, v0, u1, v1, light, argb);
		}
	}

	/** 单面方片（四点逆时针朝 n），贴第 tile 格整格。 */
	public static void face(VertexConsumer vc, PoseStack ms, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, Vec3 n, int tile, int light, int argb) {
		TextureAtlasSprite sp = sprite();
		quad(vc, ms, p0, p1, p2, p3, n, u(sp, tile, 1), v(sp, tile, 1), u(sp, tile, 15), v(sp, tile, 15), light, argb);
	}

	private static void quad(VertexConsumer vc, PoseStack ms, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, Vec3 n, float u0, float v0, float u1,
			float v1, int light, int argb) {
		Matrix4f m = ms.last().pose();
		Matrix3f nm = ms.last().normal();
		int a = (argb >>> 24) & 255, r = (argb >>> 16) & 255, g = (argb >>> 8) & 255, bl = argb & 255;
		// 两面都画（方块层开背面剔除，细钢索 / 灯片不想为绕序操心）
		vert(vc, m, nm, p0, u0, v0, r, g, bl, a, light, n);
		vert(vc, m, nm, p1, u1, v0, r, g, bl, a, light, n);
		vert(vc, m, nm, p2, u1, v1, r, g, bl, a, light, n);
		vert(vc, m, nm, p3, u0, v1, r, g, bl, a, light, n);
		Vec3 nn = n.scale(-1);
		vert(vc, m, nm, p3, u0, v1, r, g, bl, a, light, nn);
		vert(vc, m, nm, p2, u1, v1, r, g, bl, a, light, nn);
		vert(vc, m, nm, p1, u1, v0, r, g, bl, a, light, nn);
		vert(vc, m, nm, p0, u0, v0, r, g, bl, a, light, nn);
	}

	private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 p, float u, float v, int r, int g, int b, int a, int light,
			Vec3 n) {
		vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a).uv(u, v).uv2(light)
				.normal(nm, (float) n.x, (float) n.y, (float) n.z).endVertex();
	}
}
