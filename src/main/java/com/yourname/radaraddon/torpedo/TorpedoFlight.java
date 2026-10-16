package com.yourname.radaraddon.torpedo;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.sonar.SonarHoming;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * 鱼雷水下巡航：定速、声纳刷新、VS 船体截击。禁止每 tick *1.5 和全图音效。
 */
public final class TorpedoFlight {
	public static final double CRUISE = 1.35;
	public static final double TURN = 0.11;
	public static final double HIT_PAD = 2.4;
	static final String NBT_TIME = "time";

	private TorpedoFlight() {}

	public static void tick(Entity entity, boolean guidedDefault) {
		if (entity == null || entity.isRemoved()) return;
		Level level = entity.level();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		CompoundTag nbt = entity.getPersistentData();
		int age = nbt.getInt(NBT_TIME) + 1;
		nbt.putInt(NBT_TIME, age);
		if (entity instanceof AbstractArrow arrow) {
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
			if (BreadMissileVsSafety.skipLaunchInGround(arrow)) return;
		}
		boolean guided = nbt.contains(TorpedoOps.NBT_GUIDED) ? nbt.getBoolean(TorpedoOps.NBT_GUIDED) : guidedDefault;
		boolean wet = entity.isInWater() || TorpedoOps.inWater(level, entity.position());
		if (nbt.getBoolean(TorpedoAirborne.NBT_AIR)) {
			airTick(entity, level, nbt, guided, wet, age);
			return;
		}
		if (wet) {
			entity.setNoGravity(true);
			steer(entity, level, guided, age);
		} else {
			entity.setNoGravity(false);
		}
		if (level instanceof ServerLevel sl) {
			TorpedoAcousticIndex.publish(entity, BreadMissileVsSafety.launchShipId(entity));
			if (age % 2 == 0 && BreadMissileVsSafety.isArmed(entity) && clipShips(sl, entity)) {
				return;
			}
			if (age >= TorpedoOps.LIFE_TICKS) {
				TorpedoOps.detonate(sl, entity.getX(), entity.getY(), entity.getZ(), entity);
				return;
			}
		}
		fx(entity, level, wet, age);
	}

	private static void steer(Entity entity, Level level, boolean guided, int age) {
		Vec3 vel = entity.getDeltaMovement();
		Vec3 heading = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : entity.getLookAngle();
		Vec3 want = heading;
		if (guided && level instanceof ServerLevel sl) {
			if (age % 5 == 0) {
				SonarHoming.maintainAim(entity, sl);
				BreadMissileVsSafety.rejectOwnShipTarget(entity);
			}
			Vec3 aim = readAim(entity);
			if (aim != null) {
				Vec3 to = aim.subtract(entity.position());
				if (to.lengthSqr() > 1.0e-6) {
					want = to.normalize();
					if (BreadMissileVsSafety.isArmed(entity) && airGateOpen(entity) && to.lengthSqr() < HIT_PAD * HIT_PAD) {
						TorpedoOps.detonate(sl, entity.getX(), entity.getY(), entity.getZ(), entity);
						return;
					}
				}
			}
		} else {
			want = new Vec3(heading.x, 0.0, heading.z);
			if (want.lengthSqr() < 1.0e-6) want = heading;
			else want = want.normalize();
		}
		Vec3 mixed = heading.lerp(want, TURN);
		if (mixed.lengthSqr() < 1.0e-8) mixed = heading;
		mixed = mixed.normalize();
		if (wetKeepDepth(level, entity.position()) && mixed.y > 0.08) {
			mixed = new Vec3(mixed.x, 0.0, mixed.z);
			if (mixed.lengthSqr() > 1.0e-8) mixed = mixed.normalize();
		}
		entity.setDeltaMovement(mixed.scale(CRUISE));
		entity.hasImpulse = true;
		float yRot = (float) (Mth.atan2(mixed.x, mixed.z) * (180.0 / Math.PI));
		float xRot = (float) (Mth.atan2(mixed.y, Math.sqrt(mixed.x * mixed.x + mixed.z * mixed.z)) * (180.0 / Math.PI));
		entity.setYRot(yRot);
		entity.setXRot(-xRot);
	}

