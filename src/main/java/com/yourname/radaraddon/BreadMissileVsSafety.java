package com.yourname.radaraddon;

import com.yourname.radaraddon.bread.rpg.BreadRpgFlight;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * VS2 船体发射/投弹安全：
 * <ul>
 *   <li>继承本舰世界速度（否则相对船体“悬停”，移动船/俯冲机易撞弹自爆）</li>
 *   <li>记录 launch_ship；未离开本舰包围盒前忽略对本舰撞击、禁止近炸</li>
 * </ul>
 */
public final class BreadMissileVsSafety {
	public static final String NBT_LAUNCH_SHIP = "launch_ship";
	public static final String NBT_SPAWN_X = "radaraddon_spawn_x";
	public static final String NBT_SPAWN_Y = "radaraddon_spawn_y";
	public static final String NBT_SPAWN_Z = "radaraddon_spawn_z";
	/** First launch-context call came after the round had already flown: its position is no launch point. */
	public static final String NBT_CTX_LATE = "radaraddon_ctx_late";
	/** A first call this many ticks after spawn is "late" (the launch chain itself stamps at tick 0-1). */
	public static final int CTX_LATE_TICKS = 3;

	static boolean lateFirstContext(int tickCount) {
		return tickCount > CTX_LATE_TICKS;
	}
	public static final String NBT_INERTIA = "radaraddon_vs_inertia";
	/** 发射瞬间本舰世界速度（格/tick），空空极速上限叠这一项。 */
	public static final String NBT_VS_SPD = "radaraddon_vs_spd";
	public static final String NBT_MUZZLE_DX = "radaraddon_muzzle_dx";
	public static final String NBT_MUZZLE_DY = "radaraddon_muzzle_dy";
	public static final String NBT_MUZZLE_DZ = "radaraddon_muzzle_dz";

	/** 最短保险时间（tick）；火箭巢改用挂架 GUI 写在弹上的值 */
	public static final int ARMING_TICKS = 25;
	public static final String NBT_ARM_TICKS = "radaraddon_arm_ticks";
	/** 地面发射：离出生点世界距离 */
	public static final double MIN_ARM_DISTANCE = 12.0;
	/** 相对本舰 AABB 外表面的安全余量（块）——只用于撞本舰忽略/近炸，不当 noclip */
	public static final double HULL_CLEARANCE = 8.0;
	/** 无论武装与否，前若干 tick 一律忽略对本舰撞击（防追尾） */
	public static final int LAUNCH_SHIP_IGNORE_TICKS = 60;
	/** 出膛穿模只给离开体素的短窗口。60 tick 无碰撞会穿墙、无重力，看起来下落极慢。 */
	public static final int EJECT_NOCLIP_TICKS = com.yourname.radaraddon.munition.BombReleaseKinematics.NOCLIP_TICKS;
	/** 单位方向水平分量低于此值视为近垂直：yaw 限速跟，避免 atan2 噪声抽动。约 70° 俯仰。 */
	public static final double STEEP_HORIZ = 0.35;
	/** 再陡则 xz atan2 无意义，保持当前 yaw。约 85°。 */
	public static final double VERTICAL_HORIZ = 0.08;
	/** 陡升时每 tick 最多跟这么多度：小转弯能跟上，180° 噪声进不来。 */
	public static final float STEEP_YAW_STEP = 12.0F;
	/** 陡升时单 tick yaw 跳过此值当噪声，不跟。 */
	public static final float STEEP_YAW_REJECT = 50.0F;
	private static final double ARROW_GRAVITY = com.yourname.radaraddon.munition.BombReleaseKinematics.NOCLIP_GRAVITY;
	private static final String NBT_NOCLIP = "radaraddon_launch_noclip";
	public static final String NBT_AABB_PASS_UNTIL = "radaraddon_aabb_pass_until";
	public static final String NBT_AABB_SHIP = "radaraddon_aabb_ship";
	/** RLV-2: rack / muzzle block the round was launched from (BlockPos.asLong). New key; written once. */
	public static final String NBT_RELEASE_LOCAL = "radaraddon_release_local";
	public static final String NBT_RACK_BLOCK = "radaraddon_rack_block";
	/** RLV-2: per-tick cache of the hull clearance probe (game time, result). */
	private static final String NBT_CLEAR_T = "radaraddon_clear_t";
	private static final String NBT_CLEAR_V = "radaraddon_clear_v";
	/** TC-2 rule 4 (new transient keys): last seat distance in the launch ship's frame, and this tick's hold answer. */
	private static final String NBT_SEAT_D = "radaraddon_seat_d";
	private static final String NBT_HOLD_V = "radaraddon_hold_v";
	private static final Map<UUID, ResourceKey<Level>> LAUNCH_NOCLIP = new ConcurrentHashMap<>();
	/** 客户端无 launch_ship 同步：出膛期间本地 noclip，避免 VS 碰撞在本机改方块。 */
	private static final Map<UUID, Entity> CLIENT_NOCLIP = new ConcurrentHashMap<>();
	private static Field arrowInGroundField;
	private static Field arrowInGroundTimeField;

	private BreadMissileVsSafety() {}

	public static void rememberLaunchContext(Entity entity) {
		if (entity == null || entity.level() == null) return;
		com.yourname.radaraddon.wingman.WingmanContactRegistry.stampActiveLaunch(entity);
		CompoundTag nbt = entity.getPersistentData();
		boolean first = !nbt.contains(NBT_SPAWN_X);
		if (first) {
			nbt.putDouble(NBT_SPAWN_X, entity.getX());
			nbt.putDouble(NBT_SPAWN_Y, entity.getY());
			nbt.putDouble(NBT_SPAWN_Z, entity.getZ());
			if (lateFirstContext(entity.tickCount)) nbt.putBoolean(NBT_CTX_LATE, true);
		}
		// The launch ship is inferred from the round's position once, while it is still at the launcher. Re-inferring
		// whenever it is 0 stamped the TARGET as the launch ship once the round stood in the target's shipyard (an
		// AbstractArrow hit moves it there), and isOwnShipBlast then cancelled the hit (logs 11-01: 65 blasts, "hits on AI
		// ships break nothing"). A ground launch stays 0 for good.
		// Handheld RPGs stamp their carrier at launch; a target hull must never become their launch ship.
		if (first && !BreadRpgFlight.isRocket(entity) && !nbt.getBoolean(NBT_CTX_LATE) && nbt.getLong(NBT_LAUNCH_SHIP) == 0L) {
			Object ship = VS2ReflectionHelper.getShipManagingPos(entity.level(), BlockPos.containing(entity.position()));
			long id = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
			if (id != 0L) nbt.putLong(NBT_LAUNCH_SHIP, id);
		}
		if (entity.level() instanceof ServerLevel sl) {
			long sid = nbt.getLong(NBT_LAUNCH_SHIP);
			if (sid != 0L) {
				int iff = com.yourname.radaraddon.IffRegistry.get(sl, sid);
				if (iff != 0) nbt.putInt(com.yourname.radaraddon.item.LaserPointerOps.NBT_LAUNCH_IFF, iff);
			}
		}
		if (entity instanceof AbstractArrow arrow) {
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		}
	}

	/**
	 * 用挂架/发射器方块坐标记发射舰（优先于弹体出生点，避免落在附属结构上记错船）。
	 */
	public static void rememberLaunchContextAt(Entity entity, BlockPos rackOrMuzzle) {
		if (entity == null || entity.level().isClientSide()) return;
		rememberLaunchContext(entity);
		if (rackOrMuzzle == null || !(entity.level() instanceof ServerLevel sl)) return;
		if (!entity.getPersistentData().contains(NBT_RACK_BLOCK)) {
			entity.getPersistentData().putLong(NBT_RACK_BLOCK, rackOrMuzzle.asLong());
		}
		if (com.yourname.radaraddon.wingman.WingmanContactRegistry.isWingmanId(
				entity.getPersistentData().getLong(NBT_LAUNCH_SHIP))) {
			return;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, rackOrMuzzle);
		long id = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
		if (id != 0L) {
			entity.getPersistentData().putLong(NBT_LAUNCH_SHIP, id);
            // Tracking can start after VS has advanced the ship. Keep the actual release point in ship space.
            if (entity.tickCount == 0 && !entity.getPersistentData().contains(NBT_RELEASE_LOCAL)) {
                Vec3 p = entity.position();
                Vec3 local = VS2ReflectionHelper.worldPosToShipyard(ship, p.x, p.y, p.z);
                if (local != null && local.distanceToSqr(Vec3.atCenterOf(rackOrMuzzle)) <= 32 * 32) {
                    CompoundTag point = new CompoundTag();
                    point.putDouble("x", local.x); point.putDouble("y", local.y); point.putDouble("z", local.z);
                    entity.getPersistentData().put(NBT_RELEASE_LOCAL, point);
                }
            }
			int iff = com.yourname.radaraddon.IffRegistry.get(sl, id);
			if (iff != 0) entity.getPersistentData().putInt(com.yourname.radaraddon.item.LaserPointerOps.NBT_LAUNCH_IFF, iff);
		}
	}

