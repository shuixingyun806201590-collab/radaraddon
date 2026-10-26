package com.yourname.radaraddon.munitions.big_cannon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登陆仓乘座、穿甲层数、炮膛跟随。顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NavalLandingPodOps {

	public static final int MAX_SEATS = 4;
	public static final int MAX_PEN = 5;
	public static final int CRADLE_ORPHAN_TICKS = 200;
	public static final int LANDED_LIFE_TICKS = 20 * 60;

	private static final Map<UUID, Integer> CRADLES = new ConcurrentHashMap<>();
	/** 坐稳并松开过一次潜行后，下一次潜行才算出舱。避免潜行走近方块立刻被原版踢下来。 */
	private static final Set<UUID> SHIFT_ARMED = ConcurrentHashMap.newKeySet();
	private static final Map<UUID, Long> BOARD_AT = new ConcurrentHashMap<>();
	private static final int BOARD_GRACE = 15;

	private NavalLandingPodOps() {}

	public static int clampPen(int layers) {
		if (layers < 1) {
			return 1;
		}
		if (layers > MAX_PEN) {
			return MAX_PEN;
		}
		return layers;
	}

	public static int penFromTag(@Nullable CompoundTag tag) {
		if (tag == null) {
			return 1;
		}
		return clampPen(tag.getInt("PenLayers"));
	}

	@Nullable
	public static UUID podIdFromTag(@Nullable CompoundTag tag) {
		if (tag == null || !tag.hasUUID("PodId")) {
			return null;
		}
		return tag.getUUID("PodId");
	}

	public static void registerCradle(NavalLandingPodProjectile cradle) {
		if (cradle == null || cradle.getPodId() == null) {
			return;
		}
		CRADLES.put(cradle.getPodId(), cradle.getId());
	}

	public static void unregisterCradle(NavalLandingPodProjectile cradle) {
		if (cradle == null || cradle.getPodId() == null) {
			return;
		}
		CRADLES.remove(cradle.getPodId(), cradle.getId());
	}

	public static void holdRider(@Nullable Entity rider) {
		if (rider == null || !rider.isAlive()) {
			return;
		}
		rider.noPhysics = true;
		rider.setDeltaMovement(Vec3.ZERO);
		rider.fallDistance = 0.0f;
		rider.setInvisible(false);
		if (rider instanceof Player player) {
			player.setForcedPose(null);
		}
	}

	public static void releaseRider(@Nullable Entity rider) {
		if (rider == null) {
			return;
		}
		rider.noPhysics = false;
		rider.setInvisible(false);
		if (rider instanceof Player player) {
			player.setForcedPose(null);
		} else if (rider instanceof LivingEntity living && living.getPose() == Pose.SWIMMING) {
			living.setPose(Pose.STANDING);
		}
	}

	public static boolean boardFromBlock(Level level, BlockPos pos, Player player) {
		if (level == null || pos == null || player == null || player.isSpectator()) {
			return false;
		}
		if (level.isClientSide()) {
			return true;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		NavalLandingPodBlockEntity be = podBe(level, pos);
		if (be == null) {
			return false;
		}
		UUID id = be.ensureId();
		if (player.getVehicle() instanceof NavalLandingPodProjectile sitting
				&& sitting.isCradled() && id.equals(sitting.getPodId())) {
			if (inBoardGrace(player)) {
				return true;
			}
			if (player.isShiftKeyDown()) {
				cyclePenAt(level, pos, player);
				return true;
			}
			return tryDismount(sitting, player);
		}
		NavalLandingPodProjectile cradle = findCradle(level, pos, id);
		if (cradle == null) {
			cradle = spawnCradle(level, pos, be);
		}
		if (cradle == null) {
			return false;
		}
		cradle.setPen(be.getPen());
		if (player.getVehicle() == cradle) {
			if (inBoardGrace(player)) {
				return true;
			}
			if (player.isShiftKeyDown()) {
				cyclePenAt(level, pos, player);
				return true;
			}
			return tryDismount(cradle, player);
		}
		if (!cradle.canTakePassenger()) {
			player.displayClientMessage(Component.translatable("message.radaraddon.naval_landing_pod.full"), true);
			return false;
		}
		boolean ok = player.startRiding(cradle, true);
		if (ok) {
			holdRider(player);
			markBoarded(player);
		}
		return ok;
	}

	public static int cyclePenAt(Level level, BlockPos pos, Player player) {
		if (level == null || pos == null || level.isClientSide()) {
			return 0;
		}
		NavalLandingPodBlockEntity be = podBe(level, pos);
		if (be == null) {
			return 0;
		}
		int next = be.cyclePen();
		NavalLandingPodProjectile cradle = findCradle(level, pos, be.getPodId());
		if (cradle != null) {
			cradle.setPen(next);
		}
		tellPen(player, next);
		return next;
	}

	public static int cyclePenOn(NavalLandingPodProjectile pod, Player player) {
		if (pod == null || pod.level().isClientSide()) {
			return 0;
		}
		int next = pod.getPen() >= MAX_PEN ? 1 : pod.getPen() + 1;
		pod.setPen(next);
		syncPenToBlock(pod);
		tellPen(player, next);
		return next;
	}

	public static void tellPen(@Nullable Player player, int pen) {
		if (player == null) {
			return;
		}
		player.displayClientMessage(Component.translatable("message.radaraddon.naval_landing_pod.pen", clampPen(pen)), true);
	}

	@Nullable
	public static NavalLandingPodBlockEntity podBe(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		if (ExistingBlockEntities.blockState(level, pos).getBlock() instanceof NavalLandingPodBlock) {
			BlockEntity be = ExistingBlockEntities.get(level, pos);
			if (be instanceof NavalLandingPodBlockEntity pod) {
				return pod;
			}
		}
		return null;
	}

	@Nullable
	public static NavalLandingPodProjectile spawnCradle(Level level, BlockPos pos, NavalLandingPodBlockEntity be) {
		if (!(level instanceof ServerLevel) || pos == null || be == null) {
			return null;
		}
		Vec3 at = toWorld(level, Vec3.atCenterOf(pos));
		if (at == null) {
			return null; // 船的变换拿不到：不在船坞坐标刷座舱
		}
		NavalLandingPodProjectile cradle = RadarAddonMod.NAVAL_LANDING_POD_ENTITY.get().create(level);
		if (cradle == null) {
			return null;
		}
		cradle.setPodId(be.ensureId());
		cradle.setPen(be.getPen());
		cradle.setBlockAnchor(pos);
		cradle.enterCradle();
		cradle.setPos(at.x, at.y, at.z);
		level.addFreshEntity(cradle);
		registerCradle(cradle);
		return cradle;
	}

	@Nullable
	public static NavalLandingPodProjectile findCradle(Level level, BlockPos pos, UUID podId) {
		if (level == null || podId == null) {
			return null;
		}
		Integer id = CRADLES.get(podId);
		if (id != null) {
			Entity e = level.getEntity(id);
			if (e instanceof NavalLandingPodProjectile cradle && cradle.isCradled() && podId.equals(cradle.getPodId())) {
				return cradle;
			}
		}
		if (pos == null) {
			return null;
		}
		AABB box = new AABB(pos).inflate(8.0);
		List<NavalLandingPodProjectile> found = level.getEntitiesOfClass(
				NavalLandingPodProjectile.class, box, e -> e != null && e.isCradled() && podId.equals(e.getPodId()));
		return found.isEmpty() ? null : found.get(0);
	}

	public static void transferRiders(Level level, NavalLandingPodProjectile flying) {
		transferRiders(level, flying, true);
	}

	/**
	 * 把座舱里的人换到刚出膛的仓里。按 PodId 找原舱；炮弹块没带 PodId 时，只在出膛那一刻（{@code atSpawn}）
	 * 认领<strong>本门炮</strong>里那一个有人的座舱（{@link #ownCannonCradle}），不再捡 192 格内任意有人座舱。
	 */
	public static void transferRiders(Level level, NavalLandingPodProjectile flying, boolean atSpawn) {
		if (level == null || level.isClientSide() || flying == null || flying.isCradled()) {
			return;
		}
		UUID id = flying.getPodId();
		if (NavalLandingPodAdopt.mayAdopt(id != null, atSpawn, flying.isExperienceRide())) {
			NavalLandingPodProjectile own = ownCannonCradle(level, flying);
			if (own != null && own.getPodId() != null) {
				flying.setPodId(own.getPodId());
				id = own.getPodId();
			}
		}
		if (id == null) {
			return;
		}
		final UUID podId = id;
		List<NavalLandingPodProjectile> cradles = new ArrayList<>();
		Integer mapped = CRADLES.get(podId);
		if (mapped != null) {
			Entity e = level.getEntity(mapped);
			if (e instanceof NavalLandingPodProjectile cradle && cradle != flying && cradle.isCradled()) {
				cradles.add(cradle);
			}
		}
		AABB box = flying.getBoundingBox().inflate(256.0);
		for (NavalLandingPodProjectile extra : level.getEntitiesOfClass(
				NavalLandingPodProjectile.class, box,
				e -> e != null && e != flying && e.isCradled() && podId.equals(e.getPodId()))) {
			if (!cradles.contains(extra)) {
				cradles.add(extra);
			}
		}
		for (NavalLandingPodProjectile cradle : cradles) {
			List<Entity> riders = new ArrayList<>(cradle.getPassengers());
			for (Entity rider : riders) {
				if (rider == null || !rider.isAlive()) {
					continue;
				}
				cradle.permitDismount();
				rider.stopRiding();
				rider.startRiding(flying, true);
				holdRider(rider);
			}
			unregisterCradle(cradle);
			cradle.discard();
		}
	}

	/**
	 * 只要仓还活着就锁人。碰撞/潜行走近方块不能把人挤下来；出舱只走 {@link #tryDismount}。
	 */
	public static boolean shouldKeepRiders(@Nullable NavalLandingPodProjectile pod) {
		return pod != null && pod.isAlive();
	}

	/**
	 * 落地壳、地上方块仓、{@code /landingpod 体验} 可以主动出舱。进膛/实弹飞行不行。
	 */
	public static boolean canVoluntaryExit(@Nullable NavalLandingPodProjectile pod) {
		if (pod == null || !pod.isAlive()) {
			return false;
		}
		if (pod.isExperienceRide()) {
			return true;
		}
		if (pod.isLanded()) {
			return true;
		}
		if (pod.isInFlight() || !pod.isCradled()) {
			return false;
		}
		if (pod.level() != null && pod.level().isClientSide()) {
			return pod.isCradled();
		}
		return findWorldBlockAnchor(pod.level(), pod) != null;
	}

	public static boolean tryDismount(@Nullable NavalLandingPodProjectile pod, @Nullable Player player) {
		if (pod == null || player == null || !pod.hasPassenger(player)) {
			return false;
		}
		if (inBoardGrace(player) && !pod.isLanded() && !pod.isExperienceRide()) {
			return false;
		}
		if (!canVoluntaryExit(pod)) {
			return false;
		}
		pod.permitDismount();
		SHIFT_ARMED.remove(player.getUUID());
		player.stopRiding();
		return true;
	}

	public static void markBoarded(@Nullable Player player) {
		if (player == null || player.level() == null) {
			return;
		}
		BOARD_AT.put(player.getUUID(), player.level().getGameTime());
	}

	public static boolean inBoardGrace(@Nullable Player player) {
		if (player == null || player.level() == null) {
			return false;
		}
		Long at = BOARD_AT.get(player.getUUID());
		if (at == null) {
			return false;
		}
		return player.level().getGameTime() - at < BOARD_GRACE;
	}

	/**
	 * 船坞格转到世界坐标；地上方块原样返回。坐上去的人必须在世界坐标，否则会进 2.8e7 再被救回。
	 */
	@Nullable
	public static Vec3 toWorld(@Nullable Level level, @Nullable Vec3 pos) {
		if (pos == null) {
			return null;
		}
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return pos;
		}
		if (!VS2ShipOps.looksLikeShipyardCoord(pos)) {
			return pos;
		}
		// 船坞格换不出世界坐标（船没了/变换缺失）就返回 null，调用方放弃这次动作，不把人放进船坞坐标。
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(pos));
		if (ship == null) {
			return null;
		}
		Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship, pos.x, pos.y, pos.z);
		if (world != null && VS2ShipOps.isReasonableWorldPos(world)) {
			return world;
		}
		return null;
	}

	public static boolean ignoresPodCollision(@Nullable Entity entity) {
		if (entity == null) {
			return false;
		}
		if (entity instanceof NavalLandingPodProjectile pod && pod.isCradled()) {
			return true;
		}
		return entity.getVehicle() instanceof NavalLandingPodProjectile;
	}

	public static boolean clientWorldPodNearby(@Nullable Level level, @Nullable BlockPos origin) {
		if (level == null || origin == null) {
			return false;
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos p = origin.offset(dx, dy, dz);
					if (ExistingBlockEntities.blockState(level, p).getBlock() instanceof NavalLandingPodBlock) {
						return true;
					}
				}
			}
		}
		return false;
	}

	@Nullable
	public static Vec3 findWorldBlockAnchor(Level level, NavalLandingPodProjectile cradle) {
		if (level == null || cradle == null || cradle.getPodId() == null) {
			return null;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return null;
		}
		BlockPos stored = cradle.blockAnchor();
		if (ExistingBlockEntities.blockState(level, stored).getBlock() instanceof NavalLandingPodBlock) {
			return toWorld(level, Vec3.atCenterOf(stored));
		}
		UUID id = cradle.getPodId();
		BlockPos origin = cradle.blockPosition();
		Vec3[] found = new Vec3[1];
		ExistingBlockEntities.forEach(level, origin, 16, 16, 16, be -> {
			if (found[0] != null) {
				return;
			}
			if (be instanceof NavalLandingPodBlockEntity pod && id.equals(pod.getPodId())) {
				Vec3 at = toWorld(level, Vec3.atCenterOf(be.getBlockPos()));
				if (at != null) {
					found[0] = at;
					cradle.setBlockAnchor(be.getBlockPos());
				}
			}
		});
		return found[0];
	}

	public static String spawnRide(@Nullable ServerPlayer player) {
		if (player == null || player.level() == null) {
			return "没有玩家";
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(player.level()) || !(player.level() instanceof ServerLevel sl)) {
			return "这里不能刷登陆仓";
		}
		if (player.getVehicle() instanceof NavalLandingPodProjectile sitting) {
			sitting.permitDismount();
			player.stopRiding();
			releaseRider(player);
		}
		NavalLandingPodProjectile pod = RadarAddonMod.NAVAL_LANDING_POD_ENTITY.get().create(sl);
		if (pod == null) {
			return "登陆仓实体创建失败";
		}
		Vec3 look = player.getLookAngle();
		Vec3 pos = player.position().add(look.x * 3.0, 16.0, look.z * 3.0);
		pod.setPodId(UUID.randomUUID());
		pod.setPen(1);
		pod.setCradled(false);
		pod.setLanded(false);
		pod.setExperienceRide(true);
		pod.setInvisible(false);
		pod.setNoGravity(false);
		pod.noPhysics = false;
		pod.moveTo(pos.x, pos.y, pos.z, player.getYRot(), player.getXRot());
		Vec3 motion = new Vec3(look.x * 1.6, 0.12, look.z * 1.6);
		pod.setDeltaMovement(motion);
		pod.setOrientation(motion);
		sl.addFreshEntity(pod);
		boolean ok = player.startRiding(pod, true);
		if (ok) {
			holdRider(player);
			return "已把你送进空中登陆仓。空手短按右键，或松开 Shift 再按，即可下来。";
		}
		return "登陆仓已刷出，但没坐上去";
	}

	@Nullable
	public static Vec3 findContraptionAnchor(Level level, NavalLandingPodProjectile cradle) {
		if (level == null || cradle == null || cradle.getPodId() == null) {
			return null;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return null;
		}
		Vec3 tracked = followTrackedContraption(level, cradle);
		if (tracked != null) {
			return tracked;
		}
		Vec3 near = searchContraptions(level, cradle, 96.0);
		if (near != null) {
			return near;
		}
		if (!cradle.getPassengers().isEmpty() && cradle.tickCount % 20 == 0) {
			return searchContraptions(level, cradle, 2048.0);
		}
		return null;
	}

	@Nullable
	private static Vec3 followTrackedContraption(Level level, NavalLandingPodProjectile cradle) {
		int tracked = cradle.trackedContraptionId();
		if (tracked == 0) {
			return null;
		}
		Entity e = level.getEntity(tracked);
		if (!(e instanceof AbstractContraptionEntity ce) || !ce.isAlive()) {
			return null;
		}
		Vec3 at = podOnContraption(ce, cradle);
		if (at == null) {
			cradle.setTrackedContraptionId(0);
		}
		return at;
	}

	@Nullable
	private static Vec3 searchContraptions(Level level, NavalLandingPodProjectile cradle, double inflate) {
		UUID id = cradle.getPodId();
		AABB box = cradle.getBoundingBox().inflate(inflate);
		for (AbstractContraptionEntity ce : level.getEntitiesOfClass(AbstractContraptionEntity.class, box)) {
			if (ce == null || !ce.isAlive()) {
				continue;
			}
			Contraption c = ce.getContraption();
			if (c == null || c.getBlocks() == null) {
				continue;
			}
			for (StructureTemplate.StructureBlockInfo info : c.getBlocks().values()) {
				if (!containedIsThisPod(info, id, cradle)) {
					continue;
				}
				Vec3 local = Vec3.atCenterOf(info.pos());
				cradle.setTrackedContraptionId(ce.getId());
				return ce.toGlobalVector(local, 1.0f);
			}
			if (c.presentBlockEntities == null) {
				continue;
			}
			for (java.util.Map.Entry<BlockPos, BlockEntity> e : c.presentBlockEntities.entrySet()) {
				if (e == null || e.getValue() == null) {
					continue;
				}
				BlockEntity be = e.getValue();
				if (!(be instanceof IBigCannonBlockEntity cbe)) {
					continue;
				}
				StructureTemplate.StructureBlockInfo contained;
				try {
					contained = cbe.cannonBehavior().block();
				} catch (Throwable ignored) {
					continue;
				}
				if (!containedIsThisPod(contained, id, cradle)) {
					continue;
				}
				BlockPos localPos = e.getKey() != null ? e.getKey() : be.getBlockPos();
				cradle.setTrackedContraptionId(ce.getId());
				return ce.toGlobalVector(Vec3.atCenterOf(localPos), 1.0f);
			}
		}
		return null;
	}

	@Nullable
	private static Vec3 podOnContraption(AbstractContraptionEntity ce, NavalLandingPodProjectile cradle) {
		if (ce == null || cradle == null) {
			return null;
		}
		Contraption c = ce.getContraption();
		if (c == null || c.getBlocks() == null) {
			return null;
		}
		UUID id = cradle.getPodId();
		for (StructureTemplate.StructureBlockInfo info : c.getBlocks().values()) {
			if (!containedIsThisPod(info, id, cradle)) {
				continue;
			}
			return ce.toGlobalVector(Vec3.atCenterOf(info.pos()), 1.0f);
		}
		if (c.presentBlockEntities == null) {
			return null;
		}
		for (java.util.Map.Entry<BlockPos, BlockEntity> e : c.presentBlockEntities.entrySet()) {
			if (e == null || e.getValue() == null || !(e.getValue() instanceof IBigCannonBlockEntity cbe)) {
				continue;
			}
			StructureTemplate.StructureBlockInfo contained;
			try {
				contained = cbe.cannonBehavior().block();
			} catch (Throwable ignored) {
				continue;
			}
			if (!containedIsThisPod(contained, id, cradle)) {
				continue;
			}
			BlockPos localPos = e.getKey() != null ? e.getKey() : e.getValue().getBlockPos();
			return ce.toGlobalVector(Vec3.atCenterOf(localPos), 1.0f);
		}
		return null;
	}

	@Nullable
	public static Vec3 findAnchor(Level level, NavalLandingPodProjectile cradle) {
		Vec3 world = findWorldBlockAnchor(level, cradle);
		if (world != null) {
			return world;
		}
		Vec3 stuckCannon = followTrackedCannon(level, cradle);
		if (stuckCannon != null) {
			return stuckCannon;
		}
		Vec3 contained = findWorldContainedAnchor(level, cradle);
		if (contained != null) {
			return contained;
		}
		return findContraptionAnchor(level, cradle);
	}

	/**
	 * 地上没拆的巨炮/CBC 炮管里已经装着登陆仓（装载器 ram 完世界格是空气）。
	 */
	@Nullable
	public static Vec3 findWorldContainedAnchor(Level level, NavalLandingPodProjectile cradle) {
		if (level == null || cradle == null || cradle.getPodId() == null) {
			return null;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return null;
		}
		UUID id = cradle.getPodId();
		Vec3[] found = new Vec3[1];
		ExistingBlockEntities.forEach(level, cradle.blockPosition(), 48, 48, 48, be -> {
			if (found[0] != null) {
				return;
			}
			if (!(be instanceof IBigCannonBlockEntity cbe)) {
				return;
			}
			StructureTemplate.StructureBlockInfo contained;
			try {
				contained = cbe.cannonBehavior().block();
			} catch (Throwable ignored) {
				return;
			}
			if (!containedIsThisPod(contained, id, cradle)) {
				return;
			}
			cradle.setTrackedCannonPos(be.getBlockPos());
			found[0] = toWorld(level, Vec3.atCenterOf(be.getBlockPos()));
		});
		return found[0];
	}

	private static boolean containedIsThisPod(@Nullable StructureTemplate.StructureBlockInfo contained,
			UUID id, NavalLandingPodProjectile cradle) {
		if (contained == null || contained.state() == null
				|| !(contained.state().getBlock() instanceof NavalLandingPodBlock)) {
			return false;
		}
		UUID tagId = podIdFromTag(contained.nbt());
		if (id.equals(tagId)) {
			return true;
		}
		return tagId == null && cradle != null && !cradle.getPassengers().isEmpty();
	}

	public static void applyNbt(NavalLandingPodProjectile projectile, @Nullable CompoundTag tag) {
		if (projectile == null) {
			return;
		}
		projectile.setPen(penFromTag(tag));
		UUID id = podIdFromTag(tag);
		if (id == null && tag != null && tag.contains("BlockEntityTag", CompoundTag.TAG_COMPOUND)) {
			id = podIdFromTag(tag.getCompound("BlockEntityTag"));
		}
		if (id != null) {
			projectile.setPodId(id);
		}
	}

	@Nullable
	private static Vec3 followTrackedCannon(Level level, NavalLandingPodProjectile cradle) {
		BlockPos pos = cradle.trackedCannonPos();
		if (pos == null || cradle.getPodId() == null) {
			return null;
		}
		BlockEntity be = ExistingBlockEntities.get(level, pos);
		if (!(be instanceof IBigCannonBlockEntity cbe)) {
			return null;
		}
		StructureTemplate.StructureBlockInfo contained;
		try {
			contained = cbe.cannonBehavior().block();
		} catch (Throwable ignored) {
			return null;
		}
		if (!containedIsThisPod(contained, cradle.getPodId(), cradle)) {
			cradle.setTrackedCannonPos(null);
			return null;
		}
		return toWorld(level, Vec3.atCenterOf(pos));
	}

	private static final double OWN_CANNON_SEARCH = 192.0;

	/**
	 * 正在开火的那门炮（{@code CannonStackPenalty} 在 {@code fireShot} 期间压栈的炮）里、有人的座舱。
	 * 拿不到开火上下文时，只认跟踪装配体包围盒外扩 {@link NavalLandingPodAdopt#OWN_CANNON_REACH} 格内包住出膛仓的座舱。
	 */
	@Nullable
	static NavalLandingPodProjectile ownCannonCradle(Level level, NavalLandingPodProjectile flying) {
		if (level == null || flying == null) {
			return null;
		}
		Entity firing = null;
		try {
			firing = com.yourname.radaraddon.cannon.CannonStackPenalty.peekPoce();
		} catch (Throwable ignored) {
		}
		int firingId = firing != null ? firing.getId() : 0;
		NavalLandingPodProjectile best = null;
		double bestD = Double.MAX_VALUE;
		AABB box = flying.getBoundingBox().inflate(OWN_CANNON_SEARCH);
		for (NavalLandingPodProjectile cradle : level.getEntitiesOfClass(NavalLandingPodProjectile.class, box,
				e -> e != null && e != flying && e.isCradled() && !e.getPassengers().isEmpty())) {
			int tracked = cradle.trackedContraptionId();
			boolean withinReach = false;
			if (tracked != 0 && firingId == 0) {
				Entity ce = level.getEntity(tracked);
				withinReach = ce instanceof AbstractContraptionEntity && ce.isAlive()
						&& ce.getBoundingBox().inflate(NavalLandingPodAdopt.OWN_CANNON_REACH).contains(flying.position());
			}
			if (!NavalLandingPodAdopt.isOwnCannon(tracked, firingId, withinReach)) {
				continue;
			}
			double d = cradle.distanceToSqr(flying);
			if (d < bestD) {
				bestD = d;
				best = cradle;
			}
		}
		return best;
	}

	public static boolean onLaunchShip(Level level, BlockPos pos, Entity projectile) {
		if (level == null || pos == null || projectile == null) {
			return false;
		}
		long launch = BreadMissileVsSafety.launchShipId(projectile);
		if (launch == 0L) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		return ship != null && VS2ReflectionHelper.getShipId(ship) == launch;
	}

	private static void syncPenToBlock(NavalLandingPodProjectile pod) {
		if (pod == null || pod.getPodId() == null) {
			return;
		}
		ExistingBlockEntities.forEach(pod.level(), pod.blockPosition(), 8, 8, 8, be -> {
			if (be instanceof NavalLandingPodBlockEntity stored && pod.getPodId().equals(stored.getPodId())) {
				stored.setPen(pod.getPen());
			}
		});
	}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent event) {
		// NG-E1 L6：区块重载的舱不再抢座舱乘员；FakeLevel 先判。
		if (event.getLevel().isClientSide() || event.loadedFromDisk()
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(event.getLevel())) {
			return;
		}
		Entity e = event.getEntity();
		if (e instanceof NavalLandingPodProjectile pod && !pod.isCradled()) {
			transferRiders(event.getLevel(), pod);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onMount(EntityMountEvent event) {
		Entity vehicle = event.getEntityBeingMounted();
		Entity rider = event.getEntityMounting();
		if (!(vehicle instanceof NavalLandingPodProjectile pod) || rider == null) {
			return;
		}
		if (event.isDismounting()) {
			if (pod.isLanded() || pod.isExperienceRide()) {
				SHIFT_ARMED.remove(rider.getUUID());
				BOARD_AT.remove(rider.getUUID());
				releaseRider(rider);
				return;
			}
			if (rider instanceof Player player && inBoardGrace(player)) {
				event.setCanceled(true);
				holdRider(rider);
				return;
			}
			if (shouldKeepRiders(pod) && rider.isAlive() && !pod.consumeDismountPermit()) {
				event.setCanceled(true);
				holdRider(rider);
				return;
			}
			SHIFT_ARMED.remove(rider.getUUID());
			BOARD_AT.remove(rider.getUUID());
			releaseRider(rider);
			return;
		}
		SHIFT_ARMED.remove(rider.getUUID());
		holdRider(rider);
		if (rider instanceof Player player) {
			markBoarded(player);
		}
	}

	@SubscribeEvent
	public static void onLivingTick(LivingEvent.LivingTickEvent event) {
		LivingEntity living = event.getEntity();
		if (living == null) {
			return;
		}
		Entity vehicle = living.getVehicle();
		if (!(vehicle instanceof NavalLandingPodProjectile pod)) {
			SHIFT_ARMED.remove(living.getUUID());
			return;
		}
		holdRider(living);
		if (living.level().isClientSide() || !(living instanceof Player player)) {
			return;
		}
		if (!canVoluntaryExit(pod)) {
			return;
		}
		if (pod.isLanded() || pod.isExperienceRide()) {
			if (player.isShiftKeyDown()) {
				tryDismount(pod, player);
			}
			return;
		}
		if (inBoardGrace(player)) {
			return;
		}
		if (!player.isShiftKeyDown()) {
			SHIFT_ARMED.add(player.getUUID());
			return;
		}
		if (SHIFT_ARMED.remove(player.getUUID())) {
			tryDismount(pod, player);
		}
	}

	@SubscribeEvent
	public static void onRiderUse(PlayerInteractEvent event) {
		if (event == null || event.getLevel() == null || event.getLevel().isClientSide()) {
			return;
		}
		if (!(event instanceof PlayerInteractEvent.RightClickEmpty
				|| event instanceof PlayerInteractEvent.RightClickItem
				|| event instanceof PlayerInteractEvent.RightClickBlock)) {
			return;
		}
		Player player = event.getEntity();
		if (player == null || !(player.getVehicle() instanceof NavalLandingPodProjectile pod)) {
			return;
		}
		if (!canVoluntaryExit(pod)) {
			return;
		}
		if (tryDismount(pod, player)) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onAttack(LivingAttackEvent event) {
		if (event.getEntity() == null || !(event.getEntity().getVehicle() instanceof NavalLandingPodProjectile)) {
			return;
		}
		if (event.getSource().is(DamageTypes.IN_WALL)
				|| event.getSource().is(DamageTypes.FALL)
				|| event.getSource().is(DamageTypes.FLY_INTO_WALL)
				|| event.getSource().is(DamageTypes.CRAMMING)
				|| event.getSource().is(DamageTypes.DROWN)) {
			event.setCanceled(true);
		}
	}
}