	/**
	 * PL004-W2 空投雷（{@link TorpedoAirborne#NBT_AIR}）每拍：干段只保留重力、记速度；
	 * 干→湿边沿按入水规则判；正常入水后先水平直航再按原逻辑自导；寿命从入水拍起算。
	 */
	private static void airTick(Entity entity, Level level, CompoundTag nbt, boolean guided, boolean wet, int age) {
		boolean wasWet = nbt.getBoolean(TorpedoAirborne.NBT_WAS_WET);
		nbt.putBoolean(TorpedoAirborne.NBT_WAS_WET, wet);
		if (!nbt.contains(TorpedoAirborne.NBT_WET_TICK)) {
			if (!TorpedoAirborne.entryEdge(wasWet, wet)) {
				dryTick(entity, nbt, wet, age);
				return;
			}
			if (!enterWater(entity, nbt, age)) return;
		}
		int wetTick = nbt.getInt(TorpedoAirborne.NBT_WET_TICK);
		if (wet) {
			entity.setNoGravity(true);
			if (TorpedoAirborne.straightRun(age, wetTick)) {
				runLevel(entity);
			} else {
				steer(entity, level, guided, age);
			}
		} else {
			entity.setNoGravity(false);
		}
		if (entity.isRemoved()) return;
		if (level instanceof ServerLevel sl) {
			TorpedoAcousticIndex.publish(entity, BreadMissileVsSafety.launchShipId(entity));
			if (age % 2 == 0 && BreadMissileVsSafety.isArmed(entity) && airGateOpen(entity) && clipShips(sl, entity)) {
				return;
			}
			if (TorpedoAirborne.lifeOver(age, wetTick, TorpedoOps.LIFE_TICKS)) {
				TorpedoOps.detonate(sl, entity.getX(), entity.getY(), entity.getZ(), entity);
				return;
			}
		}
		fx(entity, level, wet, age);
	}

	/** 干段：重力照旧，不写姿态（交给原版箭）、不上声纳、不截船；只记速度给入水判定用。 */
	private static void dryTick(Entity entity, CompoundTag nbt, boolean wet, int age) {
		entity.setNoGravity(false);
		if (TorpedoAirborne.dryOver(age)) {
			TorpedoOps.airLog(entity, "dry", "dry phase " + age + " ticks without water entry -> discarded");
			entity.discard();
			return;
		}
		if (!wet) {
			Vec3 v = entity.getDeltaMovement();
			nbt.putDouble(TorpedoAirborne.NBT_DRY_VX, v.x);
			nbt.putDouble(TorpedoAirborne.NBT_DRY_VY, v.y);
			nbt.putDouble(TorpedoAirborne.NBT_DRY_VZ, v.z);
		}
	}

	/** 干→湿边沿。返回 true = 正常入水（已写入水拍）；损毁已丢弃、跳弹继续干段时返回 false。 */
	private static boolean enterWater(Entity entity, CompoundTag nbt, int age) {
		Vec3 v = nbt.contains(TorpedoAirborne.NBT_DRY_VX)
				? new Vec3(nbt.getDouble(TorpedoAirborne.NBT_DRY_VX), nbt.getDouble(TorpedoAirborne.NBT_DRY_VY),
						nbt.getDouble(TorpedoAirborne.NBT_DRY_VZ))
				: entity.getDeltaMovement();
		int skips = nbt.getInt(TorpedoAirborne.NBT_SKIPS);
		TorpedoWaterEntry entry = TorpedoDropEnvelope.classifyEntry(v.x, v.y, v.z, skips);
		String detail = String.format(Locale.ROOT, "water entry speed=%.2f incidence=%.1f skips=%d",
				v.length(), TorpedoDropEnvelope.incidenceDeg(v.x, v.y, v.z), skips);
		if (entry == TorpedoWaterEntry.BROKEN) {
			TorpedoOps.airLog(entity, "broken", detail + " -> BROKEN");
			entity.discard();
			return false;
		}
		if (entry == TorpedoWaterEntry.SKIP) {
			nbt.putInt(TorpedoAirborne.NBT_SKIPS, skips + 1);
			entity.setNoGravity(false);
			entity.setDeltaMovement(new Vec3(v.x, TorpedoDropEnvelope.skipVy(v.y), v.z));
			entity.hasImpulse = true;
			TorpedoOps.airLog(entity, "skip", detail + " -> SKIP");
			return false;
		}
		nbt.putInt(TorpedoAirborne.NBT_WET_TICK, age);
		return true;
	}

	/** 入水直航段：航向拉平到水平、定速，不读目标、不 maintainAim、不判 HIT_PAD。 */
	private static void runLevel(Entity entity) {
		Vec3 vel = entity.getDeltaMovement();
		Vec3 flat = new Vec3(vel.x, 0.0, vel.z);
		if (flat.lengthSqr() < 1.0e-6) {
			// 垂直入水没有水平分量：沿用箭的 yRot（箭的约定 yRot = atan2(x, z)）
			double yr = Math.toRadians(entity.getYRot());
			flat = new Vec3(Math.sin(yr), 0.0, Math.cos(yr));
		}
		flat = flat.normalize();
		entity.setDeltaMovement(flat.scale(CRUISE));
		entity.hasImpulse = true;
		entity.setYRot((float) (Mth.atan2(flat.x, flat.z) * (180.0 / Math.PI)));
		entity.setXRot(0.0F);
	}