	/**
	 * 出膛撞本舰：取消爆炸并清 inGround，避免 AbstractArrow 嵌进船体下一 tick discard。
	 */
	public static boolean skipLaunchHit(Entity projectile, HitResult hit) {
		if (!shouldIgnoreImpact(projectile, hit) && !isOwnShipHit(projectile, hit)) return false;
		noteIgnoredHit(projectile, hit);
		unstickLaunchCollision(projectile);
		return true;
	}

	/** TC-2 rule 5: one throttled line per ignored hit kind (own hull = rule 1, anything else = launch / fuse guards). */
	public static void noteIgnoredHit(Entity projectile, HitResult hit) {
		if (projectile == null || hit == null || projectile.level().isClientSide()) return;
		com.yourname.radaraddon.destruction.TerminalDiag.declined(projectile,
				isOwnShipHit(projectile, hit) ? "ignore_hit:own_hull" : "ignore_hit:launch_guard", hit.getLocation());
	}

	/** 取消撞击后清 inGround / 开 noclip，客户端也要做，否则 VS 会在本机改方块。 */
	public static void unstickLaunchCollision(Entity projectile) {
		if (!(projectile instanceof AbstractArrow arrow)) return;
		clearInGround(arrow);
		boolean keep = wantsLaunchNoclip(projectile);
		if (keep) {
			arrow.setNoPhysics(true);
			arrow.hasImpulse = true;
			if (projectile.level() instanceof ServerLevel sl) {
				LAUNCH_NOCLIP.put(projectile.getUUID(), sl.dimension());
				projectile.getPersistentData().putBoolean(NBT_NOCLIP, true);
			}
		}
	}

	/** tick 里 inGround 时调用：仍在本舰/穿模窗口则清掉落地标记，不要 discard。 */
	public static boolean skipLaunchInGround(AbstractArrow arrow) {
		if (arrow == null) return false;
		rememberLaunchContext(arrow);
		boolean noclip = wantsLaunchNoclip(arrow);
		boolean ownStuck = occupyingLaunchShip(arrow);
		boolean vlsTube = stillInVlsTube(arrow);
		boolean keep = noclip || ownStuck || vlsTube || aabbPassActive(arrow);
		if (!keep) return false;
		clearInGround(arrow);
		if (noclip || vlsTube) {
			arrow.setNoPhysics(true);
		}
		if (vlsTube && arrow.getDeltaMovement().lengthSqr() < 0.09) {
			Vec3 u = com.yourname.radaraddon.munition.VlsFlight.up(arrow);
			arrow.setDeltaMovement(u.scale(1.35));
		}
		arrow.hasImpulse = true;
		return true;
	}

	public static boolean stillInVlsTube(Entity entity) {
		if (entity == null || !isVlsLike(entity) || entity.tickCount > 160) return false;
		if (entity.tickCount < 40) return true;
		if (insideCollision(entity)) return true;
		var nbt = entity.getPersistentData();
		if (!nbt.contains(NBT_SPAWN_X)) return entity.tickCount < 100;
		Vec3 spawn = new Vec3(nbt.getDouble(NBT_SPAWN_X), nbt.getDouble(NBT_SPAWN_Y), nbt.getDouble(NBT_SPAWN_Z));
		return entity.position().distanceTo(spawn) < com.yourname.radaraddon.munition.VlsFlight.TUBE_CLEAR_M;
	}

	public static void onClientJoin(Entity entity) {
		if (entity == null || entity.level() == null || !entity.level().isClientSide()) return;
		if (BreadRpgFlight.isRocket(entity)) return;
		if (!isMunition(entity)) return;
		rememberLaunchContext(entity);
		CLIENT_NOCLIP.put(entity.getUUID(), entity);
		if (entity instanceof AbstractArrow arrow) {
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
			arrow.setNoPhysics(true);
			clearInGround(arrow);
		}
	}

	public static void tickClientNoclip(Level level) {
		if (level == null || !level.isClientSide() || CLIENT_NOCLIP.isEmpty()) return;
		Iterator<Map.Entry<UUID, Entity>> it = CLIENT_NOCLIP.entrySet().iterator();
		while (it.hasNext()) {
			Entity ent = it.next().getValue();
			if (ent == null || !ent.isAlive() || ent.level() != level) {
				it.remove();
				continue;
			}
			// RPG flight owns its arrow movement flag; this pool must neither enable nor disable it.
			if (BreadRpgFlight.isRocket(ent)) {
				ent.getPersistentData().remove(NBT_NOCLIP);
				it.remove();
				continue;
			}
			rememberLaunchContext(ent);
			// RLV-4: the client has no launch ship, so wantsLaunchNoclip ends at 8 ticks while the server may still hold
			// (holdForHullClearance). The client arrow then hit the hull locally: inGround -> dud (no exhaust) during
			// freefall or discard (the round vanished) after ignition. Hold here too while any ship voxel is near.
			boolean keep = wantsLaunchNoclip(ent) || clientHullHold(ent);
			if (ent instanceof AbstractArrow arrow) {
				if (keep) {
					clearInGround(arrow);
					arrow.setNoPhysics(true);
					ent.hasImpulse = true;
					applyNoclipGravity(arrow);
				} else {
					// No snapOldTransform here (RLV-4): on the client it froze the round for one tick (xo = x).
					if (arrow.isNoPhysics()) {
						arrow.setNoPhysics(false);
					}
					ent.getPersistentData().remove(NBT_NOCLIP);
					it.remove();
				}
			} else {
				it.remove();
			}
		}
	}

	/**
	 * 无制导火箭 / 自由落体航弹 / 远火箭弹道：禁止 Join 从附近玩家 locked_ship 偷锁。
	 * 激光远火箭只跟光斑，不跟雷达锁舰。
	 */
	public static boolean rejectsFireControlLock(Entity entity) {
		if (entity == null) {
			return true;
		}
		if (BreadRpgFlight.isRocket(entity)) return true;
		if (entity instanceof com.yourname.radaraddon.fleet.S25RocketEntity) return true;
		String n = entity.getClass().getSimpleName().toLowerCase();
		if (n.contains("rocketstanshewu")) {
			return true;
		}
		if (n.contains("farrocket")) {
			return true;
		}
		if (n.contains("firebomb")) {
			return true;
		}
		if (n.equals("bombtansheentity")) {
			return true;
		}
		if (n.contains("clusterbomb")) {
			return true;
		}
		if (n.contains("mediumbomb")) {
			return true;
		}
		if (n.contains("highresistancebomb")) {
			return true;
		}
		return false;
	}

	public static boolean isFlameProjectile(Entity entity) {
		if (entity == null) return false;
		if (entity instanceof com.yourname.radaraddon.bread.entity.FireballtansheEntity) {
			return true;
		}
		String n = entity.getClass().getName().toLowerCase();
		return n.contains("fireball") && n.contains("tanshe");
	}

	public static boolean isDecoyProjectile(Entity entity) {
		return entity instanceof com.yourname.radaraddon.bread.entity.CountermeasureEntity;
	}

	/** 只认本模组实体。别的 mod 导弹可进 RWR/近防索引，但不能走我们的惯性/消撞/制导。 */
	public static boolean isRadaraddonEntity(Entity entity) {
		if (entity == null) {
			return false;
		}
		ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
		return id != null && RadarAddonMod.MOD_ID.equals(id.getNamespace());
	}

	public static boolean isMunition(Entity entity) {
		if (entity == null || isFlameProjectile(entity) || isDecoyProjectile(entity)) return false;
		String n = entity.getClass().getName().toLowerCase();
		return n.contains("missile") || n.contains("rocket") || n.contains("tanshe")
				|| n.contains("agm") || n.contains("cruise") || n.contains("jdam")
				|| n.contains("bomb");
	}

	public static boolean isPodRocket(Entity entity) {
		return entity instanceof com.yourname.radaraddon.bread.entity.RocketstanshewuEntity;
	}

	/** 挂架 GUI 写下的引信；未写的火箭巢默认 8 tick。 */
	public static int armingTicks(Entity entity) {
		if (entity == null) return ARMING_TICKS;
		var nbt = entity.getPersistentData();
		// Named AAM / air-defence rounds arm after MunitionArmingRule.AIR_DEFENSE_TICKS, not 25 (user 11-02: close R-37M
		// hits refused unarmed, no damage). A stamped fuse still wins; own-ship guards are separate and unchanged.
		var fleet = com.yourname.radaraddon.fleet.FleetRound.of(entity);
		return MunitionArmingRule.ticks(nbt.contains(NBT_ARM_TICKS) ? Math.max(0, nbt.getInt(NBT_ARM_TICKS)) : -1,
				com.yourname.radaraddon.aam.AamRackSettings.FUSE_MAX,
				isPodRocket(entity) ? com.yourname.radaraddon.aam.AamRackSettings.ROCKET_FUSE_DEFAULT : -1,
				fleet != null && fleet.airDefense());
	}

