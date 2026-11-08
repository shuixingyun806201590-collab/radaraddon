package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 登陆仓第一人称内壁（已改由炮弹方块空心模型承担）。自有 mesh，不碰 FAR_MESH / 全局 Tesselator。禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class NavalLandingPodCabinMesh {

	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("landing_pod_cabin", 32768);
	private static final ResourceLocation STEEL =
			new ResourceLocation(RadarAddonMod.MOD_ID, "textures/block/naval_cannon/ap_shot.png");

	private static final float HX = 0.50f;
	private static final float HY = 0.44f;
	private static final float HZ = 0.58f;
	private static final float WIN_X = HX * 0.70f;
	private static final float WIN_Y = HY * 0.55f;

	private NavalLandingPodCabinMesh() {}

	private static boolean overlayCabin() {
		return false;
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
			return;
		}
		if (!overlayCabin()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.options == null) {
			return;
		}
		if (mc.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) {
			return;
		}
		NavalLandingPodProjectile pod = NavalLandingPodCabinClient.pod();
		if (pod == null) {
			return;
		}
		if (!MESH.tryEnter()) {
			return;
		}
		float pt = (float) event.getPartialTick();
		double cx = Mth.lerp(pt, pod.xo, pod.getX());
		double cy = Mth.lerp(pt, pod.yo, pod.getY()) + pod.getBbHeight() * 0.5;
		double cz = Mth.lerp(pt, pod.zo, pod.getZ());
		float yaw = Mth.rotLerp(pt, pod.yRotO, pod.getYRot());
		float pitch = Mth.lerp(pt, pod.xRotO, pod.getXRot());
		Vec3 cam = event.getCamera().getPosition();
		int phase = NavalLandingPodCabinClient.phase();
		float dim = phase == NavalLandingPodCabinClient.PHASE_TUBE ? 0.55f
				: (phase == NavalLandingPodCabinClient.PHASE_LAND ? 0.92f : 0.78f);

		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		try {
			pose.translate(cx - cam.x, cy - cam.y, cz - cam.z);
			pose.mulPose(Axis.YP.rotationDegrees(yaw));
			pose.mulPose(Axis.XP.rotationDegrees(-pitch));
			Matrix4f mat = pose.last().pose();

			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(true);
			RenderSystem.disableCull();
			RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
			RenderSystem.setShaderTexture(0, STEEL);
			RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

			BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
			drawCabin(buf, mat, dim, phase);
			MESH.drawIfBuilding();

			RenderSystem.setShader(GameRenderer::getPositionColorShader);
			RenderSystem.depthMask(false);
			buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			drawGlassAndAccents(buf, mat, dim, phase, pt, pod);
			MESH.drawIfBuilding();
		} catch (Throwable t) {
			MESH.discardQuiet();
		} finally {
			try {
				RenderSystem.depthMask(true);
				RenderSystem.enableCull();
				RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
				pose.popPose();
			} catch (Throwable ignored) {
			}
			MESH.exit();
		}
	}

	private static void drawCabin(BufferBuilder buf, Matrix4f mat, float dim, int phase) {
		float wr = 0.22f * dim;
		float wg = 0.20f * dim;
		float wb = 0.18f * dim;
		float fr = 0.38f * dim;
		float fg = 0.34f * dim;
		float fb = 0.28f * dim;
		// back
		texQuad(buf, mat, HX, -HY, -HZ, -HX, -HY, -HZ, -HX, HY, -HZ, HX, HY, -HZ, 0, 0, 1, 1, wr, wg, wb, 1);
		// left / right
		texQuad(buf, mat, -HX, -HY, -HZ, -HX, -HY, HZ, -HX, HY, HZ, -HX, HY, -HZ, 0, 0, 1, 1, wr * 0.92f, wg * 0.92f, wb * 0.92f, 1);
		texQuad(buf, mat, HX, -HY, HZ, HX, -HY, -HZ, HX, HY, -HZ, HX, HY, HZ, 0, 0, 1, 1, wr * 0.92f, wg * 0.92f, wb * 0.92f, 1);
		// floor
		texQuad(buf, mat, -HX, -HY, -HZ, HX, -HY, -HZ, HX, -HY, HZ, -HX, -HY, HZ, 0, 0, 1, 1, wr * 0.75f, wg * 0.75f, wb * 0.75f, 1);
		// ceiling, landed 顶缝
		float hatch = phase == NavalLandingPodCabinClient.PHASE_LAND ? 0.16f : 0.0f;
		if (hatch <= 0.001f) {
			texQuad(buf, mat, -HX, HY, HZ, HX, HY, HZ, HX, HY, -HZ, -HX, HY, -HZ, 0, 0, 1, 1, wr * 1.05f, wg * 1.05f, wb * 1.05f, 1);
		} else {
			texQuad(buf, mat, -HX, HY, HZ, -hatch, HY, HZ, -hatch, HY, -HZ, -HX, HY, -HZ, 0, 0, 1, 1, wr * 1.05f, wg * 1.05f, wb * 1.05f, 1);
			texQuad(buf, mat, hatch, HY, HZ, HX, HY, HZ, HX, HY, -HZ, hatch, HY, -HZ, 0, 0, 1, 1, wr * 1.05f, wg * 1.05f, wb * 1.05f, 1);
		}
		// 观察窗钢框（前壁挖洞）
		texQuad(buf, mat, -HX, -HY, HZ, HX, -HY, HZ, HX, -WIN_Y, HZ, -HX, -WIN_Y, HZ, 0, 0, 1, 1, fr, fg, fb, 1);
		texQuad(buf, mat, -HX, WIN_Y, HZ, HX, WIN_Y, HZ, HX, HY, HZ, -HX, HY, HZ, 0, 0, 1, 1, fr, fg, fb, 1);
		texQuad(buf, mat, -HX, -WIN_Y, HZ, -WIN_X, -WIN_Y, HZ, -WIN_X, WIN_Y, HZ, -HX, WIN_Y, HZ, 0, 0, 1, 1, fr, fg, fb, 1);
		texQuad(buf, mat, WIN_X, -WIN_Y, HZ, HX, -WIN_Y, HZ, HX, WIN_Y, HZ, WIN_X, WIN_Y, HZ, 0, 0, 1, 1, fr, fg, fb, 1);
		// 窗沿内折
		float lip = 0.035f;
		texQuad(buf, mat, -WIN_X, -WIN_Y, HZ, WIN_X, -WIN_Y, HZ, WIN_X, -WIN_Y, HZ - lip, -WIN_X, -WIN_Y, HZ - lip,
				0, 0, 1, 1, fr * 1.15f, fg * 1.15f, fb * 1.1f, 1);
		texQuad(buf, mat, -WIN_X, WIN_Y, HZ - lip, WIN_X, WIN_Y, HZ - lip, WIN_X, WIN_Y, HZ, -WIN_X, WIN_Y, HZ,
				0, 0, 1, 1, fr * 1.15f, fg * 1.15f, fb * 1.1f, 1);
		texQuad(buf, mat, -WIN_X, -WIN_Y, HZ - lip, -WIN_X, -WIN_Y, HZ, -WIN_X, WIN_Y, HZ, -WIN_X, WIN_Y, HZ - lip,
				0, 0, 1, 1, fr * 1.15f, fg * 1.15f, fb * 1.1f, 1);
		texQuad(buf, mat, WIN_X, -WIN_Y, HZ, WIN_X, -WIN_Y, HZ - lip, WIN_X, WIN_Y, HZ - lip, WIN_X, WIN_Y, HZ,
				0, 0, 1, 1, fr * 1.15f, fg * 1.15f, fb * 1.1f, 1);
		// 窗下仪表台
		texQuad(buf, mat, -WIN_X, -HY, HZ - 0.18f, WIN_X, -HY, HZ - 0.18f, WIN_X, -WIN_Y - 0.02f, HZ - 0.04f,
				-WIN_X, -WIN_Y - 0.02f, HZ - 0.04f, 0, 0, 1, 1, 0.16f * dim, 0.15f * dim, 0.13f * dim, 1);
		rivets(buf, mat, dim);
	}

	private static void rivets(BufferBuilder buf, Matrix4f mat, float dim) {
		float r = 0.46f * dim;
		float g = 0.42f * dim;
		float b = 0.36f * dim;
		float s = 0.018f;
		for (int i = 0; i < 6; i++) {
			float y = -HY + 0.08f + i * (2.0f * HY - 0.16f) / 5.0f;
			boss(buf, mat, -HX + 0.01f, y, -HZ + 0.10f, s, r, g, b);
			boss(buf, mat, -HX + 0.01f, y, HZ - 0.10f, s, r, g, b);
			boss(buf, mat, HX - 0.01f, y, -HZ + 0.10f, s, r, g, b);
			boss(buf, mat, HX - 0.01f, y, HZ - 0.10f, s, r, g, b);
		}
		for (int i = 0; i < 5; i++) {
			float x = -WIN_X + i * (2.0f * WIN_X) / 4.0f;
			boss(buf, mat, x, -WIN_Y - 0.03f, HZ - 0.01f, s, r, g, b);
			boss(buf, mat, x, WIN_Y + 0.03f, HZ - 0.01f, s, r, g, b);
		}
	}

	private static void boss(BufferBuilder buf, Matrix4f mat, float x, float y, float z, float s,
			float r, float g, float b) {
		texQuad(buf, mat, x - s, y - s, z, x + s, y - s, z, x + s, y + s, z, x - s, y + s, z,
				0.4f, 0.4f, 0.6f, 0.6f, r, g, b, 1);
	}

	private static void drawGlassAndAccents(BufferBuilder buf, Matrix4f mat, float dim, int phase, float pt,
			NavalLandingPodProjectile pod) {
		float z = HZ - 0.012f;
		colQuad(buf, mat, -WIN_X, -WIN_Y, z, WIN_X, -WIN_Y, z, WIN_X, WIN_Y, z, -WIN_X, WIN_Y, z,
				0.42f, 0.46f, 0.48f, 0.11f);
		// 划痕
		colQuad(buf, mat, -WIN_X * 0.7f, WIN_Y * 0.55f, z - 0.001f, -WIN_X * 0.15f, WIN_Y * 0.48f, z - 0.001f,
				-WIN_X * 0.12f, WIN_Y * 0.42f, z - 0.001f, -WIN_X * 0.66f, WIN_Y * 0.49f, z - 0.001f,
				0.15f, 0.15f, 0.14f, 0.22f);
		colQuad(buf, mat, WIN_X * 0.2f, -WIN_Y * 0.1f, z - 0.001f, WIN_X * 0.72f, -WIN_Y * 0.22f, z - 0.001f,
				WIN_X * 0.70f, -WIN_Y * 0.28f, z - 0.001f, WIN_X * 0.18f, -WIN_Y * 0.16f, z - 0.001f,
				0.15f, 0.15f, 0.14f, 0.18f);
		if (phase == NavalLandingPodCabinClient.PHASE_TUBE) {
			float a = 0.38f;
			colQuad(buf, mat, -WIN_X, -WIN_Y, z - 0.002f, WIN_X, -WIN_Y, z - 0.002f, WIN_X, -WIN_Y * 0.55f, z - 0.002f,
					-WIN_X, -WIN_Y * 0.55f, z - 0.002f, 0.02f, 0.02f, 0.02f, a);
			colQuad(buf, mat, -WIN_X, WIN_Y * 0.55f, z - 0.002f, WIN_X, WIN_Y * 0.55f, z - 0.002f, WIN_X, WIN_Y, z - 0.002f,
					-WIN_X, WIN_Y, z - 0.002f, 0.02f, 0.02f, 0.02f, a);
		}
		if (phase == NavalLandingPodCabinClient.PHASE_LAND) {
			float glow = 0.18f + 0.08f * Mth.sin((pod.tickCount + pt) * 0.25f);
			colQuad(buf, mat, -0.16f, HY - 0.002f, -HZ, 0.16f, HY - 0.002f, -HZ, 0.16f, HY - 0.002f, HZ,
					-0.16f, HY - 0.002f, HZ, 0.85f, 0.78f, 0.55f, glow);
		}
		if (NavalLandingPodCabinClient.impactWarn()) {
			float pulse = 0.20f + 0.18f * (0.5f + 0.5f * Mth.sin((pod.tickCount + pt) * 1.2f));
			colQuad(buf, mat, -WIN_X, -WIN_Y, z - 0.003f, WIN_X, -WIN_Y, z - 0.003f, WIN_X, -WIN_Y + 0.05f, z - 0.003f,
					-WIN_X, -WIN_Y + 0.05f, z - 0.003f, 0.95f, 0.55f, 0.12f, pulse);
			colQuad(buf, mat, -WIN_X, WIN_Y - 0.05f, z - 0.003f, WIN_X, WIN_Y - 0.05f, z - 0.003f, WIN_X, WIN_Y, z - 0.003f,
					-WIN_X, WIN_Y, z - 0.003f, 0.95f, 0.55f, 0.12f, pulse);
		}
	}

	private static void texQuad(BufferBuilder buf, Matrix4f mat,
			float x0, float y0, float z0, float x1, float y1, float z1,
			float x2, float y2, float z2, float x3, float y3, float z3,
			float u0, float v0, float u1, float v1,
			float r, float g, float b, float a) {
		buf.vertex(mat, x0, y0, z0).uv(u0, v0).color(r, g, b, a).endVertex();
		buf.vertex(mat, x1, y1, z1).uv(u1, v0).color(r, g, b, a).endVertex();
		buf.vertex(mat, x2, y2, z2).uv(u1, v1).color(r, g, b, a).endVertex();
		buf.vertex(mat, x3, y3, z3).uv(u0, v1).color(r, g, b, a).endVertex();
	}

	private static void colQuad(BufferBuilder buf, Matrix4f mat,
			float x0, float y0, float z0, float x1, float y1, float z1,
			float x2, float y2, float z2, float x3, float y3, float z3,
			float r, float g, float b, float a) {
		buf.vertex(mat, x0, y0, z0).color(r, g, b, a).endVertex();
		buf.vertex(mat, x1, y1, z1).color(r, g, b, a).endVertex();
		buf.vertex(mat, x2, y2, z2).color(r, g, b, a).endVertex();
		buf.vertex(mat, x3, y3, z3).color(r, g, b, a).endVertex();
	}
}
