package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignScars;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-6 G 履带碾压薄墙的服务端主线程部分。顶层类。
 * <p>
 * 每个服务端 tick 末尾（{@link TickEvent.ServerTickEvent} END）把每艘船的碾压队列（物理线程 {@link TrackCrushScan} 攒的）取空：
 * 找到墙那一格、读方块事实（只读已加载区块，FakeLevel 先 isLiveLevel）、交纯 Java {@link TrackCrush#decide} 判定；拆就整列
 * {@code level.destroyBlock(pos, false)}（不掉落、原版破碎粒子 / 声音、照常通知邻居），下一 tick 再沿墙面法线给车补一次速度
 * （{@link VsPhysics#applyDeltaV}）。同一格 {@link TrackCrush#COOLDOWN_TICKS} tick 冷却。船卸载（在哪个维度都找不到）/ 停服整个清掉。
 * <p>
 * 为什么不用 {@code destruction.DestructionBreaker}：它是爆炸批量写（包内可见，故意不通知邻居、等整坑挖完再 settle），这里一次至多
 * 几格、要照常通知邻居（墙上的火把掉、上面的沙子落）。项目破坏服务的保护照用（{@link #guarded}：CBC 禁止方块破坏 / 打击区 /
 * 米卢打击区），世界方块被拆前记战役节点疤（{@link CampaignScars#noteBreak}，节点撤走时补回）；setBlock 的 Mixin 钩子照常走。
 * <p>
 * 一 tick 里同一艘船的多个候选（两条履带同时撞上两列墙）各自按整车动能判（卡 3-G），掉速按拆掉的总代价从最快那处一起扣
 * （√(u² − 2ΣC/m)，扣光就停）；只要有一处没拆动（硬度 / 太厚 / 冷却中还立着），这次就不补速度（车还被那一处顶着）。
 * 明确不做：车体（非履带）撞墙、拆别的船的方块、推土 / 推方块。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class TrackCrushService {
	/** 没活干的船隔多少 tick 查一次还在不在（卸载了就清掉它的队列 / 冷却 / 待补速度）。 */
	private static final int IDLE_CHECK_TICKS = 100;

	private TrackCrushService() {}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		MinecraftServer server = event.getServer();
		if (server == null) return;
		long tick = server.getTickCount();
		for (TrackCrushQueue q : TrackCrushQueue.all()) {
			boolean busy = q.hasWork();
			if (!busy && !q.dueCheck(tick, IDLE_CHECK_TICKS)) continue;
			ServerLevel level = null;
			Object ship = null;
			for (ServerLevel l : server.getAllLevels()) {
				if (!VsPhysics.isLiveLevel(l)) continue;
				Object s = VsPhysics.loadedShipById(l, q.shipId);
				if (s != null) {
					level = l;
					ship = s;
					break;
				}
			}
			if (ship == null) {
				TrackCrushQueue.forget(q.shipId);  // 船卸载 / 没了：候选、冷却、待补速度一起丢
				continue;
			}
			if (busy) step(level, ship, q, tick);
		}
	}

	@SubscribeEvent
	public static void onStopping(ServerStoppingEvent event) {
		TrackCrushQueue.clearAll();
	}

	/** 停服后物理线程最后几步可能又入队：再清一次（单人换存档时船 id 会重复）。 */
	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		TrackCrushQueue.clearAll();
	}

	private static void step(ServerLevel level, Object ship, TrackCrushQueue q, long tick) {
		q.prune(tick);
		// 上一 tick 拆完待补的速度：等这一 tick 方块实体重采完地形条带（拆完时 touchTerrain，静止的车也重采）再给，
		// 不然物理那边还按旧条带顶着已经没了的墙，冲量被硬接触吃掉
		double[] imp = q.impulse();
		if (imp != null && tick > q.impulseTick()) {
			q.clearImpulse();
			restore(ship, imp);
		}
		List<TrackCrushCandidate> list = q.drain();
		if (list.isEmpty()) return;
		long now = System.nanoTime();
		List<double[]> order = new ArrayList<>(list.size());
		for (int i = 0; i < list.size(); i++) {
			TrackCrushCandidate c = list.get(i);
			if (now - c.nanos() > TrackCrush.STALE_NANOS) continue;  // 主线程卡了：车早不在那儿了
			double u = TrackCrush.approach(c.vn(), c.velocity(), TrackCrush.axis(c.normal()));
			// 斜着擦过墙面（沿真墙面法线的分量不到门槛）不算撞：不判、不冷却、不算"还被顶着"
			if (u > TrackCrush.SPEED_MIN) order.add(new double[]{u, i});
		}
		order.sort(Comparator.comparingDouble((double[] e) -> -e[0]).thenComparingLong(e -> list.get((int) e[1]).key()));
		AABB box = VsPhysics.worldBounds(ship);
		double spent = 0.0, mass = 0.0;
		boolean held = false;
		double[] first = null;
		for (double[] e : order) {
			TrackCrushCandidate c = list.get((int) e[1]);
			int[] d = TrackCrush.axis(c.normal());
			BlockPos pos = resolve(level, c, d);
			if (pos == null) continue;  // 那里已经没有挡着的东西了（同一 tick 前一列刚拆掉 / 接触点落在空处）
			if (q.cooling(pos.asLong(), tick)) {
				held = true;  // 刚判过没拆动、还立着
				continue;
			}
			q.cool(pos.asLong(), tick);
			// 卡 3-G：每处各用整车动能 ½ m u² 判（两条履带同时撞上两列墙，各自够就各自碎）
			TrackCrushBlock[] up = column(level, pos, d, box);
			TrackCrushVerdict v = TrackCrush.decide(c.mass(), e[0], up);
			if (!v.crush()) {
				held = true;
				continue;
			}
			crush(level, pos, d, up, v.count(), q, tick);
			spent += v.cost();
			if (first == null) {
				first = new double[]{d[0], d[1], c.point().x, c.point().y, c.point().z, 0.0, e[0]};
				mass = c.mass();
			}
		}
		if (first == null) return;
		// 地形变了：本船所有车轮下一 tick 重采条带（静止的也采）
		VsWheelInducer ind = VsPhysics.wheelControllerIfPresent(ship);
		if (ind != null) ind.touchTerrain();
		if (!held) {
			// 掉速按这一 tick 拆掉的总代价从最快那处扣：√(u² − 2ΣC/m)，不够扣就停（不会凭空多出速度）
			first[5] = TrackCrush.remaining(first[6], mass, spent);
			q.setImpulse(first, tick);
		}
	}

	/**
	 * 候选 → 墙朝车那一层的那一格。接触点算出来的那格（{@link TrackCrush#cell}）一般就是；为了稳，沿碾压方向 d 从车那边
	 * （往回 {@link TrackCrush#FACE_BACK} 格）看到往前 {@link TrackCrush#FACE_AHEAD} 格，取第一格有碰撞的（本身，或下面那格高过一格的
	 * 碰撞箱够得着接触点：围墙 / 栅栏；{@link TrackCrush#firstFace}）：高速撞墙硬接触有力上限、接触点压进墙里一格多，或硬接触提前记下
	 * 时接触点还在墙外，都落回朝车那一层。最靠车那格前面还有碰撞（整块实心里）/ 一路都空 / 碰到没加载的区块 → null（不判）。
	 */
	@Nullable
	private static BlockPos resolve(ServerLevel level, TrackCrushCandidate c, int[] d) {
		BlockPos p0 = new BlockPos(c.x(), c.y(), c.z());
		int n = TrackCrush.FACE_BACK + TrackCrush.FACE_AHEAD + 1;
		BlockPos[] faces = new BlockPos[n];
		boolean[] has = new boolean[n];
		for (int i = 0; i < n; i++) {
			int j = i - TrackCrush.FACE_BACK;
			BlockPos cell = p0.offset(d[0] * j, 0, d[1] * j);
			if (!loaded(level, cell)) return null;
			faces[i] = solid(level, cell) ? cell : tallBelow(level, cell, c.point().y);
			has[i] = faces[i] != null;
		}
		boolean beforeSolid = false;
		if (has[0]) {
			BlockPos before = p0.offset(-d[0] * (TrackCrush.FACE_BACK + 1), 0, -d[1] * (TrackCrush.FACE_BACK + 1));
			beforeSolid = !loaded(level, before) || solid(level, before);
		}
		int i = TrackCrush.firstFace(has, beforeSolid);
		return i < 0 ? null : faces[i];
	}

	/** cell 本身没碰撞时，下面那格高过一格的碰撞箱（围墙 / 栅栏 1.5 格）够得着接触点 → 下面那格；否则 null。 */
	@Nullable
	private static BlockPos tallBelow(ServerLevel level, BlockPos cell, double contactY) {
		BlockPos below = cell.below();
		BlockState st = level.getBlockState(below);
		if (st.isAir()) return null;
		VoxelShape shape = st.getCollisionShape(level, below);
		if (shape.isEmpty()) return null;
		double top = shape.max(Direction.Axis.Y);
		return top > 1.0 && TrackCrush.touchesBelow(contactY, cell.getY(), top) ? below : null;
	}

	/** 从 pos 往上的一列方块事实：至多 {@link TrackCrush#COLUMN_MAX} 格，船世界外框顶以上的不算（外框读不到只看 pos 一格）。 */
	private static TrackCrushBlock[] column(ServerLevel level, BlockPos pos, int[] d, @Nullable AABB box) {
		TrackCrushBlock[] up = new TrackCrushBlock[TrackCrush.COLUMN_MAX];
		for (int k = 0; k < up.length; k++) {
			BlockPos p = pos.above(k);
			if (k > 0 && (box == null || !(p.getY() < box.maxY))) break;
			up[k] = facts(level, p, d);
			if (!TrackCrush.eligible(up[k])) break;  // 不合格这一列就到它下面为止，再往上不用读
		}
		return up;
	}

	/** 一格的方块事实（只读已加载区块；量厚度时后面哪格没加载 = 太厚）。 */
	private static TrackCrushBlock facts(ServerLevel level, BlockPos p, int[] d) {
		if (!loaded(level, p)) return new TrackCrushBlock(false, false, false, false, false, false, -1.0, TrackCrush.THICK_MAX + 1, false, true);
		BlockState st = level.getBlockState(p);
		boolean air = st.isAir();
		boolean solid = !air && !st.getCollisionShape(level, p).isEmpty();
		return new TrackCrushBlock(true, VsPhysics.shipAt(level, p) != null, air, !st.getFluidState().isEmpty(), st.hasBlockEntity(), solid,
				st.getDestroySpeed(level, p), thickness(level, p, d), terrain(st), guarded(level, p));
	}

	/**
	 * TR-6 G R1 墙在这一高度有几层：从 p 起沿 d 连续有碰撞箱的格数（p 本身算 1），量到 {@link TrackCrush#THICK_MAX} + 1 为止；
	 * 中途哪格的区块没加载 = 按太厚算（不为它去加载）。
	 */
	private static int thickness(ServerLevel level, BlockPos p, int[] d) {
		int n = 0;
		for (int k = 0; k <= TrackCrush.THICK_MAX; k++) {
			BlockPos q = p.offset(d[0] * k, 0, d[1] * k);
			if (!loaded(level, q)) return TrackCrush.THICK_MAX + 1;
			if (!solid(level, q)) break;
			n++;
		}
		return n;
	}

	/** TR-6 G R1 天然地形方块（土堆 / 山坡的料）：泥土类、沙、天然石头（含深板岩 / 下界岩）、菌岩、砂砾、黏土、泥巴、雪块、灵魂沙土、末地石、方解石。 */
	private static boolean terrain(BlockState st) {
		return st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(BlockTags.BASE_STONE_NETHER)
				|| st.is(BlockTags.NYLIUM) || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY) || st.is(Blocks.MUD) || st.is(Blocks.SNOW_BLOCK)
				|| st.is(Blocks.SOUL_SAND) || st.is(Blocks.SOUL_SOIL) || st.is(Blocks.END_STONE) || st.is(Blocks.CALCITE);
	}

	/** 项目破坏服务的保护：米卢打击区、打击区；装了 CBC 再看它的"禁止方块破坏"（同 WeaponDestructionService.mayAlterSurface）。 */
	private static boolean guarded(ServerLevel level, BlockPos p) {
		Vec3 c = Vec3.atCenterOf(p);
		if (!MiluStrikeOps.mayBreakAt(level, c) || StrikeZoneOps.protectsBlocks(level, c.x, c.z)) return true;
		return ModList.get().isLoaded("createbigcannons") && !WeaponDestructionService.mayAlterSurface(level, p);
	}

	private static boolean loaded(ServerLevel level, BlockPos p) {
		return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null;
	}

	private static boolean solid(ServerLevel level, BlockPos p) {
		BlockState st = level.getBlockState(p);
		return !st.isAir() && !st.getCollisionShape(level, p).isEmpty();
	}

	/** 从上往下、从后往前拆（上面的先没，下面那格拆时不会让上面的沙子之类先落下来）：不掉落，原版破碎粒子 / 声音，照常通知邻居。 */
	private static void crush(ServerLevel level, BlockPos pos, int[] d, TrackCrushBlock[] up, int count, TrackCrushQueue q, long tick) {
		for (int k = count - 1; k >= 0; k--) {
			// TR-6 G R1 两 / 三层的墙整块撞穿：这一行沿 d 有几层就拆几层（代价已按层数算），后面那层不留着再挡一次
			for (int j = up[k].thick() - 1; j >= 0; j--) {
				BlockPos p = pos.above(k).offset(d[0] * j, 0, d[1] * j);
				CampaignScars.noteBreak(level, p, level.getBlockState(p));
				level.destroyBlock(p, false);
				q.cool(p.asLong(), tick);
			}
		}
	}

	/** 把车在墙面法线方向的速度补 / 减到拆完剩下的那么多（一次 Δv 冲量，走 VsPhysics）。 */
	private static void restore(Object ship, double[] imp) {
		double dx = imp[0], dz = imp[1];
		Vec3 v = VsPhysics.pointVelocity(ship, new Vec3(imp[2], imp[3], imp[4]));
		if (v == null) return;
		double dv = TrackCrush.restore(imp[5], v.x * dx + v.z * dz, imp[6]);
		if (dv != 0.0) VsPhysics.applyDeltaV(ship, new Vec3(dx * dv, 0.0, dz * dv));
	}
}
