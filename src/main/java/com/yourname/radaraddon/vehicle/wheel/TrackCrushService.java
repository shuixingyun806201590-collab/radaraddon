package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignScars;
import com.yourname.radaraddon.vehicle.building.StructureCollapseService;
import com.yourname.radaraddon.vs2.VsCarried;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import com.yourname.radaraddon.vehicle.tree.TreeFall;
import com.yourname.radaraddon.vehicle.tree.TreeFellService;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-6 G 履带碾压薄墙的服务端主线程部分（G R2 起含车体正面）。顶层类。
 * <p>
 * 每个服务端 tick 末尾（{@link TickEvent.ServerTickEvent} END）把每艘船的碾压队列（物理线程 {@link TrackCrushScan} 攒的：履带接地 +
 * 车体正面）取空，交纯 Java {@link TrackCrushPlan}（方块事实走 {@link TrackCrushLevel}：只读已加载区块，FakeLevel 先 isLiveLevel；
 * 墙段 / 判定 / 冷却都在里面）安排，这里照着整段 {@code level.destroyBlock(pos, false)}（不掉落、原版破碎粒子 / 声音、照常通知邻居），
 * 下一 tick 再沿墙面法线给车补一次速度（{@link VsPhysics#applyDeltaV}）。船卸载（在哪个维度都找不到）/ 停服整个清掉。
 * TC-1 碾树：判定里认出的整棵树交 {@code vehicle.tree.TreeFellService.start}（同一 tick 拿掉 + 生成倒下的树实体，全服每 tick 有预算）。
 * <p>
 * 为什么不用 {@code destruction.DestructionBreaker}：它是爆炸批量写（包内可见，故意不通知邻居、等整坑挖完再 settle），这里一次只有
 * 车前一段墙、要照常通知邻居（墙上的火把掉、上面的沙子落）。项目破坏服务的保护照用（{@link TrackCrushLevel}：CBC 禁止方块破坏 /
 * 打击区 / 米卢打击区），世界方块被拆前记战役节点疤（{@link CampaignScars#noteBreak}，节点撤走时补回）；setBlock 的 Mixin 钩子照常走。
 * <p>
 * G R2（用户 10-30「他履带两侧能推倒中间没履带的部分推不倒那就没意义了」）撤销原"明确不做：车体撞墙"：车体前缘（两排履带之间及以上）
 * 顶上的墙和履带前那段算同一段，整段一个结论。仍不做：拆别的船 / 本船的方块（只读世界坐标的方块，船坞方块一律不拆）、推土 / 推方块。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class TrackCrushService {
	/** 没活干的船隔多少 tick 查一次还在不在（卸载了就清掉它的队列 / 冷却 / 待补速度）。 */
	private static final int IDLE_CHECK_TICKS = 100;

	private static final int HIT_LIMIT = 4096;
	private static final Map<LivingEntity, Long> hitUntil = new IdentityHashMap<>();

	private TrackCrushService() {}

	static float damage(boolean giant, double speed) {
		double start = giant ? 0.5 : 1.2;
		if (!Double.isFinite(speed) || speed < start) return 0;
		return (float) (giant ? Math.min(45, 14 + (speed - start) * 4) : Math.min(18, 6 + (speed - start) * 1.5));
	}

	/** Server hull tick, independent of block destruction and the wall impulse queue. */
	static void entities(ServerLevel level, Object ship, AABB yard, boolean giant) {
		Vec3 v = VsPhysics.linearVelocity(ship);
		double speed = v.horizontalDistance();
		float amount = damage(giant, speed);
		if (amount == 0) return;
		AABB box = VsPhysics.worldBounds(ship);
		if (box == null) return;
		double height = giant ? 2.4 : 1.6;
		AABB band = new AABB(box.minX, box.minY - 0.15, box.minZ, box.maxX, Math.min(box.maxY, box.minY + height), box.maxZ);
		long now = level.getServer().getTickCount();
		double dx = v.x / speed, dz = v.z / speed;
		boolean sounded = false;
		long shipId = VsPhysics.shipId(ship);
		Function<BlockPos, VoxelShape> hull = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, band)) {
			if (hitUntil.size() >= HIT_LIMIT) break;
			if (!e.isAlive() || e.isSpectator() || e instanceof Player p && p.isCreative()
					|| e.isPassenger() || hitUntil.containsKey(e) || VsPhysics.mountedShip(e) != null) continue;
			// Reject empty corners of the rotated world box and feet on the upper deck.
			Vec3 foot = VsPhysics.pointToLocal(ship, e.position(), false);
			if (foot == null || foot.y >= Math.min(yard.maxY, yard.minY + height)
					|| foot.y + e.getBbHeight() <= yard.minY - 0.15
					|| foot.x < yard.minX || foot.x >= yard.maxX || foot.z < yard.minZ || foot.z >= yard.maxZ) continue;
			if (shipId > 0 && foot.y > yard.minY) {
				if (VsCarried.deckId(e) == shipId) continue;
				if (hull == null) {
					ServerLevel local = VsPhysics.shipLevel(level, ship) instanceof ServerLevel sl ? sl : level;
					hull = pos -> collision(local, shipId, pos);
				}
				if (sheltered(hull, foot, yard.minY, e.getBbWidth(), e.getBbHeight())
						|| foot.y > yard.minY + .35 && follows(e.getDeltaMovement(), VsPhysics.pointVelocity(ship, e.position()))) continue;
			}
			if (!e.hurt(level.damageSources().flyIntoWall(), amount)) continue;
			hitUntil.put(e, now + 10);
			double side = Math.copySign(giant ? 0.50 : 0.25,
					(e.getZ() - (box.minZ + box.maxZ) * 0.5) * dx - (e.getX() - (box.minX + box.maxX) * 0.5) * dz);
			double forward = giant ? 0.65 : 0.32;
			e.push(dx * forward - dz * side, giant ? 0.32 : 0.16, dz * forward + dx * side);
			e.hurtMarked = true;
			if (giant && !sounded) {
				level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.8f, 0.65f);
				sounded = true;
			}
		}
	}

	private static VoxelShape collision(ServerLevel level, long id, BlockPos pos) {
		var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) return null;
		var state = chunk.getBlockState(pos);
		if (state.isAir() || VsPhysics.shipId(VsPhysics.shipAt(level, pos)) != id) return null;
		return state.getCollisionShape(chunk, pos);
	}

	// Entity motion is measured per tick. The velocity at the feet includes the hull's angular motion, in m/s.
	static boolean follows(Vec3 motion, Vec3 point) {
		if (point == null) return false;
		double x = motion.x * 20 - point.x, z = motion.z * 20 - point.z;
		return x * x + z * z <= .25 * .25;
	}

	static boolean sheltered(Function<BlockPos, VoxelShape> hull, Vec3 foot, double bottom, double width, double height) {
		if (foot.y <= bottom) return false;
		var pos = new BlockPos.MutableBlockPos();
		// Sweep the footprint, including a neighbouring tile at a deck seam. A vertical side face is not a floor.
		double r = Math.min(.5, width * .48);
		for (int x = (int)Math.floor(foot.x - r); x <= Math.floor(foot.x + r); x++)
			for (int z = (int)Math.floor(foot.z - r); z <= Math.floor(foot.z + r); z++)
				for (int y = (int)Math.floor(foot.y - .45); y <= Math.floor(foot.y); y++) {
					var shape = hull.apply(pos.set(x, y, z));
					if (shape == null || shape.isEmpty()) continue;
					double h = foot.y - y + .05;
					var sole = new AABB(foot.x - x - r, h, foot.z - z - r, foot.x - x + r, h + .05, foot.z - z + r);
					if (shape.collide(Direction.Axis.Y, sole, -.5) > -.5) return true;
				}
		// An overhang above a ground target or a single track alongside it does not constitute a cabin.
		if (foot.y <= bottom + .35) return false;
		int x = (int)Math.floor(foot.x), z = (int)Math.floor(foot.z);
		double chest = foot.y + height * .6;
		if (occupied(hull, pos, foot.x, chest, foot.z)) return false;
		boolean left = wall(hull, pos, foot, chest, -1, 0), right = wall(hull, pos, foot, chest, 1, 0);
		if (left && right) return true;
		boolean front = wall(hull, pos, foot, chest, 0, 1), back = wall(hull, pos, foot, chest, 0, -1);
		if (front && back) return true;
		if (!(left || right || front || back)) return false;
		double head = foot.y + height;
		for (int y = (int)Math.floor(head); y <= Math.floor(head + 1.25); y++) {
			var roof = hull.apply(pos.set(x, y, z));
			if (roof == null || roof.isEmpty()) continue;
			double gap = y + roof.min(Direction.Axis.Y, foot.z - z, foot.x - x) - head;
			if (gap >= -.1 && gap <= 1.25) return true;
		}
		return false;
	}

	private static boolean wall(Function<BlockPos, VoxelShape> hull, BlockPos.MutableBlockPos pos, Vec3 foot, double y, int dx, int dz) {
		return occupied(hull, pos, foot.x + dx, y, foot.z + dz) || occupied(hull, pos, foot.x + 2 * dx, y, foot.z + 2 * dz);
	}

	private static boolean occupied(Function<BlockPos, VoxelShape> hull, BlockPos.MutableBlockPos pos, double x, double y, double z) {
		var shape = hull.apply(pos.set(x, y, z));
		if (shape == null || shape.isEmpty()) return false;
		x -= pos.getX();
		y -= pos.getY();
		z -= pos.getZ();
		return shape.min(Direction.Axis.Y, z, x) <= y && shape.max(Direction.Axis.Y, z, x) > y;
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		MinecraftServer server = event.getServer();
		if (server == null) return;
		long tick = server.getTickCount();
		// Hull ticks precede END. Release entries due on the next hull tick.
		if (!hitUntil.isEmpty()) hitUntil.values().removeIf(until -> until <= tick + 1);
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
				TrackRowWatch.forget(q.shipId);
				TrackCrushQueue.forget(q.shipId);  // 船卸载 / 没了：候选、冷却、待补速度一起丢
				continue;
			}
			if (busy) step(level, ship, q, tick);
		}
	}

	@SubscribeEvent
	public static void onStopping(ServerStoppingEvent event) {
		hitUntil.clear();
		TrackCrushQueue.clearAll();
	}

	/** 停服后物理线程最后几步可能又入队：再清一次（单人换存档时船 id 会重复）。 */
	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		hitUntil.clear();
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
		AABB box = VsPhysics.worldBounds(ship);
		VsWheelInducer ind = VsPhysics.wheelControllerIfPresent(ship);
		// G R2：判定 / 墙段 / 冷却都在纯 Java 的 TrackCrushPlan（离线仿真同一份），这里只照着拆
		TrackCrushLevel view = new TrackCrushLevel(level);
		TrackCrushPlan plan = TrackCrushPlan.plan(view, q, tick, list, System.nanoTime(), box == null ? Double.NaN : box.maxY,
				ind == null ? null : ind.hullShape(), ind == null ? null : ind.lastState(), TreeFellService.allowance(tick),
				TreeFellService.cellAllowance(tick));
		for (int[] c : plan.breaks) {
			BlockPos p = new BlockPos(c[0], c[1], c[2]);
			var state = level.getBlockState(p);
			boolean breach = plan.giantBreak(c) && (view.structure(p, state) || view.looseAttachment(p, state));
			CampaignScars.noteBreak(level, p, state);
			if (level.destroyBlock(p, false) && breach) StructureCollapseService.breach(level, p, tick);
		}
		// TC-1 碾树：整棵树同一 tick 拿掉、换成一个倒下的树实体（拆前同样记战役疤）
		boolean treeMissed = false;
		for (TreeFall f : plan.fells) {
			// allowance 已按棵数给过，正常不会失败；万一没推成（树还立着），这一 tick 不扣车速（审查 L3：不白减速）
			treeMissed |= TreeFellService.start(level, f.shape(), new double[]{f.dirX(), f.dirZ()}, f.push(), tick,
					(p, st) -> CampaignScars.noteBreak(level, p, st)) == null;
		}
		if (plan.crushed == 0) return;
		// 地形变了：本船所有车轮下一 tick 重采条带（静止的也采）
		if (ind != null) ind.touchTerrain();
		if (plan.impulse != null && !treeMissed) q.setImpulse(plan.impulse, tick);
	}

	/** 把车在墙面法线方向的速度补 / 减到拆完剩下的那么多（一次 Δv 冲量，走 VsPhysics）。 */
	private static void restore(Object ship, double[] imp) {
		double dx = imp[0], dz = imp[1];
		Vec3 v = VsPhysics.pointVelocity(ship, new Vec3(imp[2], imp[3], imp[4]));
		if (v == null) return;
		Vec3 com = VsPhysics.linearVelocity(ship);   // GT-1 R3 重心速度：补速度不把整车推过 target（TrackCrush.restore 四参）
		double dv = TrackCrush.restore(imp[5], v.x * dx + v.z * dz, imp[6], com == null ? Double.NaN : com.x * dx + com.z * dz);
		if (dv != 0.0) VsPhysics.applyDeltaV(ship, new Vec3(dx * dv, 0.0, dz * dv));
	}
}
