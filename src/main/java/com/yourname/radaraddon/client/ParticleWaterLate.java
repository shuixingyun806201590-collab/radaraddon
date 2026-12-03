package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.mixin.client.MixinParticleEngineParticles;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.Map;
import java.util.Queue;

/**
 * Oculus 半透明水会盖住不透明烟。整帧结束后用原版粒子 shader 再画一次，
 * 深度用半透明水之前拷的实心缓冲：山/船体挡住，水面不挡。禁止关深度（会穿墙）。
 * 自有 mesh，禁止全局 Tesselator / {@code FAR_MESH}。禁止做成 EventBus 内部类。
 */
public final class ParticleWaterLate {

	private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("bulky_smoke", 262144);

	private ParticleWaterLate() {}

	public static boolean canDraw() {
		return queues() != null;
	}

	public static void draw(RenderLevelStageEvent event) {
		if (event == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
		if (ShaderPipelineCompat.packInUse()) return;
		if (!ParticleWaterDepth.needWaterFx()) return;
		if (!ParticleWaterDepth.untrustedDepth()) return;
		if (ParticleWaterDepth.skipFrame()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.particleEngine == null) return;
		if (com.yourname.radaraddon.client.ShaderPipelineCompat.skipNestedLevelRender()) return;
		Map<ParticleRenderType, Queue<Particle>> map = queues();
		if (map == null || map.isEmpty()) return;
		if (!MESH.tryEnter()) return;
		Camera camera = event.getCamera();
		float pt = event.getPartialTick();
		try {
			if (!ParticleWaterDepth.applySolidDepthForLate()) return;
			PoseStack view = new PoseStack();
			view.mulPose(com.mojang.math.Axis.XP.rotationDegrees(camera.getXRot()));
			view.mulPose(com.mojang.math.Axis.YP.rotationDegrees(camera.getYRot() + 180.0F));
			var mv = RenderSystem.getModelViewStack();
			mv.pushPose();
			mv.setIdentity();
			mv.mulPoseMatrix(view.last().pose());
			RenderSystem.applyModelViewMatrix();
			Matrix4f proj = RenderSystem.getProjectionMatrix();
			if (proj == null) {
				mv.popPose();
				RenderSystem.applyModelViewMatrix();
				return;
			}
			try {
				mc.gameRenderer.lightTexture().turnOnLightLayer();
				RenderSystem.disableBlend();
				RenderSystem.depthMask(false);
				RenderSystem.enableDepthTest();
				RenderSystem.depthFunc(GL11.GL_LEQUAL);
				RenderSystem.disableCull();
				RenderSystem.setShader(GameRenderer::getParticleShader);
				RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
				RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
				BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
				int n = 0;
				for (Map.Entry<ParticleRenderType, Queue<Particle>> e : map.entrySet()) {
					Queue<Particle> q = e.getValue();
					if (q == null || q.isEmpty()) continue;
					ParticleRenderType type = e.getKey();
					boolean all = type == ParticleWaterSheet.BULKY_OPAQUE;
					if (!all && type != ParticleRenderType.PARTICLE_SHEET_OPAQUE) continue;
					for (Particle p : q) {
						if (p == null || !p.isAlive() || WeatherParticlePass.ownsThisFrame(p)) continue;
						if (!all && !ParticleWaterDepth.isBulkyOpaque(p)) continue;
						try {
							p.render(buf, camera, pt);
							n++;
						} catch (Throwable ignored) {
						}
					}
				}
				if (n > 0) {
					MESH.drawIfBuilding();
				} else {
					MESH.discardQuiet();
				}
			} finally {
				RenderSystem.depthFunc(GL11.GL_LEQUAL);
				RenderSystem.enableDepthTest();
				RenderSystem.depthMask(true);
				RenderSystem.enableCull();
				RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
				try {
					mc.gameRenderer.lightTexture().turnOffLightLayer();
				} catch (Throwable ignored) {
				}
				mv.popPose();
				RenderSystem.applyModelViewMatrix();
			}
		} catch (Throwable t) {
			MESH.discardQuiet();
		} finally {
			MESH.exit();
		}
	}

	private static Map<ParticleRenderType, Queue<Particle>> queues() {
		try {
			ParticleEngine engine = Minecraft.getInstance().particleEngine;
			return MixinParticleEngineParticles.queues(engine);
		} catch (Throwable t) {
			return null;
		}
	}
}
