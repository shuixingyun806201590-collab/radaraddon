package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import com.yourname.radaraddon.vehicle.arrest.LandingLensBlockEntity;
import com.yourname.radaraddon.vehicle.arrest.LensBall;
import com.yourname.radaraddon.vehicle.arrest.LensLayout;
import com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity;
import com.yourname.radaraddon.vehicle.arrest.TailhookClientIndex;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 菲涅尔透镜灯光（AG-1，多方块根格上画整座透镜的灯）：方块模型是灯箱、灯臂和不亮的灯座，这里画亮着的灯（全亮度方片，
 * 贴在灯座正面前 1 cm），外加一圈叠加混合的光晕（远处 / 白天也看得见）。灯位全部来自 {@link LensLayout}。顶层类。
 * <ul>
 *   <li>光球：竖排 9 格，按"你的尾钩"（摄像机 {@link #OWN_HOOK_RANGE} m 内最近的尾钩画面钩尖；没有就用摄像机）相对光心的仰角选格
 *       （{@link LensBall}），最下 2 格红；透镜<b>惯性稳定</b>——下滑道按世界水平 / 竖直算，不跟着甲板纵摇横摇晃；</li>
 *   <li>基准灯：光心高度两条灯臂上各 5 盏绿灯；</li>
 *   <li>复飞灯：灯箱两侧上方各 3 盏红灯，甲板未就绪（有阻拦索不在就绪）时 2 Hz 闪。</li>
 * </ul>
 */
public class LandingLensRenderer implements BlockEntityRenderer<LandingLensBlockEntity> {
	private static final double OWN_HOOK_RANGE = 40.0;
	/** 灯片在灯座正面前多少 m；光晕从灯边往外延伸多少结构像素、灯边处不透明度（往外渐隐到 0）。 */
	private static final double LAMP_OUT = 0.01, HALO_PX = 5.0;
	private static final int HALO_ALPHA = 120;
	private static final int AMBER = 0xFFFFA820, RED = 0xFFFF2A1A, GREEN = 0xFF3CFF4A;

	public LandingLensRenderer(BlockEntityRendererProvider.Context ctx) {}

	@Override
	public void render(LandingLensBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		if (!be.hasLevel() || be.getBlockState().getBlock() == net.minecraft.world.level.block.Blocks.AIR) return;
		Level level = be.getLevel();
		if (level == null) return;
		Direction f = be.facing();
		Vec3 n = new Vec3(f.getStepX(), 0, f.getStepZ());
		Vec3 r = new Vec3(n.z, 0, -n.x);   // 迎面看透镜时的右手（= LandingLensBlock 部件排布的"右"）
		VertexConsumer vc = buffer.getBuffer(RenderType.cutout());
		VertexConsumer glow = LightOnlyLayer.buffer(buffer, RenderType.lightning());
		int lt = LightTexture.FULL_BRIGHT;
		double dh = LensLayout.DATUM_HALF;
		for (double x : LensLayout.DATUM_X) {
			lamp(vc, glow, ms, n, r, -x, LensLayout.DATUM_Y, dh, dh, LensLayout.ARM_FACE_Z, GREEN, lt);
			lamp(vc, glow, ms, n, r, x, LensLayout.DATUM_Y, dh, dh, LensLayout.ARM_FACE_Z, GREEN, lt);
		}
		if (be.foul() && (level.getGameTime() / 5) % 2 == 0) {
			double wh = LensLayout.WAVE_HALF;
			for (double y : LensLayout.WAVE_Y) {
				lamp(vc, glow, ms, n, r, -LensLayout.WAVE_X, y, wh, wh, LensLayout.WAVE_FACE_Z, RED, lt);
				lamp(vc, glow, ms, n, r, LensLayout.WAVE_X, y, wh, wh, LensLayout.WAVE_FACE_Z, RED, lt);
			}
		}
		int cell = ballCell(be, level, n, pt);
		if (cell >= 0) {
			double yc = LensLayout.CELL_Y0 + (cell + 0.5) * LensLayout.CELL_H;
			lamp(vc, glow, ms, n, r, 0, yc, LensLayout.CELL_HALF_W, LensLayout.CELL_H / 2 - 0.2, LensLayout.LENS_FACE_Z,
					LensBall.red(cell) ? RED : AMBER, lt);
		}
	}

	/** 结构像素 (x 向右, y 向上, 灯面深 z) → 根格本地坐标（m）。 */
	private static Vec3 local(Vec3 n, Vec3 r, double x, double y, double zFace) {
		return new Vec3(0.5, 0, 0.5).add(r.scale(x / 16.0)).add(0, y / 16.0, 0).add(n.scale((8.0 - zFace) / 16.0 + LAMP_OUT));
	}

	/** 光球格：本机尾钩（或摄像机）相对光心，换到透镜的世界水平坐标系里算仰角。 */
	private static int ballCell(LandingLensBlockEntity be, Level level, Vec3 n, float pt) {
		BlockPos pos = be.getBlockPos();
		Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
		Vec3 eye = cam;
		TailhookBlockEntity hook = TailhookClientIndex.nearestWorld(level, cam, OWN_HOOK_RANGE);
		if (hook != null) {
			WheelVec t = hook.renderTip(pt);
			Vec3 tl = new Vec3(t.x, t.y, t.z);
			Object air = VsPhysics.shipAt(level, hook.getBlockPos());
			Vec3 w = air == null ? tl : VsPhysics.pointToWorld(air, tl, true);
			if (w != null) eye = w;
		}
		Vec3 r = new Vec3(n.z, 0, -n.x);
		Vec3 centerL = Vec3.atLowerCornerOf(pos).add(local(n, r, 0, LensLayout.DATUM_Y, LensLayout.LENS_FACE_Z));
		Object ship = VsPhysics.shipAt(level, pos);
		Vec3 o = ship == null ? centerL : VsPhysics.pointToWorld(ship, centerL, true);
		Vec3 nw = ship == null ? n : VsPhysics.directionToWorld(ship, n, true);
		if (o == null || nw == null) return -1;
		Vec3 nh = new Vec3(nw.x, 0, nw.z);
		if (nh.lengthSqr() < 1e-6) return -1;
		nh = nh.normalize();
		Vec3 rh = new Vec3(nh.z, 0, -nh.x);
		Vec3 d = eye.subtract(o);
		return LensBall.cell(d.dot(nh), d.y, d.dot(rh), be.glideDeg());
	}

	/** 中心 (x, y)、半宽 hw / 半高 hh（结构像素）的发光方片 + 光晕。 */
	private static void lamp(VertexConsumer vc, VertexConsumer glow, PoseStack ms, Vec3 n, Vec3 r, double x, double y, double hw, double hh,
			double zFace, int argb, int lt) {
		Vec3 c = local(n, r, x, y, zFace);
		Vec3 rx = r.scale(hw / 16.0), uy = new Vec3(0, hh / 16.0, 0);
		ArrestQuads.face(vc, ms, c.subtract(rx).subtract(uy), c.add(rx).subtract(uy), c.add(rx).add(uy), c.subtract(rx).add(uy), n,
				ArrestQuads.TILE_LIGHT, lt, argb);
		// 光晕：灯片四周一圈叠加混合的梯形，灯边 HALO_ALPHA → 外沿 0 渐隐；略往前（不和灯片抢深度），只画正面（背后看不到灯光）
		Vec3 g = c.add(n.scale(0.005));
		Vec3 ox = r.scale((hw + HALO_PX) / 16.0), oy = new Vec3(0, (hh + HALO_PX) / 16.0, 0);
		Vec3[] in = {g.subtract(rx).subtract(uy), g.add(rx).subtract(uy), g.add(rx).add(uy), g.subtract(rx).add(uy)};
		Vec3[] out = {g.subtract(ox).subtract(oy), g.add(ox).subtract(oy), g.add(ox).add(oy), g.subtract(ox).add(oy)};
		Matrix4f m = ms.last().pose();
		for (int k = 0; k < 4; k++) {
			int k1 = (k + 1) % 4;   // 迎面看逆时针：外 k → 外 k+1 → 内 k+1 → 内 k
			haloVertex(glow, m, out[k], argb, 0);
			haloVertex(glow, m, out[k1], argb, 0);
			haloVertex(glow, m, in[k1], argb, HALO_ALPHA);
			haloVertex(glow, m, in[k], argb, HALO_ALPHA);
		}
	}

	private static void haloVertex(VertexConsumer vc, Matrix4f m, Vec3 p, int argb, int alpha) {
		vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color((argb >>> 16) & 255, (argb >>> 8) & 255, argb & 255, alpha).endVertex();
	}

	@Override
	public boolean shouldRenderOffScreen(LandingLensBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 384;
	}
}
