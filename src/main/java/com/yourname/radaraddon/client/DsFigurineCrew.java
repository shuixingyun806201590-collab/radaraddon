package com.yourname.radaraddon.client;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.deadlystrike.DsFigurineBakePacket;
import com.yourname.radaraddon.deadlystrike.DsFigurineBlockEntity;
import com.yourname.radaraddon.deadlystrike.DsFigurineShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 手办上的玩家。用皮肤贴图画一个小人，不碰全局 Tesselator。 */
public final class DsFigurineCrew {

	private static final Map<Long, DsFigurineCrewMesh> LIVE = new HashMap<>();
	private static final float TEX = 64f;

	private DsFigurineCrew() {
	}

	public static void draw(PoseStack pose, DsFigurineBlockEntity be) {
		if (pose == null || be == null || be.crewCount <= 0 || be.crewX == null) {
			return;
		}
		long key = be.getBlockPos().asLong();
		DsFigurineCrewMesh mesh = LIVE.get(key);
		if (mesh == null || mesh.revision != be.revision) {
			if (mesh != null) {
				mesh.close();
			}
			mesh = build(be);
			if (mesh == null) {
				LIVE.remove(key);
				return;
			}
			LIVE.put(key, mesh);
		}
		if (mesh.buffers == null) {
			return;
		}
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		RenderSystem.disableCull();
		RenderSystem.disableBlend();
		RenderSystem.setShader(GameRenderer::getPositionTexShader);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		for (int i = 0; i < mesh.buffers.length; i++) {
			VertexBuffer buffer = mesh.buffers[i];
			ResourceLocation skin = mesh.skins[i];
			if (buffer == null || skin == null) {
				continue;
			}
			RenderSystem.setShaderTexture(0, skin);
			buffer.bind();
			try {
				buffer.drawWithShader(pose.last().pose(), RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
			} catch (Throwable ignored) {
			} finally {
				VertexBuffer.unbind();
			}
		}
		RenderSystem.enableCull();
	}

	/** 光影开着时走实体管线，皮肤贴图带法线和方块光。不调用 setShader。 */
	public static void drawLit(PoseStack pose, MultiBufferSource buffers, int light, DsFigurineBlockEntity be) {
		if (pose == null || buffers == null || be == null || be.crewCount <= 0 || be.crewX == null) {
			return;
		}
		int n = Math.min(be.crewCount, DsFigurineBakePacket.CREW_MAX);
		if (be.crewMost == null || be.crewLeast == null || be.crewY == null || be.crewZ == null) {
			return;
		}
		n = Math.min(n, Math.min(be.crewMost.length, Math.min(be.crewLeast.length, be.crewX.length)));
		if (n <= 0) {
			return;
		}
		int span = Math.max(be.spanX, Math.max(be.spanY, be.spanZ));
		if (span < 1) {
			span = 1;
		}
		float pix = 0.70f / span;
		float ox = (be.spanX - 1) * 0.5f;
		float oz = (be.spanZ - 1) * 0.5f;
		Matrix4f mat = pose.last().pose();
		Matrix3f nm = pose.last().normal();
		for (int i = 0; i < n; i++) {
			UUID id = new UUID(be.crewMost[i], be.crewLeast[i]);
			boolean[] slim = new boolean[1];
			ResourceLocation skin = skinOf(id, slim);
			if (skin == null) {
				continue;
			}
			float yaw = be.crewYaw != null && i < be.crewYaw.length ? be.crewYaw[i] : 0f;
			VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(skin));
			personLit(vc, mat, nm, light, be.crewX[i], be.crewY[i], be.crewZ[i], yaw, pix, ox, oz, slim[0]);
		}
	}

	public static void drop(long key) {
		DsFigurineCrewMesh mesh = LIVE.remove(key);
		if (mesh != null) {
			mesh.close();
		}
	}

	public static void clear() {
		for (DsFigurineCrewMesh mesh : LIVE.values()) {
			if (mesh != null) {
				mesh.close();
			}
		}
		LIVE.clear();
	}

