package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vehicle.wheel.GiantKind;
import com.yourname.radaraddon.vehicle.wheel.GiantPlacement;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * GT-1 R2 巨型部件放置预览（用户 11-14「超级难放」）：手里拿着巨型部件、准星对着方块时，画出放下去会占的那块（{@link GiantPlacement#plan}，
 * 与服务端放置同一份输入、同一份计算；GT-1 R3 起朝向按船坐标定，框 = 实际位置）的外框：绿 = 放得下、红 = 有东西挡着；接着已有部件摆的框更亮一点。在 VS 船上按船的渲染位姿把 8 个角换到世界再画。
 * 自有缓冲（项目约定：世界渲染不借原版的），顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class GiantPlacePreview {
	private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(1024));
	private static final int[][] EDGES = {{0, 1}, {1, 3}, {3, 2}, {2, 0}, {4, 5}, {5, 7}, {7, 6}, {6, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

	private GiantPlacePreview() {}

	@SubscribeEvent
	public static void render(RenderLevelStageEvent e) {
		if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.options.hideGui) return;
		if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
		InteractionHand hand = held(mc);
		if (hand == null) return;
		ItemStack stack = mc.player.getItemInHand(hand);
		GiantKind kind = GiantPlacement.kindOf(stack);
		if (kind == null) return;
		// GT-1 R3：与服务端放置同一份输入（原版放置上下文）和同一份计算 → 框 = 实际放的位置
		GiantPlacement plan = GiantPlacement.plan(new BlockPlaceContext(mc.player, hand, stack, hit), kind);
		AABB b = plan.box().inflate(0.004);
		Object ship = VsPhysics.shipAt(mc.level, plan.root);
		Vec3[] c = new Vec3[8];
		for (int i = 0; i < 8; i++) {
			Vec3 p = new Vec3((i & 1) == 0 ? b.minX : b.maxX, (i & 4) == 0 ? b.minY : b.maxY, (i & 2) == 0 ? b.minZ : b.maxZ);
			Vec3 w = ship == null ? p : VsPhysics.pointToWorld(ship, p, true);
			c[i] = w == null ? p : w;
		}
		float r = plan.fits ? 0.25f : 1.0f, g = plan.fits ? 1.0f : 0.25f, bl = 0.25f, a = plan.snapped ? 1.0f : 0.7f;
		Vec3 cam = e.getCamera().getPosition();
		PoseStack ps = e.getPoseStack();
		Matrix4f m = ps.last().pose();
		Matrix3f n = ps.last().normal();
		VertexConsumer vc = BUFFERS.getBuffer(RenderType.lines());
		for (int[] ed : EDGES) {
			Vec3 p = c[ed[0]].subtract(cam), q = c[ed[1]].subtract(cam);
			Vec3 d = q.subtract(p).normalize();
			vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, bl, a).normal(n, (float) d.x, (float) d.y, (float) d.z).endVertex();
			vc.vertex(m, (float) q.x, (float) q.y, (float) q.z).color(r, g, bl, a).normal(n, (float) d.x, (float) d.y, (float) d.z).endVertex();
		}
		BUFFERS.endBatch(RenderType.lines());
	}

	/**
	 * 右键会用哪只手放巨型部件：原版先用主手——主手拿着巨型部件 = 主手；主手空着才轮到副手。主手拿着别的东西时右键放 / 用的是它，
	 * 不画框（GT-1 R3：原来副手有巨型部件就画，主手拿方块时框和实际放的东西对不上）。
	 */
	static InteractionHand held(Minecraft mc) {
		if (GiantPlacement.kindOf(mc.player.getMainHandItem()) != null) return InteractionHand.MAIN_HAND;
		if (mc.player.getMainHandItem().isEmpty() && GiantPlacement.kindOf(mc.player.getOffhandItem()) != null) return InteractionHand.OFF_HAND;
		return null;
	}
}
