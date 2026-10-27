package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import com.yourname.radaraddon.vehicle.arrest.LandingLensBlockEntity;
import com.yourname.radaraddon.vehicle.arrest.LensBall;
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

/**
 * 菲涅尔透镜灯光（AG-1）：方块模型是灯箱和不亮的灯座，这里画亮着的灯（全亮度方片，贴在灯箱正面前一点）。顶层类。
 * <ul>
 *   <li>光球：竖排 9 格，按"你的尾钩"（摄像机 {@link #OWN_HOOK_RANGE} m 内最近的尾钩画面钩尖；没有就用摄像机）相对光心的仰角选格
 *       （{@link LensBall}），最下 2 格红；透镜<b>惯性稳定</b>——下滑道按世界水平 / 竖直算，不跟着甲板纵摇横摇晃；</li>
 *   <li>基准灯：光心高度一排绿灯，两侧各 2 盏；</li>
 *   <li>复飞灯：两侧上方红灯，甲板未就绪（有阻拦索不在就绪）时 2 Hz 闪。</li>
 * </ul>
 * 灯位按正面像素（横 h：−8..8，向右为正；竖 y：0..16）定义，与 {@code art/arrest/texture.py} 的灯座一致（tools/ai/test_arrest_assets.py 核对）。
 */
public class LandingLensRenderer implements BlockEntityRenderer<LandingLensBlockEntity> {
	/** 光球竖排：横 −CELL_HALF_W..CELL_HALF_W，竖 CELL_Y0 起每格 CELL_H。 */
	public static final double CELL_HALF_W = 2.0, CELL_Y0 = 3.0, CELL_H = 1.0;
	/** 基准灯：光心高度 = 正中格中心；两侧灯中心 |h|，宽 / 高各 1 px。 */
	public static final double DATUM_Y = 7.5;
	public static final double[] DATUM_H = {3.5, 5.5};
	/** 复飞灯：两侧竖条，|h| ∈ [WAVE_H0, WAVE_H1]，y ∈ [WAVE_Y0, WAVE_Y1]。 */
	public static final double WAVE_H0 = 5.0, WAVE_H1 = 7.0, WAVE_Y0 = 9.0, WAVE_Y1 = 13.0;
	/** 灯箱正面离方块中心 7/16（方块形状 1..15），灯片再往前 0.01 m。 */
	public static final double FACE_OUT = 7.0 / 16.0 + 0.01;
	private static final double OWN_HOOK_RANGE = 40.0;
	private static final int AMBER = 0xFFFFA820, RED = 0xFFFF2A1A, GREEN = 0xFF3CFF4A;

	public LandingLensRenderer(BlockEntityRendererProvider.Context ctx) {}

	@Override
	public void render(LandingLensBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		if (!be.hasLevel() || be.getBlockState().getBlock() == net.minecraft.world.level.block.Blocks.AIR) return;
		Level level = be.getLevel();
		if (level == null) return;
		Direction f = be.facing();
		Vec3 n = new Vec3(f.getStepX(), 0, f.getStepZ());
		Vec3 r = new Vec3(n.z, 0, -n.x);   // 迎面看透镜时的右手（视线 −n × 上）
		VertexConsumer vc = buffer.getBuffer(RenderType.cutout());
		int lt = LightTexture.FULL_BRIGHT;
		for (double h : DATUM_H) {
			lamp(vc, ms, n, r, -h - 0.5, -h + 0.5, DATUM_Y - 0.5, DATUM_Y + 0.5, GREEN, lt);
			lamp(vc, ms, n, r, h - 0.5, h + 0.5, DATUM_Y - 0.5, DATUM_Y + 0.5, GREEN, lt);
		}
		if (be.foul() && (level.getGameTime() / 5) % 2 == 0) {
			lamp(vc, ms, n, r, -WAVE_H1, -WAVE_H0, WAVE_Y0, WAVE_Y1, RED, lt);
			lamp(vc, ms, n, r, WAVE_H0, WAVE_H1, WAVE_Y0, WAVE_Y1, RED, lt);
		}
		int cell = ballCell(be, level, n, r, pt);
		if (cell >= 0) {
			double y0 = CELL_Y0 + cell * CELL_H;
			lamp(vc, ms, n, r, -CELL_HALF_W, CELL_HALF_W, y0, y0 + CELL_H, LensBall.red(cell) ? RED : AMBER, lt);
		}
	}

	/** 光球格：本机尾钩（或摄像机）相对光心，换到透镜的世界水平坐标系里算仰角。 */
	private static int ballCell(LandingLensBlockEntity be, Level level, Vec3 n, Vec3 r, float pt) {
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
		Vec3 centerL = Vec3.atBottomCenterOf(pos).add(0, DATUM_Y / 16.0, 0).add(n.scale(FACE_OUT));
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

	/** 正面 (h0..h1, y0..y1) px 的发光方片。 */
	private static void lamp(VertexConsumer vc, PoseStack ms, Vec3 n, Vec3 r, double h0, double h1, double y0, double y1, int argb, int lt) {
		Vec3 c = new Vec3(0.5, 0, 0.5).add(n.scale(FACE_OUT));
		Vec3 p0 = c.add(r.scale(h0 / 16.0)).add(0, y0 / 16.0, 0), p1 = c.add(r.scale(h1 / 16.0)).add(0, y0 / 16.0, 0);
		Vec3 p2 = c.add(r.scale(h1 / 16.0)).add(0, y1 / 16.0, 0), p3 = c.add(r.scale(h0 / 16.0)).add(0, y1 / 16.0, 0);
		ArrestQuads.face(vc, ms, p0, p1, p2, p3, n, ArrestQuads.TILE_LIGHT, lt, argb);
	}

	@Override
	public boolean shouldRenderOffScreen(LandingLensBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 256;
	}
}
