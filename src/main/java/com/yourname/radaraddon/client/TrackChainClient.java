package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackChain;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * TR-5 B 履带上段松紧（客户端，渲染线程）：每排一个 {@link TrackChain}，按排尾格方块实体弱引用存（实体卸载 / 重建就丢，重新从静载松度起）。
 * 渲染器排尾格在 {@link TrackLoop#links} 摆好整圈履带板后调 {@link #apply}：时间 = (gameTime + partialTick) / 20 s、摆板的行驶距离 = 渲染器
 * 摆板用的那个（TR-6 H R1 ③ 起按板相位）、差分速度用排尾格 wheelDistance（连续）、车身速度 = 船在这排中间那点的速度沿车头、抬头 = 船上车头方向的竖直分量（不在船上：没有车身速度、
 * 抬头 0）；各格侧裙 / 两端端轮偏移与渲染器求环带时同式取。
 * 只在真实世界里动（FakeLevel / 预览不推状态，按原环带画）。不发包、不存盘。顶层类。
 */
@OnlyIn(Dist.CLIENT)
public final class TrackChainClient {
	private static final Map<TrackBlockEntity, TrackChain> CHAINS = new WeakHashMap<>();

	private TrackChainClient() {}

	static void clear() { CHAINS.clear(); }
	static void remove(TrackBlockEntity lead) { CHAINS.remove(lead); }

	/**
	 * 排尾格：推进这一排的上段状态，把 {@code ys / zs / rots}（{@link TrackLoop#links} 的输出，右侧坐标、未减静止高度）里的上段板挪到
	 * 下垂 / 抖的位置。{@code us} = 渲染器求环带用的各格减震 px（0 = 车头格）。
	 */
	public static void apply(TrackBlockEntity lead, TrackLoop loop, double[] us, double dist, int count, double[] ys, double[] zs,
			double[] rots, float partial) {
		Level level = lead.getLevel();
		int n = us.length;
		if (level == null || n < 2 || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		BlockState state = lead.getBlockState();
		if (!(state.getBlock() instanceof TrackBlock)) return;
		TrackChain chain = CHAINS.get(lead);
		if (chain == null) {
			chain = new TrackChain();
			CHAINS.put(lead, chain);
		}
		double[] hp = hullAndPitch(level, lead, state, n);
		// 履带速度按连续的行驶距离差分（TR-6 H R1 ③ 摆板的 dist 是板相位，过一圈回绕一次）
		chain.step((level.getGameTime() + (double) partial) / 20.0, lead.wheelDistance(partial), hp[0], hp[1]);
		place(chain, lead, loop, us, dist, count, ys, zs, rots);
	}

	/**
	 * WP-1 P2 同 {@link #apply} 但不推进状态：同一帧里 {@link #apply} 已经 {@code step} 过了，这里只把另一条环带（A：上一 tick 的）的上段板也按同一状态挪到
	 * 下垂 / 抖的位置，之后渲染器再把两条的结果按 partialTick 插值。{@link TrackChain#apply} 不写状态。
	 */
	public static void reapply(TrackBlockEntity lead, TrackLoop loop, double[] us, double dist, int count, double[] ys, double[] zs,
			double[] rots) {
		Level level = lead.getLevel();
		if (level == null || us.length < 2 || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		if (!(lead.getBlockState().getBlock() instanceof TrackBlock)) return;
		TrackChain chain = CHAINS.get(lead);
		if (chain == null) return;
		place(chain, lead, loop, us, dist, count, ys, zs, rots);
	}

	private static void place(TrackChain chain, TrackBlockEntity lead, TrackLoop loop, double[] us, double dist, int count, double[] ys,
			double[] zs, double[] rots) {
		int n = us.length;
		WheelKind kind = lead.kind();
		// 各格挡泥板、车头格诱导轮偏移：同 TrackRenderer.layoutLoop（没加载的格 = 无偏移、无侧裙）
		boolean[] fender = new boolean[n];
		int dyF = 0, dzF = 0;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? lead : lead.rowCell(i);
			fender[i] = c != null && skirt(c.getBlockState());
			if (i == 0 && c != null) {
				dyF = c.endDy();
				dzF = c.endDz();
			}
		}
		int dyR = lead.endDy(), dzR = lead.endDz(), drop = lead.activeDrop();
		double liftF = TrackPose.endLift(kind, dyF, us[0], fender[0]), liftR = TrackPose.endLift(kind, dyR, us[n - 1], fender[n - 1]);
		// TU-1 A 负重轮下移：环带系里端轮 dy = loopDy、挡泥板高出 D（同 TrackRenderer.layoutLoop）
		chain.apply(loop, kind, us, TrackPose.loopDy(dyF, drop), dzF, TrackPose.loopDy(dyR, drop), dzR, liftF, liftR, fender, drop, dist, count, ys, zs, rots);
	}

	/**
	 * {车身在这排中间那点沿车头的速度 m/s, 车头方向（方块 FACING）在世界里的竖直分量}；不在船上 / 拿不到 = {NaN, 0}。
	 * 取排中间（不是排尾格）：转弯时离转心前后的向心加速度不算成纵向。
	 */
	private static double[] hullAndPitch(Level level, TrackBlockEntity lead, BlockState state, int n) {
		double[] out = {Double.NaN, 0.0};
		Object ship = VsPhysics.shipAt(level, lead.getBlockPos());
		if (ship == null) return out;
		Direction f = state.getValue(TrackBlock.FACING);
		Vec3 fw = VsPhysics.directionToWorld(ship, new Vec3(f.getStepX(), 0.0, f.getStepZ()), true);
		double l = fw == null ? 0.0 : fw.length();
		if (!(l > 1e-9)) return out;
		fw = fw.scale(1.0 / l);
		out[1] = fw.y;
		double half = (n - 1) / 2.0;
		Vec3 mid = VsPhysics.pointToWorld(ship, Vec3.atCenterOf(lead.getBlockPos()).add(f.getStepX() * half, 0.0, f.getStepZ() * half), true);
		if (mid != null) out[0] = VsPhysics.pointVelocity(ship, mid).dot(fw);
		return out;
	}

	private static boolean skirt(BlockState s) {
		return s.hasProperty(TrackBlock.SKIRT) && s.getValue(TrackBlock.SKIRT);
	}
}