	private static DsFigurineCrewMesh build(DsFigurineBlockEntity be) {
		int n = Math.min(be.crewCount, DsFigurineBakePacket.CREW_MAX);
		if (be.crewMost == null || be.crewLeast == null || be.crewX == null || be.crewY == null || be.crewZ == null) {
			return null;
		}
		n = Math.min(n, Math.min(be.crewMost.length, Math.min(be.crewLeast.length, be.crewX.length)));
		if (n <= 0) {
			return null;
		}
		int span = Math.max(be.spanX, Math.max(be.spanY, be.spanZ));
		if (span < 1) {
			span = 1;
		}
		float pix = 0.70f / span;
		float ox = (be.spanX - 1) * 0.5f;
		float oz = (be.spanZ - 1) * 0.5f;
		VertexBuffer[] buffers = new VertexBuffer[n];
		ResourceLocation[] skins = new ResourceLocation[n];
		int made = 0;
		for (int i = 0; i < n; i++) {
			UUID id = new UUID(be.crewMost[i], be.crewLeast[i]);
			boolean[] slim = new boolean[1];
			ResourceLocation skin = skinOf(id, slim);
			float yaw = be.crewYaw != null && i < be.crewYaw.length ? be.crewYaw[i] : 0f;
			BufferBuilder buf = new BufferBuilder(4096);
			try {
				buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
				person(buf, be.crewX[i], be.crewY[i], be.crewZ[i], yaw, pix, ox, oz, slim[0]);
				VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
				vb.bind();
				vb.upload(buf.end());
				VertexBuffer.unbind();
				buffers[made] = vb;
				skins[made] = skin;
				made++;
			} catch (Throwable ex) {
				try {
					buf.discard();
				} catch (Throwable ignored) {
				}
				VertexBuffer.unbind();
			}
		}
		if (made <= 0) {
			return null;
		}
		if (made < n) {
			VertexBuffer[] cutB = new VertexBuffer[made];
			ResourceLocation[] cutS = new ResourceLocation[made];
			System.arraycopy(buffers, 0, cutB, 0, made);
			System.arraycopy(skins, 0, cutS, 0, made);
			buffers = cutB;
			skins = cutS;
		}
		// #region agent log
		com.yourname.radaraddon.deadlystrike.DsNdjson.log("L", "DsFigurineCrew.build", "crew-mesh",
				"{\"n\":" + made + ",\"rev\":" + be.revision + "}");
		// #endregion
		return new DsFigurineCrewMesh(buffers, skins, be.revision);
	}

	private static ResourceLocation skinOf(UUID id, boolean[] slim) {
		Minecraft mc = Minecraft.getInstance();
		slim[0] = false;
		try {
			if (mc.getConnection() != null) {
				PlayerInfo info = mc.getConnection().getPlayerInfo(id);
				if (info != null && info.getSkinLocation() != null) {
					slim[0] = "slim".equals(info.getModelName());
					return info.getSkinLocation();
				}
			}
		} catch (Throwable ignored) {
		}
		try {
			GameProfile profile = new GameProfile(id, null);
			MinecraftProfileTexture tex = mc.getSkinManager().getInsecureSkinInformation(profile)
					.get(MinecraftProfileTexture.Type.SKIN);
			if (tex != null && "slim".equals(tex.getMetadata("model"))) {
				slim[0] = true;
			}
			ResourceLocation loc = mc.getSkinManager().getInsecureSkinLocation(profile);
			if (loc != null) {
				return loc;
			}
		} catch (Throwable ignored) {
		}
		return DefaultPlayerSkin.getDefaultSkin(id);
	}

	private static void person(BufferBuilder buf, float rx, float ry, float rz, float yaw,
			float pix, float ox, float oz, boolean slim) {
		float cos = (float) Math.cos(Math.toRadians(yaw));
		float sin = (float) Math.sin(Math.toRadians(yaw));
		float px = (rx - ox) * pix;
		float py = ry * pix;
		float pz = (rz - oz) * pix;
		float u = pix / DsFigurineShape.UNIT * 0.9f;
		box(buf, px, py, pz, cos, sin, -4f, 0f, -2f, 4f, 12f, 2f, u, 0, 16, 4, 12, 4);
		box(buf, px, py, pz, cos, sin, 0f, 0f, -2f, 4f, 12f, 2f, u, 16, 48, 4, 12, 4);
		box(buf, px, py, pz, cos, sin, -4f, 12f, -2f, 8f, 12f, 4f, u, 16, 16, 8, 12, 4);
		box(buf, px, py, pz, cos, sin, -4f, 24f, -4f, 8f, 8f, 8f, u, 0, 0, 8, 8, 8);
		float arm = slim ? 3f : 4f;
		int armU = slim ? 40 : 40;
		box(buf, px, py, pz, cos, sin, -4f - arm, 12f, -2f, arm, 12f, 4f, u, armU, 16, arm, 12, 4);
		box(buf, px, py, pz, cos, sin, 4f, 12f, -2f, arm, 12f, 4f, u, 32, 48, arm, 12, 4);
	}