	public static void stampPodRocketFuse(Entity entity, Level level, BlockPos rack) {
		if (!isPodRocket(entity) || level == null) return;
		int fuse = com.yourname.radaraddon.aam.RackTune.readRocket(level, rack).fuseTicks();
		entity.getPersistentData().putInt(NBT_ARM_TICKS,
				net.minecraft.util.Mth.clamp(fuse, 0, com.yourname.radaraddon.aam.AamRackSettings.FUSE_MAX));
	}

	/**
	 * 挂架出膛：短暂穿本机碰撞。否则 AbstractArrow 嵌进机翼/座舱后 {@code inGround}，
	 * 面包实体下一 tick 直接 discard——只有发射音、挂架看起来没动、看不见弹。
	 */
	public static void markLaunchNoclip(Entity entity) {
		if (entity == null || entity.level().isClientSide() || isFlameProjectile(entity) || isDecoyProjectile(entity)) return;
		if (BreadRpgFlight.isRocket(entity)) return;
		rememberLaunchContext(entity);
		entity.getPersistentData().putBoolean(NBT_NOCLIP, true);
		if (entity instanceof AbstractArrow arrow) {
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
			arrow.setNoPhysics(true);
			clearInGround(arrow);
		}
		if (entity.level() instanceof ServerLevel sl) {
			LAUNCH_NOCLIP.put(entity.getUUID(), sl.dimension());
		}
	}

