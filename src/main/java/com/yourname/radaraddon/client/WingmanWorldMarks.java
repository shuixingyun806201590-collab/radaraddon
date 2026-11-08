package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanFormation;
import com.yourname.radaraddon.wingman.WingmanMode;
import com.yourname.radaraddon.wingman.WingmanOrbit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 僚机世界机位标 + 楔形槽虚线 + 盘旋圆。自有 mesh，不碰 FAR_MESH / 全局 Tesselator。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class WingmanWorldMarks {

	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("wingmanMarks", 16384);
	/** 标签自有批次：endBatch() 只冲自己的字，不提前冲掉原版全局 bufferSource 里其它待画批次 */
	private static final MultiBufferSource.BufferSource LABELS = MultiBufferSource.immediate(new BufferBuilder(2048));
	private static final double VIEW = 220.0;

	private WingmanWorldMarks() {}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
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
			BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
			int drawn = 0;
			for (LoyalWingmanEntity wm : mc.level.getEntitiesOfClass(LoyalWingmanEntity.class,
					mc.player.getBoundingBox().inflate(VIEW), e -> e != null && e.isAlive())) {
				if (drawn++ > 12) break;
				Vec3 p = wm.getPosition(event.getPartialTick());
				float yaw = Mth.lerp(event.getPartialTick(), wm.yRotO, wm.getYRot());
				boolean sel = wm.getId() == WingmanHudClient.selectedEntityId;
				int r = sel ? 255 : 80;
				int g = sel ? 208 : 220;
				int b = sel ? 64 : 255;
				int a = sel ? 230 : 200;
				triangle(buf, mat, p, yaw, r, g, b, a);
				line(buf, mat, p.add(0, 0.4, 0), p.add(0, 2.2, 0), r, g, b, a);
				Vec3 ghost = slotGhost(wm);
				dash(buf, mat, p, ghost.add(0, 0.4, 0), r, g, b, 150);
				if (wm.getMode() == WingmanMode.ORBIT) {
					Vec3 c = orbitCenter(wm);
					circle(buf, mat, c, WingmanOrbit.RADIUS, r, g, b, 120);
				}
			}
			if (WingmanTacticalCam.active && WingmanTacticalCam.lastOrbit != null) {
				Vec3 c = WingmanTacticalCam.lastOrbit.add(0, WingmanOrbit.HEIGHT, 0);
				circle(buf, mat, c, WingmanOrbit.RADIUS, 80, 220, 255, 160);
			}
			MESH.drawIfBuilding();
		} catch (Throwable t) {
			MESH.discardQuiet();
		} finally {
			pose.popPose();
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
			MESH.exit();
		}
		drawLabels(mc, event, cam);
	}

	private static void drawLabels(Minecraft mc, RenderLevelStageEvent event, Vec3 cam) {
		if (mc.font == null || mc.level == null || mc.player == null) return;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = LABELS;
		int drawn = 0;
		for (LoyalWingmanEntity wm : mc.level.getEntitiesOfClass(LoyalWingmanEntity.class,
				mc.player.getBoundingBox().inflate(VIEW), e -> e != null && e.isAlive())) {
			if (drawn++ > 12) break;
			Vec3 p = wm.getPosition(event.getPartialTick()).add(0, 2.6, 0);
			boolean sel = wm.getId() == WingmanHudClient.selectedEntityId;
			int col = sel ? 0xFFFFD060 : 0xFF50E0FF;
			pose.pushPose();
			pose.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
			pose.mulPose(mc.gameRenderer.getMainCamera().rotation());
			pose.scale(-0.04f, -0.04f, 0.04f);
			String lab = "WM-" + (wm.slotIndex + 1);
			mc.font.drawInBatch(lab, -mc.font.width(lab) / 2f, 0, col, false,
					pose.last().pose(), buffers,
					net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0x66000000, 0xF000F0);
			pose.popPose();
		}
		buffers.endBatch();
	}

	private static Vec3 slotGhost(LoyalWingmanEntity wm) {
		BlockPos st = wm.stationBlock();
		Vec3 anchor = worldOf(st);
		return anchor.add(WingmanFormation.slotOffset(clientForward(st, wm), wm.slotIndex));
	}

	private static Vec3 orbitCenter(LoyalWingmanEntity wm) {
		Vec3 st = worldOf(wm.stationBlock());
		return st.add(0, WingmanOrbit.HEIGHT + wm.slotIndex * 2.0, 0);
	}

	private static Vec3 clientForward(BlockPos st, LoyalWingmanEntity wm) {
		Minecraft mc = Minecraft.getInstance();
		Vec3 local = Vec3.directionFromRotation(0f, wm.getYRot());
		if (mc.level != null && st != null && !st.equals(BlockPos.ZERO)) {
			var state = mc.level.getBlockState(st);
			if (state.hasProperty(HorizontalDirectionalBlock.FACING)) {
				Direction f = state.getValue(HorizontalDirectionalBlock.FACING);
				local = new Vec3(f.getStepX(), 0, f.getStepZ());
			}
			Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, st);
			if (ship != null) {
				Vec3 w = VS2ReflectionHelper.transformDirectionToWorld(ship, local);
				if (w != null && w.horizontalDistanceSqr() > 1.0e-6) {
					return new Vec3(w.x, 0, w.z).normalize();
				}
			}
		}
		if (local.horizontalDistanceSqr() < 1.0e-6) return new Vec3(0, 0, 1);
		return new Vec3(local.x, 0, local.z).normalize();
	}

	private static Vec3 worldOf(BlockPos p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || p == null || p.equals(BlockPos.ZERO)) return Vec3.ZERO;
		Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, p);
		if (ship != null) {
			Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
			if (w != null) return w;
		}
		return Vec3.atCenterOf(p);
	}

	private static void triangle(BufferBuilder buf, Matrix4f mat, Vec3 p, float yaw, int r, int g, int bl, int al) {
		Vec3 nose = Vec3.directionFromRotation(0f, yaw).scale(3.2);
		Vec3 left = Vec3.directionFromRotation(0f, yaw - 28f).scale(1.6);
		Vec3 right = Vec3.directionFromRotation(0f, yaw + 28f).scale(1.6);
		Vec3 n = p.add(nose);
		Vec3 a = p.add(left);
		Vec3 b = p.add(right);
		line(buf, mat, n, a, r, g, bl, al);
		line(buf, mat, n, b, r, g, bl, al);
		line(buf, mat, a, b, r, g, bl, al);
	}

	private static void circle(BufferBuilder buf, Matrix4f mat, Vec3 c, double radius, int r, int g, int bl, int al) {
		int n = 48;
		Vec3 prev = null;
		for (int i = 0; i <= n; i++) {
			double a = i * (Math.PI * 2.0 / n);
			Vec3 q = new Vec3(c.x + Math.cos(a) * radius, c.y, c.z + Math.sin(a) * radius);
			if (prev != null) line(buf, mat, prev, q, r, g, bl, al);
			prev = q;
		}
	}

	private static void line(BufferBuilder buf, Matrix4f mat, Vec3 a, Vec3 b, int r, int g, int bl, int al) {
		buf.vertex(mat, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, al).endVertex();
		buf.vertex(mat, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, al).endVertex();
	}

	private static void dash(BufferBuilder buf, Matrix4f mat, Vec3 a, Vec3 b, int r, int g, int bl, int al) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len < 0.5) return;
		Vec3 n = d.scale(1.0 / len);
		double step = 3.0;
		for (double t = 0; t < len; t += step * 2) {
			Vec3 p0 = a.add(n.scale(t));
			Vec3 p1 = a.add(n.scale(Math.min(len, t + step)));
			line(buf, mat, p0, p1, r, g, bl, al);
		}
	}
}