	/** 皮肤盒。坐标以像素计，Y 向上，朝向是局部 +Z。 */
	private static void box(BufferBuilder buf, float px, float py, float pz, float cos, float sin,
			float x, float y, float z, float sx, float sy, float sz, float unit,
			float tu, float tv, float tw, float th, float td) {
		float x1 = x * unit;
		float y1 = y * unit;
		float z1 = z * unit;
		float x2 = (x + sx) * unit;
		float y2 = (y + sy) * unit;
		float z2 = (z + sz) * unit;
		face(buf, px, py, pz, cos, sin, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1,
				tu + td, tv + td, tu + td + tw, tv + td + th);
		face(buf, px, py, pz, cos, sin, x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2,
				tu + td + tw + td, tv + td, tu + td + tw + td + tw, tv + td + th);
		face(buf, px, py, pz, cos, sin, x1, y2, z1, x2, y2, z1, x2, y2, z2, x1, y2, z2,
				tu + td + tw, tv, tu + td + tw + tw, tv + td);
		face(buf, px, py, pz, cos, sin, x1, y1, z2, x2, y1, z2, x2, y1, z1, x1, y1, z1,
				tu + td + tw, tv + td, tu + td + tw + tw, tv);
		face(buf, px, py, pz, cos, sin, x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2,
				tu, tv + td, tu + td, tv + td + th);
		face(buf, px, py, pz, cos, sin, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1,
				tu + td + tw, tv + td, tu + td + tw + td, tv + td + th);
	}

	private static void face(BufferBuilder buf, float px, float py, float pz, float cos, float sin,
			float x1, float y1, float z1, float x2, float y2, float z2,
			float x3, float y3, float z3, float x4, float y4, float z4,
			float u0, float v0, float u1, float v1) {
		put(buf, px, py, pz, cos, sin, x1, y1, z1, u0 / TEX, v1 / TEX);
		put(buf, px, py, pz, cos, sin, x2, y2, z2, u1 / TEX, v1 / TEX);
		put(buf, px, py, pz, cos, sin, x3, y3, z3, u1 / TEX, v0 / TEX);
		put(buf, px, py, pz, cos, sin, x4, y4, z4, u0 / TEX, v0 / TEX);
	}

	private static void put(BufferBuilder buf, float px, float py, float pz, float cos, float sin,
			float x, float y, float z, float u, float v) {
		float lz = -z;
		float wx = x * cos - lz * sin;
		float wz = x * sin + lz * cos;
		buf.vertex(px + wx, py + y, pz + wz).uv(u, v).endVertex();
	}

	private static void personLit(VertexConsumer vc, Matrix4f mat, Matrix3f nm, int light,
			float rx, float ry, float rz, float yaw, float pix, float ox, float oz, boolean slim) {
		float cos = (float) Math.cos(Math.toRadians(yaw));
		float sin = (float) Math.sin(Math.toRadians(yaw));
		float px = (rx - ox) * pix;
		float py = ry * pix;
		float pz = (rz - oz) * pix;
		float u = pix / DsFigurineShape.UNIT * 0.9f;
		boxLit(vc, mat, nm, light, px, py, pz, cos, sin, -4f, 0f, -2f, 4f, 12f, 2f, u, 0, 16, 4, 12, 4);
		boxLit(vc, mat, nm, light, px, py, pz, cos, sin, 0f, 0f, -2f, 4f, 12f, 2f, u, 16, 48, 4, 12, 4);
		boxLit(vc, mat, nm, light, px, py, pz, cos, sin, -4f, 12f, -2f, 8f, 12f, 4f, u, 16, 16, 8, 12, 4);
		boxLit(vc, mat, nm, light, px, py, pz, cos, sin, -4f, 24f, -4f, 8f, 8f, 8f, u, 0, 0, 8, 8, 8);
		float arm = slim ? 3f : 4f;
		boxLit(vc, mat, nm, light, px, py, pz, cos, sin, -4f - arm, 12f, -2f, arm, 12f, 4f, u, 40, 16, arm, 12, 4);
		boxLit(vc, mat, nm, light, px, py, pz, cos, sin, 4f, 12f, -2f, arm, 12f, 4f, u, 32, 48, arm, 12, 4);
	}