	public static void tickLaunchNoclip(ServerLevel level) {
		if (level == null || LAUNCH_NOCLIP.isEmpty()) return;
		Iterator<Map.Entry<UUID, ResourceKey<Level>>> it = LAUNCH_NOCLIP.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, ResourceKey<Level>> e = it.next();
			if (!e.getValue().equals(level.dimension())) continue;
			Entity ent = level.getEntity(e.getKey());
			if (ent == null || !ent.isAlive()) {
				it.remove();
				continue;
			}
			if (BreadRpgFlight.isRocket(ent)) {
				ent.getPersistentData().remove(NBT_NOCLIP);
				it.remove();
				continue;
			}
			boolean keep = wantsLaunchNoclip(ent);
			if (aabbPassActive(ent)) {
				long sid = ent.getPersistentData().getLong(NBT_AABB_SHIP);
				// Swept, not the end point only: at 4-8 blocks/tick a 1-2 block hull lies between two samples and the
				// round crossed the whole ship in noclip (user 10-21). Back up to just before the hull so the
				// next arrow tick hits it through the normal impact guards.
				var contact = sid != 0L ? com.yourname.radaraddon.vs2.ShipAimContact.sweep(level, ent, sid) : null;
				if (contact != null) {
					Vec3 v = ent.getDeltaMovement();
					Vec3 at = v.lengthSqr() > 1.0e-6 ? contact.worldLocation().subtract(v.normalize().scale(0.5))
							: contact.worldLocation();
					ent.setPos(at.x, at.y, at.z);
				}
				if (contact != null || sid != 0L && WorldShipRayClip.hasCollisionVoxel(ent.level(), ent.position(), sid)) {
					clearAabbPass(ent);
					keep = wantsLaunchNoclip(ent);
				} else {
					keep = true;
				}
			}
			if (ent instanceof AbstractArrow arrow) {
				if (keep) {
					clearInGround(arrow);
					arrow.setNoPhysics(true);
					ent.hasImpulse = true;
					applyNoclipGravity(arrow);
					nudgeOffLaunchHull(ent);
				} else {
					if (arrow.isNoPhysics()) {
						arrow.setNoPhysics(false);
						snapOldTransform(ent);
					}
					ent.getPersistentData().remove(NBT_NOCLIP);
					it.remove();
				}
			} else {
				it.remove();
			}
		}
	}

	public static boolean isInGround(AbstractArrow arrow) {
		if (arrow == null) return false;
		try {
			if (arrowInGroundField == null) {
				arrowInGroundField = AbstractArrow.class.getDeclaredField("inGround");
				arrowInGroundField.setAccessible(true);
			}
			return arrowInGroundField.getBoolean(arrow);
		} catch (Exception ignored) {
			return false;
		}
	}

	public static void clearInGround(AbstractArrow arrow) {
		if (arrow == null) return;
		try {
			if (arrowInGroundField == null) {
				arrowInGroundField = AbstractArrow.class.getDeclaredField("inGround");
				arrowInGroundField.setAccessible(true);
			}
			arrowInGroundField.setBoolean(arrow, false);
		} catch (Exception ignored) {
		}
		try {
			if (arrowInGroundTimeField == null) {
				arrowInGroundTimeField = AbstractArrow.class.getDeclaredField("inGroundTime");
				arrowInGroundTimeField.setAccessible(true);
			}
			arrowInGroundTimeField.setInt(arrow, 0);
		} catch (Exception ignored) {
		}
	}

	/**
	 * 把本舰发射点世界速度叠到弹体上（只做一次）：线速度 + ω×r。
	 * VS 速度为块/秒，实体 deltaMovement 为块/tick，故 /20。
	 * Join 时若 shoot() 还没写初速则跳过，等下一 tick；已有初速则可立刻叠，避免生成包无舰速。
	 */
	public static void applyLaunchInertia(Entity entity) {
		applyLaunchInertia(entity, false);
	}

	/** shoot() 已写入初速后立刻叠舰速（挂架：须在 {@code addFreshEntity} 之前）。 */
	public static void applyLaunchInertiaNow(Entity entity) {
		applyLaunchInertia(entity, true, true);
	}

	/**
	 * 射击计算机弹道：只叠舰速，不加 +0.32 管口余量。
	 * 高抛 40s 时那 0.32 会把落点拉出约 80m。
	 */
	public static void applyLaunchInertiaNowBallistic(Entity entity) {
		applyLaunchInertia(entity, true, false);
	}

	private static void applyLaunchInertia(Entity entity, boolean immediate) {
		applyLaunchInertia(entity, immediate, true);
	}

	private static void applyLaunchInertia(Entity entity, boolean immediate, boolean barrelBoost) {
		if (entity == null || entity.level().isClientSide()) return;
		// RPG launch prepares its platform velocity itself; never shift its already checked flight segment.
		if (BreadRpgFlight.isRocket(entity)) return;
		if (!isRadaraddonEntity(entity)) return;
		CompoundTag nbt = entity.getPersistentData();
		if (nbt.getBoolean(NBT_INERTIA)) return;
		rememberLaunchContext(entity);
		if (!immediate && entity.tickCount < 1 && entity.getDeltaMovement().lengthSqr() < 1.0e-10) return;

		Vec3 shipVelMps = platformVelocityMps(entity);
		applyLaunchInertiaWith(entity, nbt, shipVelMps, barrelBoost);
	}

	/** Launch platform's world velocity at the round (blocks/s): wingman, VS ship point velocity, or cached ship. */
	private static Vec3 platformVelocityMps(Entity entity) {
		Vec3 shipVelMps = Vec3.ZERO;
		boolean fromWingman = false;
		long launch = launchShipId(entity);
		if (entity.level() instanceof ServerLevel sl
				&& com.yourname.radaraddon.wingman.WingmanContactRegistry.isWingmanId(launch)) {
			var wm = com.yourname.radaraddon.wingman.WingmanContactRegistry.resolveLaunch(sl, launch);
			if (wm != null) {
				fromWingman = true;
				Vec3 air = wm.getDeltaMovement();
				if (air != null && air.lengthSqr() > 1.0e-10) {
					// 僚机速度已是格/tick。记成米/秒后走下面同一条 /20 与极速账，避免叠两次、极速却不加平台速度。
					shipVelMps = air.scale(20.0);
				}
			}
		}
		if (!fromWingman && launch != 0
				&& !com.yourname.radaraddon.wingman.WingmanContactRegistry.isWingmanId(launch)
				&& entity.level() instanceof ServerLevel sl) {
			Object ship = VS2ReflectionHelper.getShipById(sl, launch);
			if (ship == null) {
				ship = VS2ReflectionHelper.getShipManagingPos(sl, BlockPos.containing(entity.position()));
			}
			if (ship != null) {
				shipVelMps = VS2ReflectionHelper.getPointWorldVelocity(ship, entity.position());
			} else {
				var cached = VsShipCache.get(sl, launch);
				if (cached.isPresent()) shipVelMps = cached.get().vel();
			}
		}
		return shipVelMps == null ? Vec3.ZERO : shipVelMps;
	}

	/** RLV-3: this round was cold-ejected (no rail boost); AamDropSafe uses it for the freefall drag and ignition. */
	public static final String NBT_COLD_EJECT = "radaraddon_cold_eject";
	/** RLV-6: slide speed along the rack axis given at release (b/t); the client draws it (RackReleasePacket). */
	public static final String NBT_COLD_SLIDE = "radaraddon_cold_slide";

	/**
	 * RLV-3 cold eject (rack AAMs, called instead of {@link #applyLaunchInertiaNow} before {@code addFreshEntity}): from a
	 * platform at {@link ColdEject#MIN_PLATFORM_BPT} or more the round keeps the platform's point velocity plus
	 * {@link ColdEject#EJECT_BPT} along {@code downWorld}, with no rail speed, barrel boost or 0.55-block jump. Slower /
	 * ground platforms keep the rail launch. Returns true when ejected.
	 */
	public static boolean applyColdEjectNow(Entity entity, @Nullable Vec3 axis, @Nullable Vec3 downWorld,
			boolean pathBlocked) {
		if (entity == null || entity.level().isClientSide() || !isRadaraddonEntity(entity)) return false;
		CompoundTag nbt = entity.getPersistentData();
		if (nbt.getBoolean(NBT_INERTIA)) return nbt.getBoolean(NBT_COLD_EJECT);
		rememberLaunchContext(entity);
		Vec3 shipVelMps = platformVelocityMps(entity);
		Vec3 add = shipVelMps.scale(1.0 / 20.0);
		Vec3 down = downWorld == null || downWorld.lengthSqr() < 1.0e-10 ? new Vec3(0.0, -1.0, 0.0) : downWorld.normalize();
		if (!ColdEject.allowed(-down.y, pathBlocked) || axis == null || axis.lengthSqr() < 1.0e-8) {
			applyLaunchInertiaWith(entity, nbt, shipVelMps, true);
			return false;
		}
		Vec3 ax = axis.normalize();
		double slide = ColdEject.slideBpt(add.dot(ax));
		double[] v = ColdEject.releaseVelocity(add.x, add.y, add.z, down.x, down.y, down.z, ax.x, ax.y, ax.z, slide);
		nbt.putDouble(NBT_COLD_SLIDE, slide);
		nbt.putDouble(NBT_VS_SPD, add.length());
		entity.setDeltaMovement(v[0], v[1], v[2]);
		entity.hasImpulse = true;
		Vec3 n = axis.normalize();
		nbt.putDouble(NBT_MUZZLE_DX, n.x);
		nbt.putDouble(NBT_MUZZLE_DY, n.y);
		nbt.putDouble(NBT_MUZZLE_DZ, n.z);
		nbt.putBoolean(NBT_INERTIA, true);
		nbt.putBoolean(NBT_COLD_EJECT, true);
		alignLookToDir(entity, n, true);
		snapOldTransform(entity);
		return true;
	}

	private static void applyLaunchInertiaWith(Entity entity, CompoundTag nbt, Vec3 shipVelMps, boolean barrelBoost) {
		// 块/秒 → 块/tick
		Vec3 add = shipVelMps.scale(1.0 / 20.0);
		nbt.putDouble(NBT_VS_SPD, add.length());
		Vec3 muzzle = entity.getDeltaMovement();
		if (add.lengthSqr() > 1.0e-10) {
			entity.setDeltaMovement(muzzle.add(add));
			entity.hasImpulse = true;
		}
		Vec3 axis = Vec3.ZERO;
		if (muzzle.lengthSqr() > 1.0e-6) {
			axis = muzzle.normalize();
		} else if (nbt.contains(AamDropSafe.NBT_LAUNCH_DX)) {
			axis = new Vec3(nbt.getDouble(AamDropSafe.NBT_LAUNCH_DX),
					nbt.getDouble(AamDropSafe.NBT_LAUNCH_DY),
					nbt.getDouble(AamDropSafe.NBT_LAUNCH_DZ));
			if (axis.lengthSqr() > 1.0e-8) axis = axis.normalize();
		}
		if (axis.lengthSqr() > 1.0e-8) {
			if (barrelBoost) {
				double extra = 0.32 + Math.min(1.8, add.length() * 0.55);
				entity.setDeltaMovement(entity.getDeltaMovement().add(axis.scale(extra)));
			}
			entity.setPos(entity.getX() + axis.x * 0.55, entity.getY() + axis.y * 0.55, entity.getZ() + axis.z * 0.55);
			entity.hasImpulse = true;
			nbt.putDouble(NBT_MUZZLE_DX, axis.x);
			nbt.putDouble(NBT_MUZZLE_DY, axis.y);
			nbt.putDouble(NBT_MUZZLE_DZ, axis.z);
		}
		nbt.putBoolean(NBT_INERTIA, true);
		pinSpawnToWorld(entity);
		if (axis.lengthSqr() > 1.0e-8) {
			alignLookToDir(entity, axis, true);
		}
		snapOldTransform(entity);
	}

	/**
	 * 钉世界已回滚。调用点保留，不再改坐标。
	 */
	public static void pinSpawnToWorld(Entity entity) {
	}

	/**
	 * 钉世界已回滚。不再拦截 {@code setPos}。
	 * @return 永远 false
	 */
	public static boolean handlePinnedSetPos(Entity entity, double x, double y, double z) {
		return false;
	}

	/** 避免客户端用 (0,0,0)→现位 插值造成回溯感 */
	public static void snapOldTransform(Entity entity) {
		if (entity == null) return;
		entity.xo = entity.getX();
		entity.yo = entity.getY();
		entity.zo = entity.getZ();
		entity.xOld = entity.getX();
		entity.yOld = entity.getY();
		entity.zOld = entity.getZ();
		entity.yRotO = entity.getYRot();
		entity.xRotO = entity.getXRot();
	}

	public static long launchShipId(Entity entity) {
		return entity == null ? 0L : entity.getPersistentData().getLong(NBT_LAUNCH_SHIP);
	}

	/** 发射瞬间本舰世界速度（格/tick）。空空极速 = 自身极速 + 此值。 */
	public static double launchSpeedStackBpt(Entity entity) {
		if (entity == null) return 0.0;
		return Math.max(0.0, entity.getPersistentData().getDouble(NBT_VS_SPD));
	}

	/** 是否仍处在发射本舰（含余量）包围盒内 */
	public static boolean stillInsideLaunchShip(Entity entity) {
		if (entity == null || entity.level() == null) return false;
		rememberLaunchContext(entity);
		long launch = launchShipId(entity);
		if (launch == 0) return false;
		return stillInsideShipId(entity, launch);
	}

	public static boolean stillInsideShipId(Entity entity, long shipId) {
		if (entity == null || entity.level() == null || shipId == 0L) return false;
		Level level = entity.level();
		Vec3 pos = entity.position();
		if (level instanceof ServerLevel sl) {
			var cached = VsShipCache.get(sl, shipId);
			if (cached.isPresent()) {
				VsShipCache.CachedShip ship = cached.get();
				Vec3 c = ship.predictedPos(sl.getGameTime());
				double hx = Math.max(ship.dx() * 0.5, 2.0) + HULL_CLEARANCE;
				double hy = Math.max(ship.dy() * 0.5, 2.0) + HULL_CLEARANCE;
				double hz = Math.max(ship.dz() * 0.5, 2.0) + HULL_CLEARANCE;
				AABB hull = new AABB(c.x - hx, c.y - hy, c.z - hz, c.x + hx, c.y + hy, c.z + hz);
				return hull.contains(pos);
			}
		}
		Object ship = VS2ReflectionHelper.getShipById(level, shipId);
		if (ship == null) return false;
		AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
		if (aabb == null) return false;
		return aabb.inflate(HULL_CLEARANCE).contains(pos);
	}

	/** 弹体世界坐标是否仍占着发射舰体素（不是膨胀 AABB）。大船空盒子会把 100 格外的弹当成“还在船上”。 */
	public static boolean occupyingLaunchShip(Entity entity) {
		if (entity == null || entity.level() == null) return false;
		rememberLaunchContext(entity);
		long launch = launchShipId(entity);
		if (launch == 0L) return false;
		return occupyingShip(entity.level(), entity.position(), entity.getDeltaMovement(), launch);
	}

	/** 出膛 noclip：短窗口，或还嵌在发射舰方块里。垂发按出管距离，不要 24 tick 就关（陆基会嵌进地、客户端 discard）。 */
	public static boolean wantsLaunchNoclip(Entity entity) {
		if (entity == null) return false;
		if (BreadRpgFlight.isRocket(entity)) return false;
		if (aabbPassActive(entity)) return true;
		if (isVlsLike(entity) && stillInVlsTube(entity)) return true;
		if (isPodRocket(entity)) {
			int fuse = armingTicks(entity);
			int window = fuse <= 0 ? 2 : Math.min(EJECT_NOCLIP_TICKS, Math.max(2, fuse));
			return entity.tickCount < window || occupyingLaunchShip(entity);
		}
		// TC-2 rule 4: a rack missile with a launch ship ends its noclip by separation (clear AND moving away from its seat
		// in the hull's frame), not after a fixed tick count; bombs and ground launches keep the plain window.
		boolean separates = separationHold(entity);
		if ((entity.tickCount < EJECT_NOCLIP_TICKS && !separates) || occupyingLaunchShip(entity)) return true;
		if (holdForHullClearance(entity)) return true;
		if (entity instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity
				&& entity.tickCount < com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.airborneSafeTicks(entity)) {
			return true;
		}
		return false;
	}

	/**
	 * RLV-2: a rack round (spawned at its seat, inside its own pylon) keeps noclip after {@link #EJECT_NOCLIP_TICKS}
	 * until no launch-ship voxel is within {@link LaunchClearance#RADIUS} of its body (one body length ahead/behind
	 * along its velocity), against the hull pose of THIS tick plus a sweep for the physics thread's lead. Capped at
	 * {@link LaunchClearance#MAX_HOLD_TICKS}. Ground launches (no ship) and non-rack rounds keep the old window.
	 * Server only: the client has no launch ship (its noclip ends at the plain window, as before).
	 */
	static boolean holdForHullClearance(Entity entity) {
		if (entity == null || !(entity.level() instanceof ServerLevel sl)) return false;
		CompoundTag nbt = entity.getPersistentData();
		if (!nbt.contains(NBT_RACK_BLOCK)) return false;
		// Rack missiles only (RLV-2 scope; TV / ATGM rack rounds are not in AamDropSafe's cold-launch list). Bombs also carry NBT_RACK_BLOCK (BombDropSafe stamps the rack) but keep the fixed
		// EJECT_NOCLIP_TICKS window: the NB-1 bombsight predicts their fall with exactly that window, and the noclip tick
		// (applyNoclipGravity + nudgeOffLaunchHull) is not the arrow tick, so a longer, hull-dependent window moves the impact.
		if (BombDropSafe.isDropTagged(entity)) return false;
		long launch = launchShipId(entity);
		if (launch == 0L || com.yourname.radaraddon.wingman.WingmanContactRegistry.isWingmanId(launch)) return false;
		long now = sl.getGameTime();
		if (nbt.contains(NBT_CLEAR_T) && nbt.getLong(NBT_CLEAR_T) == now) {
			return nbt.getBoolean(NBT_HOLD_V);
		}
		boolean clear = entity.tickCount >= LaunchClearance.MAX_HOLD_TICKS || hullClear(sl, entity, launch);
		// TC-2 rule 4: distance from the rack seat in the launch ship's own frame (the rack block lives in its shipyard),
		// measured every tick from launch; the hold ends once the round is clear AND that distance grows.
		double prev = nbt.contains(NBT_SEAT_D) ? nbt.getDouble(NBT_SEAT_D) : Double.NaN;
		double seat = seatDistance(sl, entity, launch, BlockPos.of(nbt.getLong(NBT_RACK_BLOCK)));
		if (Double.isFinite(seat)) nbt.putDouble(NBT_SEAT_D, seat); else nbt.remove(NBT_SEAT_D);
		// A rack that is not on the launch ship (no seat in its frame) keeps the old clearance-only rule.
		boolean hold = Double.isFinite(seat) || Double.isFinite(prev)
				? LaunchClearance.holdNoclip(entity.tickCount, true, clear, prev, seat)
				: LaunchClearance.holdNoclip(entity.tickCount, true, clear);
		nbt.putLong(NBT_CLEAR_T, now);
		nbt.putBoolean(NBT_CLEAR_V, clear);
		nbt.putBoolean(NBT_HOLD_V, hold);
		return hold;
	}

	/** TC-2 rule 4: does this round end its launch noclip by separation (rack missile with a launch ship)? */
	static boolean separationHold(Entity entity) {
		if (entity == null || !(entity.level() instanceof ServerLevel)) return false;
		CompoundTag nbt = entity.getPersistentData();
		if (!nbt.contains(NBT_RACK_BLOCK) || BombDropSafe.isDropTagged(entity)) return false;
		long launch = launchShipId(entity);
		return launch != 0L && !com.yourname.radaraddon.wingman.WingmanContactRegistry.isWingmanId(launch);
	}

	/** Distance from the rack seat in the launch ship's frame, or NaN when the rack is not on that ship. */
	private static double seatDistance(ServerLevel sl, Entity entity, long launch, BlockPos rack) {
		Object ship = VS2ReflectionHelper.getShipById(sl, launch);
		if (ship == null) return Double.NaN;
		Object rackShip = VS2ReflectionHelper.getShipManagingPos(sl, rack);
		if (rackShip == null || VS2ReflectionHelper.getShipId(rackShip) != launch) return Double.NaN;
		Vec3 local = com.yourname.radaraddon.vs2.VsPhysics.pointToLocal(ship, entity.position(), false);
		return local == null ? Double.NaN : local.distanceTo(Vec3.atCenterOf(rack));
	}

	private static boolean hullClear(ServerLevel sl, Entity entity, long launch) {
		Vec3 p = entity.position();
		Vec3 v = entity.getDeltaMovement();
		// Unpowered rounds fall (noclip adds ARROW_GRAVITY itself); a motor's push is not predicted.
		double g = entity.isNoGravity() ? 0.0 : -ARROW_GRAVITY;
		double[] seg = LaunchClearance.segments(p.x, p.y, p.z, v.x, v.y, v.z, 0.0, g, 0.0,
				com.yourname.radaraddon.vs2.ShipVoxelNear.motion(sl, launch));
		return !com.yourname.radaraddon.vs2.ShipVoxelNear.any(sl, launch, seg, LaunchClearance.RADIUS);
	}

	/**
	 * RLV-4 client mirror of {@link #holdForHullClearance}: the client does not know the launch ship, so it holds while
	 * ANY loaded ship has a voxel within {@link LaunchClearance#RADIUS} of the round's body / short look-ahead.
	 */
	static boolean clientHullHold(Entity entity) {
		if (entity == null || !entity.level().isClientSide() || entity.tickCount >= LaunchClearance.MAX_HOLD_TICKS) {
			return false;
		}
		if (entity.tickCount < EJECT_NOCLIP_TICKS) return true;
		Vec3 p = entity.position();
		Vec3 v = entity.getDeltaMovement();
		double g = entity.isNoGravity() ? 0.0 : -ARROW_GRAVITY;
		return com.yourname.radaraddon.vs2.ShipVoxelNear.anyShipNearClient(entity.level(), p, v, g, LaunchClearance.RADIUS);
	}

	/** RLV-2 2c: a ground rack (no launch ship) does not hit the block it was launched from. */
	public static boolean hitsOwnRackBlock(Entity projectile, HitResult hit) {
		if (projectile == null || hit == null || hit.getType() != HitResult.Type.BLOCK
				|| !(hit instanceof BlockHitResult bhr)) {
			return false;
		}
		CompoundTag nbt = projectile.getPersistentData();
		if (!nbt.contains(NBT_RACK_BLOCK) || launchShipId(projectile) != 0L) return false;
		return bhr.getBlockPos().asLong() == nbt.getLong(NBT_RACK_BLOCK);
	}

	public static boolean isVlsLike(Entity entity) {
		if (entity == null) return false;
		String n = entity.getClass().getSimpleName().toLowerCase();
		return n.contains("groundmissile") || n.contains("groundnuclear") || n.contains("ground_nuclear");
	}

	private static boolean insideCollision(Entity entity) {
		if (entity == null || entity.level() == null) return false;
		BlockPos p = BlockPos.containing(entity.position());
		var st = entity.level().getBlockState(p);
		return !st.isAir() && !st.getCollisionShape(entity.level(), p).isEmpty();
	}

	private static boolean occupyingShip(Level level, Vec3 pos, Vec3 vel, long shipId) {
		if (level == null || pos == null || shipId == 0L) return false;
		if (WorldShipRayClip.hasCollisionVoxel(level, pos, shipId)) return true;
		if (WorldShipRayClip.hasCollisionVoxel(level, pos.add(0.0, -0.25, 0.0), shipId)) return true;
		if (vel != null && vel.lengthSqr() > 1.0e-8) {
			Vec3 n = vel.normalize();
			if (WorldShipRayClip.hasCollisionVoxel(level, pos.add(n.scale(0.4)), shipId)) return true;
		}
		return false;
	}

	public static boolean aabbPassActive(Entity entity) {
		if (entity == null || entity.level() == null) return false;
		long until = entity.getPersistentData().getLong(NBT_AABB_PASS_UNTIL);
		return until > 0L && entity.level().getGameTime() < until;
	}

	/**
	 * VS 船空 AABB 命中：穿过去，不要停在盒子面上来回抽。体素碰到或 12 tick 后关掉。
	 */
	public static void beginAabbPass(Entity projectile, long shipId) {
		if (projectile == null || projectile.level() == null) return;
		if (BreadRpgFlight.isRocket(projectile)) return;
		CompoundTag nbt = projectile.getPersistentData();
		nbt.putLong(NBT_AABB_PASS_UNTIL, projectile.level().getGameTime() + 12L);
		if (shipId != 0L) nbt.putLong(NBT_AABB_SHIP, shipId);
		nbt.putBoolean(NBT_NOCLIP, true);
		if (projectile instanceof AbstractArrow arrow) {
			clearInGround(arrow);
			arrow.setNoPhysics(true);
			arrow.hasImpulse = true;
		}
		if (projectile.level() instanceof ServerLevel sl) {
			LAUNCH_NOCLIP.put(projectile.getUUID(), sl.dimension());
		}
	}

	public static void clearAabbPass(Entity entity) {
		if (entity == null) return;
		entity.getPersistentData().remove(NBT_AABB_PASS_UNTIL);
		entity.getPersistentData().remove(NBT_AABB_SHIP);
	}

	/** AbstractArrow 约定：朝向飞行速度（世界速度 = 航迹）。 */
	public static void alignLookToFlight(Entity entity, boolean snapOld) {
		if (entity == null) return;
		alignLookToDir(entity, entity.getDeltaMovement(), snapOld);
	}

	/**
	 * 姿态跟给出的世界方向，不要跟「舰速+出膛」的合速度。
	 * 高速船上合速度≈舰速，模型会先拧一圈再飞。
	 * 近垂直时 yaw 限速跟上航迹，拒绝 180° atan2 噪声；不要整段锁出膛轴，否则小转弯模型不转。
	 */
	public static void alignLookToDir(Entity entity, Vec3 dir, boolean snapOld) {
		if (entity == null || dir == null || dir.lengthSqr() < 1.0e-8) return;
		Vec3 n = dir.normalize();
		double horiz = Math.sqrt(n.x * n.x + n.z * n.z);
		float xRot = (float) Math.toDegrees(Math.atan2(n.y, horiz));
		float yRot = yawFromDir(n);
		float curYaw = entity.getYRot();
		if (!Float.isFinite(yRot) || horiz < VERTICAL_HORIZ) {
			yRot = yawFromDir(muzzleDir(entity));
			if (!Float.isFinite(yRot)) {
				yRot = curYaw;
			}
		} else if (horiz < STEEP_HORIZ && !snapOld) {
			float delta = Mth.wrapDegrees(yRot - curYaw);
			if (Math.abs(delta) > STEEP_YAW_REJECT) {
				yRot = curYaw;
			} else {
				yRot = Mth.wrapDegrees(curYaw + Mth.clamp(delta, -STEEP_YAW_STEP, STEEP_YAW_STEP));
			}
		}
		yRot = Mth.wrapDegrees(yRot);
		xRot = Mth.wrapDegrees(xRot);
		entity.setYRot(yRot);
		entity.setXRot(xRot);
		boolean wrapSnap = snapOld
				|| Math.abs(yRot - entity.yRotO) > 180.0f
				|| Math.abs(xRot - entity.xRotO) > 180.0f
				|| Math.abs(Mth.wrapDegrees(yRot - entity.yRotO)) > 160.0f
				|| Math.abs(Mth.wrapDegrees(xRot - entity.xRotO)) > 160.0f;
		if (wrapSnap) {
			entity.yRotO = yRot;
			entity.xRotO = xRot;
		}
	}

	private static float yawFromDir(@Nullable Vec3 dir) {
		if (dir == null || dir.lengthSqr() < 1.0e-8) {
			return Float.NaN;
		}
		double h = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
		if (h < 1.0e-6) {
			return Float.NaN;
		}
		return (float) Math.toDegrees(Math.atan2(dir.x, dir.z));
	}

	@Nullable
	public static Vec3 muzzleDir(Entity entity) {
		if (entity == null) return null;
		CompoundTag nbt = entity.getPersistentData();
		if (nbt.contains(NBT_MUZZLE_DX)) {
			Vec3 d = new Vec3(nbt.getDouble(NBT_MUZZLE_DX), nbt.getDouble(NBT_MUZZLE_DY), nbt.getDouble(NBT_MUZZLE_DZ));
			if (d.lengthSqr() > 1.0e-8) return d.normalize();
		}
		if (nbt.contains(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_LX)) {
			Vec3 d = new Vec3(
					nbt.getDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_LX),
					nbt.getDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_LY),
					nbt.getDouble(com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_LZ));
			if (d.lengthSqr() > 1.0e-8) return d.normalize();
		}
		if (nbt.contains(AamDropSafe.NBT_LAUNCH_DX)) {
			Vec3 d = new Vec3(nbt.getDouble(AamDropSafe.NBT_LAUNCH_DX),
					nbt.getDouble(AamDropSafe.NBT_LAUNCH_DY), nbt.getDouble(AamDropSafe.NBT_LAUNCH_DZ));
			if (d.lengthSqr() > 1.0e-8) return d.normalize();
		}
		if (nbt.contains(BombDropSafe.NBT_HX)) {
			Vec3 d = new Vec3(nbt.getDouble(BombDropSafe.NBT_HX),
					nbt.getDouble(BombDropSafe.NBT_HY), nbt.getDouble(BombDropSafe.NBT_HZ));
			if (d.lengthSqr() > 1.0e-8) return d.normalize();
		}
		return null;
	}

	/**
	 * 出膛前几 tick 锁挂架世界轴；之后跟速度。
	 * 弹道弹 noclip 可持续 40 tick，但不能一直锁离轨俯仰，否则机动时 yaw 点头。
	 * 炸弹跟重力速度，不要跟挂架轴打 8 tick。
	 */
	public static void restoreMuzzleLook(Entity entity) {
		if (entity == null) return;
		if (entity instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity) {
			return;
		}
		if (BombDropSafe.isDropTagged(entity)) {
			Vec3 v = entity.getDeltaMovement();
			if (v.lengthSqr() > 1.0e-8) {
				alignLookToDir(entity, v, entity.tickCount <= 2);
			}
			return;
		}
		if (entity.tickCount > EJECT_NOCLIP_TICKS) {
			if (AamDropSafe.inFreefall(entity)) {
				Vec3 m = muzzleDir(entity);
				if (m != null) {
					alignLookToDir(entity, m, false);
				}
				return;
			}
			Vec3 v = entity.getDeltaMovement();
			if (v.lengthSqr() > 1.0e-8) {
				alignLookToDir(entity, v, false);
			}
			return;
		}
		Vec3 m = muzzleDir(entity);
		if (m == null) return;
		alignLookToDir(entity, m, entity.tickCount <= 2);
	}

	/** noPhysics 分支不走箭矢重力；短 noclip 里自己补，否则投弹前几秒几乎不掉。 */
	private static void applyNoclipGravity(AbstractArrow arrow) {
		if (arrow == null || arrow.isNoGravity() || isVlsLike(arrow)) return;
		arrow.setDeltaMovement(arrow.getDeltaMovement().add(0.0, -ARROW_GRAVITY, 0.0));
	}

	/** 还嵌在发射舰体素里时沿相对速度再推一把，低 TPS 时船体物理帧可能追上弹。 */
	private static void nudgeOffLaunchHull(Entity entity) {
		// RLV-4: a cold-ejected round starts inside its rack block by design; a 0.25 b/t push here made the 4 m/s
		// eject ~9 m/s and, with a stale cached ship speed, pushed it fore/aft ("thrown" again).
		if (entity == null || entity.getPersistentData().getBoolean(NBT_COLD_EJECT) || !occupyingLaunchShip(entity)) return;
		Vec3 vel = entity.getDeltaMovement();
		long launch = launchShipId(entity);
		Vec3 shipBt = Vec3.ZERO;
		if (launch != 0L && entity.level() instanceof ServerLevel sl) {
			var cached = VsShipCache.get(sl, launch);
			if (cached.isPresent()) shipBt = cached.get().vel().scale(1.0 / 20.0);
		}
		Vec3 rel = vel.subtract(shipBt);
		Vec3 axis = rel.lengthSqr() > 1.0e-6 ? rel.normalize()
				: (vel.lengthSqr() > 1.0e-6 ? vel.normalize() : new Vec3(0.0, 1.0, 0.0));
		if (rel.dot(axis) < 0.28) {
			entity.setDeltaMovement(vel.add(axis.scale(0.25)));
			entity.hasImpulse = true;
		}
	}

	public static boolean isArmed(Entity entity) {
		if (entity == null) return true;
		rememberLaunchContext(entity);
		// 空空挂架弹：强制 2 秒近炸保险（含自由落体阶段）
		if (AamDropSafe.suppressProximity(entity)) return false;
		if (AamDropSafe.isDud(entity)) return false;
		if (BombDropSafe.inFuse(entity)) return false;
		if (entity.tickCount < armingTicks(entity)) return false;

		// 还嵌在发射舰方块里（移动船用世界出生距离不可靠）→ 未武装
		if (occupyingLaunchShip(entity)) return false;
		// 火箭巢只认挂架 GUI 引信，不再叠 12 格通用保险
		if (isPodRocket(entity)) return true;

		CompoundTag nbt = entity.getPersistentData();
		Vec3 spawn = new Vec3(nbt.getDouble(NBT_SPAWN_X), nbt.getDouble(NBT_SPAWN_Y), nbt.getDouble(NBT_SPAWN_Z));
		long launch = launchShipId(entity);
		// A late-recorded spawn is where the round was when first looked at (often the impact point): it has flown.
		if (nbt.getBoolean(NBT_CTX_LATE)) return true;
		if (launch == 0) {
			return entity.position().distanceTo(spawn) >= MIN_ARM_DISTANCE;
		}
		// 已离开船体：视为武装（不必再卡世界出生距离，船本身在动）
		return true;
	}

	/** 若目标船就是发射本舰，清掉目标，避免甲板上近炸自爆。 */
	public static boolean rejectOwnShipTarget(Entity entity) {
		if (entity == null) return false;
		rememberLaunchContext(entity);
		long launch = launchShipId(entity);
		if (launch == 0) return false;
		CompoundTag nbt = entity.getPersistentData();
		long target = nbt.getLong("target_ship");
		if (target == 0) target = nbt.getLong("ai_target_ship");
		if (target == 0) target = nbt.getLong("sonar_lock_ship");
		if (target != 0 && target == launch) {
			nbt.remove("target_ship");
			nbt.remove("ai_target_ship");
			nbt.remove("sonar_lock_ship");
			nbt.putBoolean("\u5750\u6807\u6a21\u5f0f", false);
			nbt.remove("target_x");
			nbt.remove("target_y");
			nbt.remove("target_z");
			nbt.remove("target_X");
			nbt.remove("target_Y");
			nbt.remove("target_Z");
			return true;
		}
		return false;
	}

	public static boolean isSameAsLaunchShip(Entity entity, long shipId) {
		if (shipId == 0 || entity == null) return false;
		rememberLaunchContext(entity);
		long launch = launchShipId(entity);
		return launch != 0 && launch == shipId;
	}

	/**
	 * 未武装 / 仍在本舰附近 / 出膛宽限期：忽略对本舰或出生点附近的撞击。
	 * 武装之后也永不打本舰（含 VS 实体），否则客户端会把烧焦方块写进本地船体。
	 */
	public static boolean shouldIgnoreImpact(Entity projectile, HitResult hit) {
		if (projectile == null || hit == null) return false;
		Level level = projectile.level();
		if (level == null) return false;
		if (BreadRpgFlight.isRocket(projectile)) return BreadRpgFlight.ignoreImpact(projectile, hit);
		rememberLaunchContext(projectile);

		if (isOwnShipHit(projectile, hit)) return true;
		if (hitsOwnRackBlock(projectile, hit)) {
			unstickLaunchCollision(projectile);
			return true;
		}
		if (isPodRocket(projectile) && projectile.tickCount < armingTicks(projectile)) {
			if (level instanceof ServerLevel fuseLevel
					&& dudOnForeignHull(projectile, hit, shipIdFromHit(fuseLevel, hit), launchShipId(projectile))) {
				return true;
			}
			unstickLaunchCollision(projectile);
			return true;
		}
		if (projectile instanceof AbstractArrow arrow && arrow.isNoPhysics()
				&& occupyingLaunchShip(projectile)) {
			return true;
		}

		if (!(level instanceof ServerLevel sl)) {
			return false;
		}

		long launch = launchShipId(projectile);
		long hitShip = shipIdFromHit(sl, hit);

		if (com.yourname.radaraddon.guidance.aam.CountermeasureCloud.isCommitted(projectile)) {
			long target = projectile.getPersistentData().getLong("target_ship");
			if (target == 0L) {
				target = projectile.getPersistentData().getLong("ai_target_ship");
			}
			if (target != 0L && hitShip == target) {
				dudOnForeignHull(projectile, hit, hitShip, launch);
				return true;
			}
			if (hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult vsHit
					&& isVsCollider(vsHit.getEntity())) {
				return true;
			}
		}

		// 空空自由落体：撞世界地形 → 哑弹；撞本舰块仍只取消爆炸（不哑）
		if (AamDropSafe.inFreefall(projectile)
				&& hit.getType() == HitResult.Type.BLOCK) {
			boolean ownShip = launch != 0 && hitShip == launch;
			if (!ownShip && !stillInsideLaunchShip(projectile)) {
				AamDropSafe.tryBecomeDudBeforeEngine(projectile);
				dudOnForeignHull(projectile, hit, hitShip, launch);
			}
			return true;
		}
		if (AamDropSafe.isDud(projectile)) {
			dudOnForeignHull(projectile, hit, hitShip, launch);
			return true;
		}

		if (BombDropSafe.inFuse(projectile)) {
			boolean own = stillInsideLaunchShip(projectile)
					|| (launch != 0 && hitShip == launch)
					|| isOwnShipHit(projectile, hit);
			if (own) {
				unstickLaunchCollision(projectile);
				return true;
			}
			return false;
		}

		if (hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult ehr) {
			if (shouldIgnoreLaunchEntity(projectile, ehr.getEntity(), sl, launch)) {
				return true;
			}
			if (launch != 0 && !isArmed(projectile)
					&& shipAt(sl, ehr.getEntity().position()) == launch) {
				return true;
			}
			if (isVsCollider(ehr.getEntity()) && isOwnShipHit(projectile, hit)) {
				return true;
			}
			if (isVsCollider(ehr.getEntity())
					&& com.yourname.radaraddon.guidance.aam.CountermeasureCloud.isCommitted(projectile)) {
				return true;
			}
		}

		// 宽限期：一律放过对本舰的撞击（船在追弹）
		if (launch != 0 && hitShip == launch) {
			return true;
		}

		if (!isArmed(projectile)) {
			CompoundTag nbt = projectile.getPersistentData();
			Vec3 spawn = new Vec3(nbt.getDouble(NBT_SPAWN_X), nbt.getDouble(NBT_SPAWN_Y), nbt.getDouble(NBT_SPAWN_Z));
			if (projectile.position().distanceTo(spawn) < MIN_ARM_DISTANCE) {
				return true;
			}
			if (launch != 0 && hitShip == launch) {
				return true;
			}
			if (stillInsideLaunchShip(projectile)) {
				return true;
			}
		}

		return false;
	}

	/**
	 * A real hull block of another ship that the round may not detonate on (rack fuse not run out, dud, decoyed,
	 * freefall): it breaks up there instead of flying on through the ship (user 10-21). Own / launch hulls and
	 * terrain keep the old behaviour.
	 */
	private static boolean dudOnForeignHull(Entity projectile, HitResult hit, long hitShip, long launch) {
		if (hit.getType() != HitResult.Type.BLOCK || hitShip == 0L || hitShip == launch
				|| projectile.isRemoved() || isOwnShipHit(projectile, hit)) {
			return false;
		}
		if (projectile.level() instanceof ServerLevel sl) {
			com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(sl, projectile.getId());
		}
		// TC-1: a foreign-hull dud breaks up with no event; it was silent.
		com.yourname.radaraddon.destruction.TerminalDiag.declined(projectile, "dud_on_foreign_hull:" + hitShip, hit.getLocation());
		projectile.discard();
		return true;
	}

	public static boolean isOwnShipHit(Entity projectile, HitResult hit) {
		if (projectile == null || hit == null || projectile.level() == null) return false;
		if (BreadRpgFlight.isRocket(projectile)) return BreadRpgFlight.ignoreImpact(projectile, hit);
		rememberLaunchContext(projectile);
		Level level = projectile.level();
		long launch = launchShipId(projectile);
		long hitShip = shipIdFromHit(level, hit);
		if (hitShip == 0L && hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult ehr) {
			hitShip = shipAt(level, ehr.getEntity().position());
			if (hitShip == 0L && isVsCollider(ehr.getEntity())
					&& (launch != 0L && stillInsideLaunchShip(projectile))) {
				return true;
			}
		}
		if (launch != 0L && hitShip == launch) return true;
		// TC-2 rule 1: the launch ship's airframe / assembly group (ControlCraft / Clockwork sub-ships) is own hull too.
		if (hitShip != 0L && launch != 0L && level instanceof ServerLevel groupLevel
				&& OwnShipGuard.ownHull(hitShip, launch, 0L, launchGroup(groupLevel, launch))) return true;
		if (hitShip != 0L) {
			long spawnShip = spawnShipId(projectile);
			if (spawnShip != 0L && spawnShip == hitShip) return true;
			if (launch == 0L && projectile.tickCount < EJECT_NOCLIP_TICKS
					&& stillInsideShipId(projectile, hitShip)) {
				return true;
			}
		}
		return false;
	}

	/** 爆炸点落在发射本舰上：服务端真炸 / 客户端烧焦方块都拦住。只认体素，不认空 AABB。 */
	public static boolean isOwnShipBlast(Entity entity, Vec3 pos) {
		if (entity == null || pos == null || entity.level() == null) return false;
		rememberLaunchContext(entity);
		long launch = launchShipId(entity);
		// TC-2 rule 3: no AABB, no "inside the launch voxels at any age": only the narrow backstop below.
		return ownShipBlastWindow(entity, pos, launch);
	}

	/**
	 * TC-1: which own-ship rule holds this blast ({@code launch_voxel}, {@code spawn_ship_voxel}, {@code launch_window}),
	 * or null. Diagnostic only: {@link #isOwnShipBlast} stays the one decision; this re-asks its rules for the log line.
	 */
	@Nullable
	public static String ownShipBlastReason(Entity entity, Vec3 pos) {
		if (!isOwnShipBlast(entity, pos)) return null;
		return "launch_voxel_2m_" + OwnShipGuard.BLAST_TICKS + "t";
	}

	/**
	 * TC-1: the first {@link #isArmed} guard that holds ({@code drop_prox}, {@code dud}, {@code drop_fuse}, {@code arm_ticks},
	 * {@code in_launch_ship}, {@code spawn_dist}), or null when armed. Diagnostic only; isArmed itself is unchanged.
	 */
	@Nullable
	public static String unarmedReason(Entity entity) {
		if (entity == null || isArmed(entity)) return null;
		if (AamDropSafe.suppressProximity(entity)) return "drop_prox";
		if (AamDropSafe.isDud(entity)) return "dud";
		if (BombDropSafe.inFuse(entity)) return "drop_fuse";
		if (entity.tickCount < armingTicks(entity)) return "arm_ticks";
		if (occupyingLaunchShip(entity)) return "in_launch_ship";
		return "spawn_dist";
	}

	/**
	 * RLV-2 2b: for 5 s after launch a blast with a launch-ship voxel within {@link LaunchClearance#RADIUS} (hull pose
	 * of this tick, swept back for the physics lead) is the launch ship's own and does not count. Needs a launch
	 * ship stamped at launch (rack / muzzle), so a target is never mistaken for it (11-01 lesson).
	 */
	static boolean ownShipBlastWindow(Entity entity, Vec3 pos, long launch) {
		if (launch == 0L || !(entity.level() instanceof ServerLevel sl)) return false;
		if (!LaunchClearance.ownBlastWindow(entity.tickCount) || entity.getPersistentData().getBoolean(NBT_CTX_LATE)) {
			return false;
		}
		if (com.yourname.radaraddon.wingman.WingmanContactRegistry.isWingmanId(launch)) return false;
		// TC-2 rule 3: a voxel of the launch ship, the ship the round spawned on, or the launch group, within 2 blocks of
		// the burst, against this tick's hull pose swept back over the physics lead (LaunchClearance.blastSegments).
		long spawnShip = spawnShipId(entity);
		boolean near = voxelNear(sl, launch, pos) || spawnShip != 0L && spawnShip != launch && voxelNear(sl, spawnShip, pos);
		if (!near) {
			for (long id : launchGroup(sl, launch)) {
				if (id != launch && id != spawnShip && voxelNear(sl, id, pos)) {
					near = true;
					break;
				}
			}
		}
		return OwnShipGuard.cancelBlast(true, false, entity.tickCount, near);
	}

	private static boolean voxelNear(ServerLevel sl, long ship, Vec3 pos) {
		double[] seg = LaunchClearance.blastSegments(pos.x, pos.y, pos.z,
				com.yourname.radaraddon.vs2.ShipVoxelNear.motion(sl, ship));
		return com.yourname.radaraddon.vs2.ShipVoxelNear.any(sl, ship, seg, OwnShipGuard.BLAST_RADIUS);
	}

	/** TC-2: the launch ship and its airframe / assembly sub-ships (OwnAirframe, rebuilt every 40 ticks per dimension). */
	public static long[] launchGroup(ServerLevel sl, long launch) {
		return launch == 0L ? new long[0] : com.yourname.radaraddon.radar.OwnAirframe.members(sl, launch);
	}

	/** TC-2 rule 2: may a fuze fire on {@code target} (target_ship / ai_target_ship) for this round? */
	public static boolean fuzeTargetOk(Entity entity, long target) {
		if (entity == null || target == 0L) return true;
		rememberLaunchContext(entity);
		long launch = launchShipId(entity);
		long[] group = entity.level() instanceof ServerLevel sl ? launchGroup(sl, launch) : null;
		return OwnShipGuard.fuzeTarget(target, launch, spawnShipId(entity), group);
	}

	public static long spawnShipId(Entity entity) {
		if (entity == null || entity.level() == null) return 0L;
		CompoundTag nbt = entity.getPersistentData();
		Vec3 spawn = new Vec3(nbt.getDouble(NBT_SPAWN_X), nbt.getDouble(NBT_SPAWN_Y), nbt.getDouble(NBT_SPAWN_Z));
		// No (or a late) launch point: the ship under the round now is not its spawn ship.
		if (!nbt.contains(NBT_SPAWN_X) || nbt.getBoolean(NBT_CTX_LATE)) return launchShipId(entity);
		long at = shipAt(entity.level(), spawn);
		return at != 0L ? at : launchShipId(entity);
	}

	public static boolean isVsCollider(Entity hit) {
		if (hit == null) return false;
		String n = (hit.getClass().getName() + " " + hit.getType().toShortString()).toLowerCase();
		return n.contains("valkyrien") || n.contains("shipentity") || n.contains("vs_ship")
				|| n.contains("shipobject") || n.contains("shipmount");
	}

	private static boolean hitLooksLikeShip(Level level, HitResult hit) {
		if (hit == null || level == null) return false;
		if (shipIdFromHit(level, hit) != 0L) return true;
		if (hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult ehr) {
			return isVsCollider(ehr.getEntity());
		}
		return false;
	}

	/**
	 * 出膛未武装：忽略玩家 / 坐垫 / 座椅，避免 AbstractArrow 打中乘客后
	 * 座位丢乘客被 Seatoff 删掉，人或卡在已删除载具上。
	 */
	public static boolean shouldIgnoreLaunchEntity(Entity projectile, Entity hit, ServerLevel sl, long launch) {
		if (!isLaunchFriendlyHit(hit)) return false;
		if (projectile.tickCount < LAUNCH_SHIP_IGNORE_TICKS) return true;
		if (!isArmed(projectile)) return true;
		if (launch != 0L && shipAt(sl, hit.position()) == launch && projectile.tickCount < 80) {
			return true;
		}
		return false;
	}

	public static boolean isLaunchFriendlyHit(Entity hit) {
		if (hit == null) return false;
		if (hit instanceof Player) return true;
		if (hit.getVehicle() instanceof Player) return true;
		for (Entity p : hit.getPassengers()) {
			if (p instanceof Player) return true;
		}
		String n = (hit.getClass().getSimpleName() + " " + hit.getType().toShortString()).toLowerCase();
		return n.contains("seat") || n.contains("chair") || n.contains("cushion")
				|| n.contains("sofa") || n.contains("sit") || n.contains("zuo");
	}

	/** 若玩家误骑上刚发射的弹体，或载具已被删，立刻下来。 */
	public static void unstickIfRidingMunition(ServerPlayer player) {
		if (player == null) return;
		Entity v = player.getVehicle();
		if (v == null) return;
		if (v.isRemoved()) {
			player.stopRiding();
			player.dismountTo(player.getX(), player.getY(), player.getZ());
			return;
		}
		String n = v.getClass().getName().toLowerCase();
		boolean munition = v instanceof AbstractArrow
				|| n.contains("tanshe") || n.contains("missile") || n.contains("agm")
				|| n.contains("bomb") || n.contains("rocket") || n.contains("jdam");
		if (!munition) return;
		player.stopRiding();
		player.dismountTo(player.getX(), player.getY(), player.getZ());
	}

	public static void scheduleUnstickIfRidingMunition(ServerLevel sl, ServerPlayer player) {
		unstickIfRidingMunition(player);
		if (sl == null || sl.getServer() == null || player == null) return;
		UUID id = player.getUUID();
		sl.getServer().tell(new TickTask(sl.getServer().getTickCount() + 2, () -> {
			ServerPlayer p = sl.getServer().getPlayerList().getPlayer(id);
			if (p != null) unstickIfRidingMunition(p);
		}));
	}

	private static long shipIdFromHit(Level level, HitResult hit) {
		if (level == null || hit == null) return 0L;
		BlockPos hitPos = null;
		if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult bhr) {
			hitPos = bhr.getBlockPos();
		} else if (hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult ehr) {
			hitPos = BlockPos.containing(ehr.getEntity().position());
		}
		if (hitPos == null) return 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, hitPos);
		return ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
	}

	public static long shipAt(Level level, Vec3 pos) {
		if (level == null || pos == null) return 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(pos));
		return ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
	}
}

