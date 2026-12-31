package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackChainLayer;
import com.yourname.radaraddon.vehicle.wheel.TrackDamage;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.TrackUnwind;
import com.yourname.radaraddon.vehicle.wheel.WheelHeightProbe;
import com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * TR-5 客户端断带链条画面（顶层类）：
 * <ul>
 *   <li>{@link #tick}：排尾格每 client tick 建本地的 {@link TrackUnwind}（同一份纯 Java）：已经在铺 → 按服务端同步来的整份状态
 *       （{@code TrackUnwindData}）建，已铺的板 / C 段与服务端同一份；还在绕行 → 按同步来的断口位置起铺（断的那一刻相位 = 画面行驶距离，
 *       板不跳）。之后按本地看到的车身位姿（{@link TrackBlockEntity#unwindFrame}，VsPhysics）推进——铺下的板按世界坐标定住；全部铺完以后
 *       服务端甩出 {@code ThrownTrackEntity}、这一排变"甩掉"，以服务端实体为准（两边铺的是同一条路，位置对得上）。</li>
 *   <li>{@link #layout}：渲染器每帧把链上每块摆到排尾格模型空间——每 tick 推进完按 {@link TrackUnwind#layout} 摆一份记下（离线仿真每 tick
 *       验的就是这一份），每帧在上一 tick 与这一 tick 的两份之间按 partialTick 逐块插值（{@link TrackUnwind#render}，C R9）；还在车上的
 *       按环带（右侧坐标 → 左侧 z / 角取反），挂在车和地之间的与铺下的按世界坐标经画面插值位姿换到模型空间（posX = 横向偏移、rotY = 走向、
 *       rotX = 俯仰）。</li>
 * </ul>
 */
public class TrackUnwindView {
	private int count;
	private float[] posX = new float[64], posY = new float[64], posZ = new float[64], rotX = new float[64], rotY = new float[64], shade = new float[64];
	private int[] light = new int[64], slots = new int[64];
	private double[] ys = new double[64], zs = new double[64], rots = new double[64];
	private double[] world = new double[6 * 64];

	/**
	 * 排尾格（客户端）每 tick：没断 / 没同步来断口 → 清掉；断了 → 建或推进本地断带链条。整排有格没加载时这一 tick 什么都不动：那时客户端
	 * 现算的排状态 / 板数是错的（原来据此清掉或判"板数变了"，下一 tick 从断口重新铺 = 链条整条断开、C 段冻到车下，再跳回来）。
	 */
	public static void tick(TrackBlockEntity be) {
		Level level = be.getLevel();
		if (level == null || !VsPhysics.isLiveLevel(level) || !be.rowLoaded()) return;
		if (be.rowState() != TrackDamage.BROKEN || be.unwindShown() <= TrackUnwind.NONE || be.breakAtShown() < 0f) {
			be.setUnwind(null);
			return;
		}
		int n = be.rowCells(), count = be.unwindCount();
		if (count < 0) return;
		TrackUnwind u = be.unwind();
		if (u != null && (u.cells != n || u.count != count)) u = null;
		double[] fr = be.unwindFrame(false);
		if (fr == null || be.restUnwind(u,fr)) return;
		var camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
		try (var probe = be.clientFloor(fr, camera.distanceToSqr(fr[0], fr[1], fr[2]) > 72 * 72)) {
			advance(be, u, n, count, fr, probe);
		}
	}

	private static void advance(TrackBlockEntity be, TrackUnwind u, int n, int count, double[] fr, WheelHeightProbe probe) {
		if (u == null) {
			// 已经在铺：按服务端同步来的整份状态建（中途进视距 / 区块重载也接得上，已铺的板、C 段与服务端同一份，铺完换成甩出的实体不跳）；
			// 还在绕行 / 没同步来 → 从断口按画面行驶距离起铺（断的那一刻板不跳）
			double[] sync = be.unwindSync();
			TrackUnwind s = sync == null || be.unwindShown() < TrackUnwind.LAYING ? null : TrackUnwind.load(be.kind(), sync);
			if (s != null && s.cells == n && s.count == count) {
				// C R11：客户端这份滑落段自己不铺，等服务端的结果
				s.follower(true);
				be.setUnwind(s);
				TrackLoop lp = be.unwindLoop(s, true, 1f);
				if (lp != null) {
					s.step(lp, fr, 0.05, probe, true);
					snapshot(s, lp, fr, probe);
				}
				return;
			}
			u = new TrackUnwind(be.kind(), n, count);
			u.follower(true);
			TrackLoop lp = be.unwindLoop(u, true, 1f);
			if (lp == null) return;
			u.begin(lp, be.breakAtShown(), TrackPose.P0 + 16.0 * be.renderDistance(1f), fr, probe);
			snapshot(u, lp, fr, probe);
			be.setUnwind(u);
			return;
		}
		TrackLoop lp = be.unwindLoop(u, true, 1f);
		if (lp != null) {
			// C R11：服务端说了算铺下的结果——同步来的新一份：正在落的按服务端那份接着算，服务端已铺下的块在空中滑过去再铺
			u.follow(be.unwindSync());
			u.engineOn(be.engine() > 0.05);
			u.step(lp, fr, 0.05, probe, true);
			snapshot(u, lp, fr, probe);
		}
	}

	/**
	 * C R9：这一 tick 推进完按 tick 时的环带 / 排架摆一份整条链画面记下（{@link TrackUnwind#snapshot}）；渲染每帧在上一 tick 与这一 tick 的
	 * 两份之间按 partialTick 逐块插值（{@link #layout}），不再每帧拿插值的输入现摆（那样滚落折线 20 Hz 一跳、铺下一块那一帧整段弹一下）。
	 */
	private static void snapshot(TrackUnwind u, TrackLoop lp, double[] fr, WheelHeightProbe probe) {
		u.refloor(lp, fr, probe);
		u.snapshot(lp, fr);
	}

	/** 本帧要画几块（{@link #layout} 返回 true 之后）。 */
	public int count() {
		return count;
	}

	/**
	 * 排尾格渲染：本排断带链条在铺 → 摆好本帧每块（返回 true，由 {@link #pose} 逐块套到 link 骨骼）；没有 → false（照原环带画）。
	 * {@code cellLight} = 各格光照（还在车上的板用所在那一格的）。
	 */
	public boolean layout(TrackBlockEntity be, int n, float partial, int[] cellLight) {
		TrackUnwind u = be.unwind();
		Level level = be.getLevel();
		if (u == null || level == null || u.state() == TrackUnwind.NONE || be.rowState() != TrackDamage.BROKEN) return false;
		boolean snapshot = u.hasRenderSnapshot();
		TrackLoop lp = snapshot ? null : be.unwindLoop(u, true, partial);
		double[] fr = snapshot ? null : be.unwindFrame(true);
		if (!snapshot && (lp == null || fr == null)) return false;
		int m = u.plates;
		grow(m);
		// 上一 tick → 这一 tick 的两份画面逐块插值（C R9）；还没记过（刚建）才按插值的输入现摆
		if (u.snapshots() == 0) u.refloor(lp, fr, new WheelLevelProbe(level));
		u.render(lp, partial, fr, ys, zs, rots, slots, world);
		// 模型空间（GeoBlockRenderer 按 getFacing 转好的排尾格本地）：原点方块底面中心，右侧 −Z = 车头、+X = 外侧；左侧绕 Y 转 180°。
		// 还在车上的板在环带系（TU-1 A 负重轮下移 D：比方块系低 D），画时往下 D
		Direction f = be.getBlockState().hasProperty(TrackBlock.FACING) ? be.getBlockState().getValue(TrackBlock.FACING) : Direction.NORTH;
		boolean right = be.rightSide();
		double mz = right ? 1.0 : -1.0, restY = TrackPose.bottomY(be.kind());
		BlockPos bp = be.getBlockPos();
		Vec3 o = new Vec3(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5);
		int drop = be.activeDrop();
		double loopY = drop == 0 ? restY : restY + drop;
		Vec3 zAxis = new Vec3(-f.getStepX() * mz, 0, -f.getStepZ() * mz), yAxis = new Vec3(0, 1, 0), xAxis = yAxis.cross(zAxis);
		Object ship = VsPhysics.shipAt(level, bp);
		Vec3 ow = o, xw = xAxis, yw = yAxis, zw = zAxis;
		if (ship != null) {
			ow = VsPhysics.pointToWorld(ship, o, true);
			xw = VsPhysics.directionToWorld(ship, xAxis, true);
			yw = VsPhysics.directionToWorld(ship, yAxis, true);
			zw = VsPhysics.directionToWorld(ship, zAxis, true);
			if (ow == null || xw == null || yw == null || zw == null) return false;
		}
		double side = be.kind().anchorSide;
		TrackChainLayer layer = u.layer();
		for (int j = 0; j < m; j++) {
			int i = slots[j];
			boolean end = j == 0 || j == m - 1;
			// 断头两块焦黑；其余按它在履带上时的耐久（TR-6 H R1 ③：链上第 j 块 = 记耐久的第 ringPlate(j) 块）
			shade[j] = Math.min(end ? 0.4f : 1.0f, TrackRenderer.shade(be.plateHp(u.ringPlate(j))));
			if (i == TrackUnwind.ON_LOOP) {
				// 还在车上：环带坐标（右侧）→ 模型（左侧 z / 角取反）
				posX[j] = 0f;
				posY[j] = (float) (ys[j] - loopY);
				posZ[j] = (float) (zs[j] * mz);
				rotX[j] = (float) (rots[j] * mz);
				rotY[j] = 0f;
				light[j] = cellLight[Math.max(0, Math.min(n - 1, (int) Math.round(n - 1 + zs[j] / 16.0)))];
				continue;
			}
			// 铺下的（层里第 i 块）/ 挂在车和地之间的（layout 给的世界位姿）：世界 → 模型（画面插值位姿）
			boolean laid = i >= 0;
			double wx = laid ? layer.x(i) : world[6 * j], wy = laid ? layer.y(i) : world[6 * j + 1], wz = laid ? layer.z(i) : world[6 * j + 2];
			double hx = laid ? layer.headX(i) : world[6 * j + 3], hz = laid ? layer.headZ(i) : world[6 * j + 4], pitch = laid ? layer.pitch(i) : world[6 * j + 5];
			double dx = wx - ow.x, dy = wy - ow.y, dz = wz - ow.z;
			double lx = dx * xw.x + dy * xw.y + dz * xw.z, ly = dx * yw.x + dy * yw.y + dz * yw.z, lz = dx * zw.x + dy * zw.y + dz * zw.z;
			double c = Math.cos(pitch), sn = Math.sin(pitch);
			double tx = hx * c, ty = sn, tz = hz * c;
			double mx = tx * xw.x + ty * xw.y + tz * xw.z, my = tx * yw.x + ty * yw.y + tz * yw.z, mzz = tx * zw.x + ty * zw.y + tz * zw.z;
			// GeckoLib 位移 x 取反；骨骼静止在履带中心线（挂点横向 anchorSide）
			posX[j] = (float) (-(lx - side) * 16.0);
			posY[j] = (float) (ly * 16.0 - restY);
			posZ[j] = (float) (lz * 16.0);
			rotY[j] = (float) Math.atan2(mx, mzz);
			rotX[j] = (float) -Math.asin(Math.max(-1.0, Math.min(1.0, my)));
			light[j] = LevelRenderer.getLightColor(level, BlockPos.containing(wx, wy + 0.3, wz));
		}
		count = m;
		return true;
	}

	/** 第 k 块套到 link 骨骼上（位置 + 走向 + 俯仰）。 */
	public void pose(GeoBone bone, int k) {
		bone.setPosX(posX[k]);
		bone.setPosY(posY[k]);
		bone.setPosZ(posZ[k]);
		bone.setRotY(rotY[k]);
		bone.setRotX(rotX[k]);
	}

	public float shade(int k) {
		return shade[k];
	}

	public int light(int k) {
		return light[k];
	}

	private void grow(int m) {
		if (posX.length >= m) return;
		posX = new float[m];
		posY = new float[m];
		posZ = new float[m];
		rotX = new float[m];
		rotY = new float[m];
		shade = new float[m];
		light = new int[m];
		slots = new int[m];
		ys = new double[m];
		zs = new double[m];
		rots = new double[m];
		world = new double[6 * m];
	}
}