	/** 鱼雷专用保险门：非空投雷恒为开；空投雷须正常入水满 ARMING_TICKS（按 time 计）。不动通用 isArmed。 */
	static boolean airGateOpen(Entity entity) {
		CompoundTag nbt = entity.getPersistentData();
		return TorpedoAirborne.gateOpen(nbt.getBoolean(TorpedoAirborne.NBT_AIR),
				nbt.contains(TorpedoAirborne.NBT_WET_TICK), nbt.getInt(NBT_TIME),
				nbt.getInt(TorpedoAirborne.NBT_WET_TICK), BreadMissileVsSafety.ARMING_TICKS);
	}

	private static boolean wetKeepDepth(Level level, Vec3 pos) {
		BlockPos above = BlockPos.containing(pos.x, pos.y + 2.5, pos.z);
		return !TorpedoOps.inWater(level, Vec3.atCenterOf(above));
	}

	@Nullable
	private static Vec3 readAim(Entity entity) {
		CompoundTag nbt = entity.getPersistentData();
		if (!nbt.getBoolean("\u5750\u6807\u6a21\u5f0f") && nbt.getLong(SonarHoming.NBT_SHIP) <= 0L) {
			return null;
		}
		double x = nbt.contains("target_X") ? nbt.getDouble("target_X") : nbt.getDouble("target_x");
		double y = nbt.contains("target_Y") ? nbt.getDouble("target_Y") : nbt.getDouble("target_y");
		double z = nbt.contains("target_Z") ? nbt.getDouble("target_Z") : nbt.getDouble("target_z");
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
		if (Math.abs(x) + Math.abs(y) + Math.abs(z) < 1.0e-3) return null;
		return new Vec3(x, y, z);
	}

	private static boolean clipShips(ServerLevel sl, Entity entity) {
		Vec3 pos = entity.position();
		Vec3 next = pos.add(entity.getDeltaMovement());
		long launch = BreadMissileVsSafety.launchShipId(entity);
		long locked = entity.getPersistentData().getLong(SonarHoming.NBT_SHIP);
		double scan = 36.0;
		for (VsShipCache.CachedShip cached : VsShipCache.queryAround(sl, pos, scan, Double.NEGATIVE_INFINITY)) {
			if (cached.id() <= 0L) continue;
			if (launch != 0L && cached.id() == launch) continue;
			if (launch != 0L && IffRegistry.isFriend(sl, launch, cached.id())) continue;
			AABB box = shipBox(sl, cached);
			if (box == null) continue;
			AABB fat = box.inflate(1.6);
			boolean hit = fat.contains(pos) || fat.contains(next) || fat.clip(pos, next).isPresent();
			if (!hit && locked == cached.id()) {
				Vec3 closest = closest(box, pos);
				hit = closest.distanceToSqr(pos) < (HIT_PAD + 1.5) * (HIT_PAD + 1.5);
			}
			if (!hit) continue;
			Vec3 at = fat.clip(pos, next).orElse(closest(box, pos));
			entity.getPersistentData().putLong("target_ship", cached.id());
			TorpedoOps.detonate(sl, at.x, at.y, at.z, entity);
			return true;
		}
		return false;
	}

	private static AABB shipBox(ServerLevel sl, VsShipCache.CachedShip cached) {
		Object ship = VS2ReflectionHelper.getShipById(sl, cached.id());
		if (ship != null) {
			AABB real = VS2ReflectionHelper.getShipAABB(ship);
			if (real != null) return real;
		}
		Vec3 p = cached.pos();
		return new AABB(
				p.x - cached.dx() * 0.5, p.y - cached.dy() * 0.5, p.z - cached.dz() * 0.5,
				p.x + cached.dx() * 0.5, p.y + cached.dy() * 0.5, p.z + cached.dz() * 0.5);
	}

	private static Vec3 closest(AABB box, Vec3 pos) {
		return new Vec3(
				Mth.clamp(pos.x, box.minX, box.maxX),
				Mth.clamp(pos.y, box.minY, box.maxY),
				Mth.clamp(pos.z, box.minZ, box.maxZ));
	}

	private static void fx(Entity entity, Level level, boolean wet, int age) {
		if (!wet) return;
		if (level.isClientSide()) {
			if ((age & 3) == 0) {
				level.addParticle(ParticleTypes.BUBBLE, entity.getX(), entity.getY(), entity.getZ(),
						0.0, 0.08, 0.0);
			}
			return;
		}
		if (age % 20 == 0) {
			level.playSound(null, entity.blockPosition(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT,
					SoundSource.NEUTRAL, 0.35F, 0.9F);
		}
	}
}
