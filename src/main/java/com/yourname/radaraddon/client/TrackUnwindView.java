package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackChainLayer;
import com.yourname.radaraddon.vehicle.wheel.TrackDamage;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.TrackUnwind;
import com.yourname.radaraddon.vehicle.wheel.TrackUnwindSmooth;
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
 *   <li>{@link #layout}：渲染器每帧把链上每块摆到排尾格模型空间——还在车上的按环带（右侧坐标 → 左侧 z / 角取反），铺下的按世界坐标经画面插值
 *       位姿换到模型空间（posX = 横向偏移、rotY = 走向、rotX = 俯仰），再过本排的 {@link TrackUnwindSmooth}（挂着的不瞬移、刚铺下的插过去）。</li>
 * </ul>
 */
public class TrackUnwindView {
	private int count;
	private float[] posX = new float[64], posY = new float[64], posZ = new float[64], rotX = new float[64], rotY = new float[64], shade = new float[64];
	private int[] light = new int[64], slots = new int[64];
	private double[] ys = new double[64], zs = new double[64], rots = new double[64];
	private double[] tX = new double[64], tY = new double[64], tZ = new double[64], tRX = new double[64], tRY = new double[64];
	private boolean[] laidNow = new boolean[64];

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
		if (fr == null) return;
		WheelLevelProbe probe = new WheelLevelProbe(level);
		if (u == null) {
			// 已经在铺：按服务端同步来的整份状态建（中途进视距 / 区块重载也接得上，已铺的板、C 段与服务端同一份，铺完换成甩出的实体不跳）；
			// 还在绕行 / 没同步来 → 从断口按画面行驶距离起铺（断的那一刻板不跳）
			double[] sync = be.unwindSync();
			TrackUnwind s = sync == null || be.unwindShown() < TrackUnwind.LAYING ? null : TrackUnwind.load(be.kind(), sync);
			if (s != null && s.cells == n && s.count == count) {
				be.setUnwind(s);
				TrackLoop lp = be.unwindLoop(s, true, 1f);
				if (lp != null) s.step(lp, fr, 0.05, probe, true);
				return;
			}
			u = new TrackUnwind(be.kind(), n, count);
			TrackLoop lp = be.unwindLoop(u, true, 1f);
			if (lp == null) return;
			u.begin(lp, be.breakAtShown(), TrackPose.P0 + 16.0 * be.renderDistance(1f), fr, probe);
			be.setUnwind(u);
			return;
		}
		TrackLoop lp = be.unwindLoop(u, true, 1f);
		if (lp != null) u.step(lp, fr, 0.05, probe, true);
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
		TrackLoop lp = be.unwindLoop(u, true, partial);
		double[] fr = be.unwindFrame(true);
		if (lp == null || fr == null) return false;
		int m = u.plates;
		grow(m);
		u.refloor(lp, fr, new WheelLevelProbe(level));
		u.layout(lp, partial, ys, zs, rots, slots);
		// 模型空间（GeoBlockRenderer 按 getFacing 转好的排尾格本地）：原点方块底面中心，右侧 −Z = 车头、+X = 外侧；左侧绕 Y 转 180°
		Direction f = be.getBlockState().hasProperty(TrackBlock.FACING) ? be.getBlockState().getValue(TrackBlock.FACING) : Direction.NORTH;
		boolean right = be.rightSide();
		double mz = right ? 1.0 : -1.0, restY = TrackPose.bottomY(be.kind());
		BlockPos bp = be.getBlockPos();
		Vec3 o = new Vec3(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5);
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
			shade[j] = end ? 0.4f : 1.0f;
			laidNow[j] = i >= 0;
			if (i < 0) {
				// 还在车上：环带坐标（右侧）→ 模型（左侧 z / 角取反）
				tX[j] = 0.0;
				tY[j] = ys[j] - restY;
				tZ[j] = zs[j] * mz;
				tRX[j] = rots[j] * mz;
				tRY[j] = 0.0;
				light[j] = cellLight[Math.max(0, Math.min(n - 1, (int) Math.round(n - 1 + zs[j] / 16.0)))];
				continue;
			}
			// 铺下的：世界 → 模型（画面插值位姿）
			double dx = layer.x(i) - ow.x, dy = layer.y(i) - ow.y, dz = layer.z(i) - ow.z;
			double lx = dx * xw.x + dy * xw.y + dz * xw.z, ly = dx * yw.x + dy * yw.y + dz * yw.z, lz = dx * zw.x + dy * zw.y + dz * zw.z;
			double c = Math.cos(layer.pitch(i)), sn = Math.sin(layer.pitch(i));
			double tx = layer.headX(i) * c, ty = sn, tz = layer.headZ(i) * c;
			double mx = tx * xw.x + ty * xw.y + tz * xw.z, my = tx * yw.x + ty * yw.y + tz * yw.z, mzz = tx * zw.x + ty * zw.y + tz * zw.z;
			// GeckoLib 位移 x 取反；骨骼静止在履带中心线（挂点横向 anchorSide）
			tX[j] = -(lx - side) * 16.0;
			tY[j] = ly * 16.0 - restY;
			tZ[j] = lz * 16.0;
			tRY[j] = Math.atan2(mx, mzz);
			tRX[j] = -Math.asin(Math.max(-1.0, Math.min(1.0, my)));
			light[j] = LevelRenderer.getLightColor(level, BlockPos.containing(layer.x(i), layer.y(i) + 0.3, layer.z(i)));
		}
		// 画面平滑（每排一份）：挂着的板不在一帧里瞬移、刚铺下的板 0.1–0.5 s 里插到铺下的位置（掉进坑的按 4 m/s 落下去）
		be.unwindSmooth().apply(m, (level.getGameTime() + partial) / 20.0, u.chainSpeed(), 16.0, tX, tY, tZ, tRX, tRY, laidNow);
		for (int j = 0; j < m; j++) {
			posX[j] = (float) tX[j];
			posY[j] = (float) tY[j];
			posZ[j] = (float) tZ[j];
			rotX[j] = (float) tRX[j];
			rotY[j] = (float) tRY[j];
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
		tX = new double[m];
		tY = new double[m];
		tZ = new double[m];
		tRX = new double[m];
		tRY = new double[m];
		laidNow = new boolean[m];
	}
}
