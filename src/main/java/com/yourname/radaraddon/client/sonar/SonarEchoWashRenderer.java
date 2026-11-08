package com.yourname.radaraddon.client.sonar;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 探测到的 VS 船体世界 AABB 磷光滤镜。自有 BufferBuilder，不碰全局 Tesselator / FAR_MESH。
 * 越近、SNR 越高越不透明；主动脉冲扫过时再亮一截（回波返回）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonarEchoWashRenderer {

	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("sonar", 8192);

	private SonarEchoWashRenderer() {}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
		if (!SonarHudController.isActive()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		if (mc.screen != null) return;
		SensorFeedCache.SonarFeed feed = SensorFeedCache.getSonar(SonarHudController.activePos());
		if (feed == null || !feed.powered || feed.contacts == null || feed.contacts.isEmpty()) return;
		if (SensorFeedCache.ageMs(feed.updatedAtMs) > 8000L) return;
		if (!MESH.tryEnter()) return;

		Vec3 cam = event.getCamera().getPosition();
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		try {
			pose.translate(-cam.x, -cam.y, -cam.z);
			Matrix4f mat = pose.last().pose();

			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(false);
			RenderSystem.disableCull();
			RenderSystem.setShader(GameRenderer::getPositionColorShader);

			BufferBuilder quads = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			int drawn = 0;
			for (SonarContact c : feed.contacts) {
				if (drawn >= 24) break;
				if (c.shipId() <= 0 || c.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
				if (feed.ownShipId > 0 && c.shipId() == feed.ownShipId) continue;
				boolean locked = c.shipId() == feed.lockedShipId;
				if (!locked && c.snr() < 0.06f) continue;
				AABB box = worldBox(mc, c);
				if (box == null) continue;
				float echo = SonarHudController.echoStrength(c, feed);
				float a = 0.05f + echo * 0.36f;
				if (locked) a = Math.min(0.55f, a + 0.08f);
				float r = locked ? 1.00f : 0.24f;
				float g = locked ? 0.88f : 1.00f;
				float b = locked ? 0.40f : 0.60f;
				fillBox(quads, mat, box, r, g, b, a);
				drawn++;
			}
			MESH.drawIfBuilding();

			BufferBuilder lines = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
			drawn = 0;
			for (SonarContact c : feed.contacts) {
				if (drawn >= 24) break;
				if (c.shipId() <= 0 || c.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
				if (feed.ownShipId > 0 && c.shipId() == feed.ownShipId) continue;
				boolean locked = c.shipId() == feed.lockedShipId;
				if (!locked && c.snr() < 0.06f) continue;
				AABB box = worldBox(mc, c);
				if (box == null) continue;
				float echo = SonarHudController.echoStrength(c, feed);
				float a = 0.18f + echo * 0.55f;
				float r = locked ? 1.00f : 0.24f;
				float gg = locked ? 0.88f : 1.00f;
				float b = locked ? 0.40f : 0.60f;
				lineBox(lines, mat, box, r, gg, b, a);
				drawn++;
			}
			MESH.drawIfBuilding();
		} catch (IllegalStateException ex) {
			MESH.discardQuiet();
		} finally {
			try {
				RenderSystem.depthMask(true);
				RenderSystem.enableCull();
				RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
				pose.popPose();
			} catch (Throwable ignored) {
			}
			MESH.exit();
		}
	}

	private static AABB worldBox(Minecraft mc, SonarContact c) {
		if (VS2ReflectionHelper.isVS2Present()) {
			Object ship = VS2ReflectionHelper.getShipById(mc.level, c.shipId());
			if (ship != null) {
				AABB box = VS2ReflectionHelper.getShipAABB(ship);
				if (box != null) return box.inflate(0.15);
			}
		}
		double s = 4.0;
		return new AABB(c.x() - s, c.y() - 2, c.z() - s, c.x() + s, c.y() + 6, c.z() + s);
	}

	private static void fillBox(BufferBuilder buf, Matrix4f m, AABB b, float r, float g, float bl, float a) {
		float x0 = (float) b.minX, y0 = (float) b.minY, z0 = (float) b.minZ;
		float x1 = (float) b.maxX, y1 = (float) b.maxY, z1 = (float) b.maxZ;
		quad(buf, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, bl, a);
		quad(buf, m, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, bl, a);
		quad(buf, m, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, r, g, bl, a);
		quad(buf, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, bl, a);
		quad(buf, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, bl, a);
		quad(buf, m, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, r, g, bl, a);
	}

	private static void lineBox(BufferBuilder buf, Matrix4f m, AABB b, float r, float g, float bl, float a) {
		float x0 = (float) b.minX, y0 = (float) b.minY, z0 = (float) b.minZ;
		float x1 = (float) b.maxX, y1 = (float) b.maxY, z1 = (float) b.maxZ;
		seg(buf, m, x0, y0, z0, x1, y0, z0, r, g, bl, a);
		seg(buf, m, x1, y0, z0, x1, y0, z1, r, g, bl, a);
		seg(buf, m, x1, y0, z1, x0, y0, z1, r, g, bl, a);
		seg(buf, m, x0, y0, z1, x0, y0, z0, r, g, bl, a);
		seg(buf, m, x0, y1, z0, x1, y1, z0, r, g, bl, a);
		seg(buf, m, x1, y1, z0, x1, y1, z1, r, g, bl, a);
		seg(buf, m, x1, y1, z1, x0, y1, z1, r, g, bl, a);
		seg(buf, m, x0, y1, z1, x0, y1, z0, r, g, bl, a);
		seg(buf, m, x0, y0, z0, x0, y1, z0, r, g, bl, a);
		seg(buf, m, x1, y0, z0, x1, y1, z0, r, g, bl, a);
		seg(buf, m, x1, y0, z1, x1, y1, z1, r, g, bl, a);
		seg(buf, m, x0, y0, z1, x0, y1, z1, r, g, bl, a);
	}

	private static void quad(BufferBuilder buf, Matrix4f m,
	                         float x0, float y0, float z0, float x1, float y1, float z1,
	                         float x2, float y2, float z2, float x3, float y3, float z3,
	                         float r, float g, float b, float a) {
		buf.vertex(m, x0, y0, z0).color(r, g, b, a).endVertex();
		buf.vertex(m, x1, y1, z1).color(r, g, b, a).endVertex();
		buf.vertex(m, x2, y2, z2).color(r, g, b, a).endVertex();
		buf.vertex(m, x3, y3, z3).color(r, g, b, a).endVertex();
	}

	private static void seg(BufferBuilder buf, Matrix4f m,
	                        float x0, float y0, float z0, float x1, float y1, float z1,
	                        float r, float g, float b, float a) {
		buf.vertex(m, x0, y0, z0).color(r, g, b, a).endVertex();
		buf.vertex(m, x1, y1, z1).color(r, g, b, a).endVertex();
	}
}