	private static void boxLit(VertexConsumer vc, Matrix4f mat, Matrix3f nm, int light,
			float px, float py, float pz, float cos, float sin,
			float x, float y, float z, float sx, float sy, float sz, float unit,
			float tu, float tv, float tw, float th, float td) {
		float x1 = x * unit;
		float y1 = y * unit;
		float z1 = z * unit;
		float x2 = (x + sx) * unit;
		float y2 = (y + sy) * unit;
		float z2 = (z + sz) * unit;
		faceLit(vc, mat, nm, light, px, py, pz, cos, sin, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1,
				tu + td, tv + td, tu + td + tw, tv + td + th, 0f, 0f, -1f);
		faceLit(vc, mat, nm, light, px, py, pz, cos, sin, x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2,
				tu + td + tw + td, tv + td, tu + td + tw + td + tw, tv + td + th, 0f, 0f, 1f);
		faceLit(vc, mat, nm, light, px, py, pz, cos, sin, x1, y2, z1, x2, y2, z1, x2, y2, z2, x1, y2, z2,
				tu + td + tw, tv, tu + td + tw + tw, tv + td, 0f, 1f, 0f);
		faceLit(vc, mat, nm, light, px, py, pz, cos, sin, x1, y1, z2, x2, y1, z2, x2, y1, z1, x1, y1, z1,
				tu + td + tw, tv + td, tu + td + tw + tw, tv, 0f, -1f, 0f);
		faceLit(vc, mat, nm, light, px, py, pz, cos, sin, x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2,
				tu, tv + td, tu + td, tv + td + th, -1f, 0f, 0f);
		faceLit(vc, mat, nm, light, px, py, pz, cos, sin, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1,
				tu + td + tw, tv + td, tu + td + tw + td, tv + td + th, 1f, 0f, 0f);
	}

	private static void faceLit(VertexConsumer vc, Matrix4f mat, Matrix3f nm, int light,
			float px, float py, float pz, float cos, float sin,
			float x1, float y1, float z1, float x2, float y2, float z2,
			float x3, float y3, float z3, float x4, float y4, float z4,
			float u0, float v0, float u1, float v1, float nx, float ny, float nz) {
		putLit(vc, mat, nm, light, px, py, pz, cos, sin, x1, y1, z1, u0 / TEX, v1 / TEX, nx, ny, nz);
		putLit(vc, mat, nm, light, px, py, pz, cos, sin, x2, y2, z2, u1 / TEX, v1 / TEX, nx, ny, nz);
		putLit(vc, mat, nm, light, px, py, pz, cos, sin, x3, y3, z3, u1 / TEX, v0 / TEX, nx, ny, nz);
		putLit(vc, mat, nm, light, px, py, pz, cos, sin, x4, y4, z4, u0 / TEX, v0 / TEX, nx, ny, nz);
	}

	private static void putLit(VertexConsumer vc, Matrix4f mat, Matrix3f nm, int light,
			float px, float py, float pz, float cos, float sin,
			float x, float y, float z, float u, float v, float nx, float ny, float nz) {
		float lz = -z;
		float wx = x * cos - lz * sin;
		float wz = x * sin + lz * cos;
		float nlz = -nz;
		float nxw = nx * cos - nlz * sin;
		float nzw = nx * sin + nlz * cos;
		vc.vertex(mat, px + wx, py + y, pz + wz).color(255, 255, 255, 255).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, nxw, ny, nzw).endVertex();
	}
}
