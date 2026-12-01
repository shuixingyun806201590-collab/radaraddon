package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeInteract;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.HashSet;
import java.util.Set;

/**
 * 红石 / 火控雷达 / 射击计算机：删掉整根方块，刷一发仍按段堆叠渲染的弹体。
 */
public final class OrdinanceLaunch {

	public static final float HE_BASE = 14.0F;
	public static final float HE_PER_CHARGE = 8.0F;
	/** 装药部 {@code ordinance_charge}：每段爆炸威力。 */
	public static final float HE_PER_FILLER = 6.0F;
	private static final int BREAK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | 32;
	private static final Set<Long> FIRING_KEYS = new HashSet<>();

	private OrdinanceLaunch() {}

    /** Read the same assembled structure and fuel as tryFire; -1 is an unloaded/unknown view. */
    public static int aiStock(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return -1;
        BlockEntity at = ExistingBlockEntities.get(level, pos);
        PitchOrientedContraptionEntity assembled = CannonScopeAim.contraptionOf(at);
        if (assembled == null) assembled = OrdinanceTelFcr.firstOrdinance(at);
        if (assembled != null && assembled.getContraption() instanceof MountedOrdinanceContraption mounted) {
            OrdinanceLayout layout = OrdinanceScan.scanContraption(mounted, null);
            return layout != null && layout.length() >= 3 && OrdinanceBuild.fromContraption(mounted, layout).fuelReady ? 1 : 0;
        }
        // scanFrom reads up to MAX_LEN blocks in either direction. Never load those chunks for a fact query.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (!level.hasChunkAt(pos.offset(x * OrdinanceScan.MAX_LEN, 0, z * OrdinanceScan.MAX_LEN))) return -1;
        OrdinanceLayout layout = OrdinanceScan.scanFrom(level, pos);
        return layout != null && layout.length() >= 3 && OrdinanceBuild.from(level, layout).fuelReady ? 1 : 0;
    }

	public static float hePower(int charges) {
		return hePowerFromTanks(charges);
	}

	public static float hePowerFromTanks(int tanks) {
		return hePowerFromYield(Math.max(0, tanks) * OrdinanceTankBlockEntity.LEGACY_HE, 0);
	}

	public static float hePowerFromYield(int heUnits) {
		return hePowerFromYield(heUnits, 0);
	}

	public static float hePowerFromYield(int heUnits, int fillers) {
		float charges = heUnits / (float) OrdinanceTankBlockEntity.LEGACY_HE;
		return Mth.clamp(
				HE_BASE + HE_PER_CHARGE * Math.max(0.0F, charges) + HE_PER_FILLER * Math.max(0, fillers),
				4.0F, TaovHeBlast.MAX_SHELL_POWER);
	}

	/** 发射时写入的战斗部威力（含装药段）。缺键时退回基础 14。 */
	public static float blastOf(@Nullable Entity missile) {
		return TaovHeBlast.aiHePower(missile, HE_BASE);
	}

	/** 相对无装药弹体的当量倍率，给毒气/集束/凝固缩放。 */
	public static float yieldOf(@Nullable Entity missile) {
		return Math.max(0.4F, blastOf(missile) / HE_BASE);
	}

	public static boolean tryFire(ServerLevel level, BlockPos corePos) {
		return tryFire(level, corePos, null);
	}

	public static boolean tryFire(ServerLevel level, BlockPos corePos, @Nullable OrdinanceFirePlan plan) {
		if (level == null || corePos == null) {
			return false;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		if (com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(level,corePos)) return false;
		BlockEntity at = ExistingBlockEntities.get(level, corePos);
		PitchOrientedContraptionEntity assembled = CannonScopeAim.contraptionOf(at);
		if (assembled == null) {
			assembled = OrdinanceTelFcr.firstOrdinance(at);
		}
		if (assembled != null && assembled.getContraption() instanceof MountedOrdinanceContraption mo) {
			return tryFireMounted(level, assembled, mo, plan, corePos);
		}
		OrdinanceLayout layout = OrdinanceScan.scanFrom(level, corePos);
		if (layout == null || layout.length() < 3) {
			return false;
		}
		if (layout.fromTail.stream().anyMatch(p -> com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(level,p))) return false;
		OrdinanceBuild build = OrdinanceBuild.from(level, layout);
		if (!build.fuelReady) {
			return false;
		}
		if (!beginFire(layout)) {
			return false;
		}
		try {
		plan = resolveAirbornePlan(level, corePos, plan);
		CompoundTag gps = new CompoundTag();
		BlockPos seeker = layout.corePos() != null ? layout.corePos() : corePos;
		BlockEntity be = ExistingBlockEntities.get(level, seeker);
		if (be != null) {
			gps.merge(be.getPersistentData());
		}

		Direction axis = layout.axis;
		double dx = axis.getStepX();
		double dy = axis.getStepY();
		double dz = axis.getStepZ();
		Vec3 yard = layout.yardCenter;
		Vec3 worldPos = yard;
		Vec3 worldDir = new Vec3(dx, dy, dz);
		Object ship = VS2ReflectionHelper.shipManaging(level, corePos);
		if (ship != null) {
			Vec3 wp = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.x, yard.y, yard.z);
			if (wp != null) {
				worldPos = wp;
			}
			Vec3 stacked = stackedWorldDirLand(ship, layout);
			if (stacked != null && stacked.lengthSqr() > 1.0e-10) {
				worldDir = stacked.normalize();
			} else {
				Vec3 wd = VS2ReflectionHelper.transformDirectionToWorld(ship, dx, dy, dz);
				if (wd != null && wd.lengthSqr() > 1.0e-10) {
					worldDir = wd.normalize();
				}
			}
		}
		Vec3 telAim = telAimNear(level, layout);
		if (plan != null && plan.profile == OrdinanceFirePlan.PROF_SAM) {
			worldDir = samPitchOver(level, worldPos, worldDir, plan);
		} else if (telAim != null && telAim.lengthSqr() > 1.0e-8) {
			worldDir = telAim.normalize();
		}
		if (worldDir.lengthSqr() < 1.0e-10) {
			worldDir = new Vec3(0.0, 1.0, 0.0);
		}
		worldDir = worldDir.normalize();

		int lookMask = OrdinanceLook.maskFromStates(level::getBlockState, layout.fromTail);

		OrdinanceMissileEntity missile = new OrdinanceMissileEntity(
				RadarAddonMod.ORDINANCE_MISSILE.get(), level);
		missile.setLayout(build.kinds);
		missile.setLegacyMask(lookMask);
		missile.pickup = AbstractArrow.Pickup.DISALLOWED;
		missile.setSilent(true);
		missile.setBaseDamage(0.0);
		missile.setKnockback(0);
		missile.setNoGravity(true);
		missile.setCritArrow(false);
		CompoundTag dst = missile.getPersistentData();
		dst.putFloat(TaovHeBlast.NBT_AI_HE, build.hePower());
		build.stamp(dst);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LX, worldDir.x);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LY, worldDir.y);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LZ, worldDir.z);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DX, worldDir.x);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DY, worldDir.y);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DZ, worldDir.z);

		Vec3 spawn = pinSpawnOnRail(level, worldPos);
		seatOnRail(missile, level, corePos, spawn, worldDir);
		boolean inheritBe = plan == null || plan.profile == OrdinanceFirePlan.PROF_AUTO;
		if (inheritBe) {
			copyGps(gps, missile.getPersistentData(), level);
		}
		Vec3 pad = padOf(missile, spawn, worldDir);
		stampPlan(missile, pad, plan);
		stampIff(level, missile);
		boolean albm = OrdinanceFirePlan.isAlbm(missile.getPersistentData().getByte(OrdinanceBallisticFlight.NBT_PF));
		missile.setEngineLit(!albm);
		if (albm) {
			missile.getPersistentData().putBoolean(OrdinanceBallisticFlight.NBT_ENG, false);
		}
		if (!level.addFreshEntity(missile)) {
			return false;
		}
		if (com.yourname.radaraddon.diag.RadarDiagGate.on()) {
			com.yourname.radaraddon.diag.RadarDiagWeapons.launch(missile);
		}
		PendingPgBind.onSpawned(missile);
		ContraptionRackAccess.recordSpawnWorld(level, corePos, spawn);
		try {
			for (BlockPos p : layout.fromTail) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), BREAK_FLAGS);
			}
		} catch (Throwable ignored) {
		}
		pinYardAfterBreak(level, layout.fromTail);
		reassertWorldSpawn(level, missile, spawn);
		OrdinanceFlightAudio.playLaunch(level, spawn);
		if (!albm) {
			OrdinanceLaunchDust.burst(level, pad);
		}
		return true;
		} finally {
			endFire(layout);
		}
	}

	/** Exact source admission for vehicle-selected full-size assemblies; native flight/warhead initialization. */
	public static boolean tryFireExact(OrdinanceMount mount, @Nullable OrdinanceFirePlan plan,
			@Nullable net.minecraft.server.level.ServerPlayer operator) {
		if (mount == null || !mount.live() || plan != null && plan.gps != null && !OrdinanceMount.finite(plan.gps)) return false;
		var layout = mount.layout();
		if (layout == null || layout.length() < 3 || !mount.completeData(layout)) return false;
		var build = mount.build(layout);
		if (!build.fuelReady) return false;
		var center = mount.worldPoint(layout.yardCenter);
		var axis = mount.axis(layout);
		if (!OrdinanceMount.finite(center) || !OrdinanceMount.finite(axis) || axis.lengthSqr() < 1.0e-8 || !beginFire(layout)) return false;
		try {
			var level = mount.level();
			var original = mount.original();
			// Exact crew requests never consult firstOrdinance, nearby TEL aim or a different FCR's pending plan.
			if (plan != null && plan.profile == OrdinanceFirePlan.PROF_SAM) axis = samPitchOver(level, center, axis, plan);
			var missile = new OrdinanceMissileEntity(RadarAddonMod.ORDINANCE_MISSILE.get(), level);
			missile.setOwner(operator);
			missile.setLayout(build.kinds);
			missile.setLegacyMask(OrdinanceLook.maskFromStates(mount::state, layout.fromTail));
			missile.pickup = AbstractArrow.Pickup.DISALLOWED;
			missile.setSilent(true);missile.setBaseDamage(0);missile.setKnockback(0);missile.setNoGravity(true);missile.setCritArrow(false);
			var data = missile.getPersistentData();
			data.putFloat(TaovHeBlast.NBT_AI_HE, build.hePower());build.stamp(data);
			data.putDouble(OrdinanceBallisticFlight.NBT_LX,axis.x);data.putDouble(OrdinanceBallisticFlight.NBT_LY,axis.y);data.putDouble(OrdinanceBallisticFlight.NBT_LZ,axis.z);
			data.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DX,axis.x);data.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DY,axis.y);data.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DZ,axis.z);
			Vec3 spawn = pinSpawnOnRail(level,center);
			seatOnRail(missile,level,original,spawn,axis);
			var guidance = mount.guidance(layout);
			// The explicit trajectory replaces the aim, not the installed laser receiver's channel.
			if (guidance.contains("\u9891\u9053")) data.putString("\u9891\u9053",guidance.getString("\u9891\u9053"));
			if (plan == null || plan.profile == OrdinanceFirePlan.PROF_AUTO) copyGps(guidance,data,level);
			Vec3 pad = padOf(missile,spawn,axis);
			stampPlan(missile,pad,plan);
			// Explicit world origin is a valid programmed point; it is not an absent GPS target.
			if (plan != null && plan.shipId == 0 && plan.gps != null) {
				writeAim(data,plan.gps);data.putBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT,true);
			}
			stampIff(level,missile);
			boolean albm = OrdinanceFirePlan.isAlbm(data.getByte(OrdinanceBallisticFlight.NBT_PF));
			missile.setEngineLit(!albm);
			if (albm) data.putBoolean(OrdinanceBallisticFlight.NBT_ENG,false);
			if (!level.addFreshEntity(missile)) return false;
			if (com.yourname.radaraddon.diag.RadarDiagGate.on()) com.yourname.radaraddon.diag.RadarDiagWeapons.launch(missile);
			ContraptionRackAccess.recordSpawnWorld(level,original,spawn);
			mount.consume(layout);
			if (mount.entity() == null) pinYardAfterBreak(level,layout.fromTail);
			reassertWorldSpawn(level,missile,spawn);
			OrdinanceFlightAudio.playLaunch(level,spawn);
			if (!albm) OrdinanceLaunchDust.burst(level,pad);
			return true;
		} finally { endFire(layout); }
	}

	/** A preassembled GPS lane uses the same flight initialization and warhead path as the full-size parts. */
	public static boolean spawnGpsAssembly(ServerLevel level, OrdinanceMissileEntity missile, BlockPos rack,
			Vec3 center, Vec3 axis, Vec3 gps, OrdinanceBuild build, float power) {
		missile.setLayout(build.kinds);
		missile.setBaseDamage(0);
		CompoundTag data = missile.getPersistentData();
		build.stamp(data);
		data.putFloat(TaovHeBlast.NBT_AI_HE, power);
		data.putDouble(OrdinanceBallisticFlight.NBT_LX, axis.x);
		data.putDouble(OrdinanceBallisticFlight.NBT_LY, axis.y);
		data.putDouble(OrdinanceBallisticFlight.NBT_LZ, axis.z);
		data.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DX, axis.x);
		data.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DY, axis.y);
		data.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DZ, axis.z);
		seatOnRail(missile, level, rack, center, axis);
		Vec3 pad = padOf(missile, center, axis);
		writeAim(data, gps);
		data.putBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT, true);
		stampPlan(missile, pad, null);
		stampIff(level, missile);
		if (!level.addFreshEntity(missile)) return false;
		reassertWorldSpawn(level, missile, center);
		OrdinanceFlightAudio.playLaunch(level, center);
		OrdinanceLaunchDust.burst(level, pad);
		return true;
	}

	public static void stampFromRadar(Entity missile, GuidanceMode mode, long shipId, @Nullable Vec3 gps) {
		if (!(missile instanceof OrdinanceMissileEntity)) {
			return;
		}
		OrdinanceFirePlan plan = OrdinanceFirePlan.sam(mode, shipId, gps);
		stampPlan(missile, missile.position(), plan);
		retargetSamLaunch(missile, plan);
	}

	private static void retargetSamLaunch(Entity missile, @Nullable OrdinanceFirePlan plan) {
		if (missile == null || plan == null || plan.profile != OrdinanceFirePlan.PROF_SAM) {
			return;
		}
		if (!(missile.level() instanceof ServerLevel sl)) {
			return;
		}
		CompoundTag dst = missile.getPersistentData();
		Vec3 cur = new Vec3(dst.getDouble(OrdinanceBallisticFlight.NBT_LX),
				dst.getDouble(OrdinanceBallisticFlight.NBT_LY),
				dst.getDouble(OrdinanceBallisticFlight.NBT_LZ));
		if (cur.lengthSqr() < 1.0e-10) {
			cur = missile.getDeltaMovement();
		}
		Vec3 dir = samPitchOver(sl, missile.position(), cur, plan);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LX, dir.x);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LY, dir.y);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LZ, dir.z);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DX, dir.x);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DY, dir.y);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DZ, dir.z);
	}

	public static void stampProfile(Entity missile, byte profile, boolean lead, long shipId, @Nullable Vec3 gps) {
		if (!(missile instanceof OrdinanceMissileEntity)) {
			return;
		}
		OrdinanceFirePlan p = new OrdinanceFirePlan();
		p.profile = profile;
		p.leadGuide = lead;
		p.shipId = shipId;
		p.gps = gps;
		stampPlan(missile, missile.position(), p);
	}

	private static void stampPlan(Entity missile, Vec3 spawn, @Nullable OrdinanceFirePlan plan) {
		CompoundTag dst = missile.getPersistentData();
		dst.putDouble(OrdinanceBallisticFlight.NBT_OX, spawn.x);
		dst.putDouble(OrdinanceBallisticFlight.NBT_OY, spawn.y);
		dst.putDouble(OrdinanceBallisticFlight.NBT_OZ, spawn.z);
		dst.putBoolean(OrdinanceBallisticFlight.NBT_ENG, true);
		byte profile = plan != null ? plan.profile : OrdinanceFirePlan.PROF_AUTO;
		if (plan != null && plan.profile == OrdinanceFirePlan.PROF_SAM) {
			clearAim(dst);
			if (plan.shipId != 0L) {
				dst.putLong("target_ship", plan.shipId);
				writeShipAim(missile, plan.shipId);
			}
			if (plan.gps != null && !dst.contains("target_x")) {
				Vec3 g = worldAim(missile.level() instanceof ServerLevel sl ? sl : null, plan.gps);
				if (g != null) {
					writeAim(dst, g);
				}
			}
			dst.putBoolean(OrdinanceBallisticFlight.NBT_GD, plan.leadGuide);
			dst.putByte(OrdinanceBallisticFlight.NBT_PF, OrdinanceFirePlan.PROF_SAM);
			if (missile instanceof OrdinanceMissileEntity om) {
				om.setEngineLit(true);
			}
			return;
		}
		if (plan != null && (plan.profile == OrdinanceFirePlan.PROF_LOW
				|| plan.profile == OrdinanceFirePlan.PROF_HIGH
				|| plan.profile == OrdinanceFirePlan.PROF_ALBM)) {
			clearAim(dst);
			if (plan.shipId != 0L) {
				dst.putLong("target_ship", plan.shipId);
				writeShipAim(missile, plan.shipId);
			}
			Vec3 g = worldAim(missile.level() instanceof ServerLevel sl ? sl : null, plan.gps);
			if (g != null && !dst.contains("target_x")) {
				writeAim(dst, g);
			}
			dst.putBoolean(OrdinanceBallisticFlight.NBT_GD, plan.leadGuide);
			dst.putByte(OrdinanceBallisticFlight.NBT_PF, profile);
			boolean light = plan.profile != OrdinanceFirePlan.PROF_ALBM;
			dst.putBoolean(OrdinanceBallisticFlight.NBT_ENG, light);
			if (missile instanceof OrdinanceMissileEntity om) {
				om.setEngineLit(light);
			}
			return;
		}
		if (plan == null && dst.getLong("target_ship") != 0L) {
			profile = OrdinanceFirePlan.PROF_SAM;
		}
		if (plan != null && plan.shipId != 0L) {
			dst.putLong("target_ship", plan.shipId);
			writeShipAim(missile, plan.shipId);
		}
		if (plan != null && plan.gps != null) {
			Vec3 g = worldAim(missile.level() instanceof ServerLevel sl ? sl : null, plan.gps);
			if (g != null) {
				writeAim(dst, g);
			}
		}
		if (plan != null) {
			dst.putBoolean(OrdinanceBallisticFlight.NBT_GD, plan.leadGuide);
		}
		dst.putByte(OrdinanceBallisticFlight.NBT_PF, profile);
		if (missile instanceof OrdinanceMissileEntity om) {
			om.setEngineLit(true);
		}
	}

	@Nullable
	private static OrdinanceFirePlan resolveAirbornePlan(ServerLevel level, BlockPos from,
			@Nullable OrdinanceFirePlan plan) {
		if (level == null || from == null) {
			return plan;
		}
		if (plan != null && (plan.shipId != 0L || (plan.gps != null && plan.gps.lengthSqr() > 1.0))) {
			return plan;
		}
		try {
			com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr =
					com.yourname.radaraddon.airborne.AirborneCrewBus.findFcr(level, from);
			byte pf = fcr != null ? fcr.ordnanceProfile() : OrdinanceFirePlan.PROF_AUTO;
			long sid = plan != null ? plan.shipId : 0L;
			Vec3 gps = plan != null ? plan.gps : null;
			if (sid == 0L) {
				sid = com.yourname.radaraddon.airborne.PendingPgBind.peekShipId();
			}
			if (gps == null) {
				gps = com.yourname.radaraddon.airborne.PendingPgBind.peekAim();
			}
			if (sid == 0L && fcr != null) {
				sid = fcr.fireTargetId(level);
			}
			GuidanceMode mode = GuidanceMode.PROPORTIONAL;
			if (sid == 0L) {
				com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity tr =
						lockedTrackingNear(level, from);
				if (tr != null) {
					sid = tr.getLockedShipId();
					mode = tr.getGuidanceMode();
				}
			}
			if (sid == 0L || gps == null) {
				Object ownShip = VS2ReflectionHelper.shipManaging(level, from);
				long own = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;
				if (own != 0L) {
					com.yourname.radaraddon.navalfc.NavalFcBoard board =
							com.yourname.radaraddon.navalfc.NavalFcSavedData.get(level).boards.get(own);
					if (board != null && board.cueValid()) {
						if (sid == 0L && board.cueIsShip) {
							sid = board.cueShipId;
						}
						if (gps == null && board.cuePoint != null && board.cuePoint.lengthSqr() > 1.0) {
							gps = board.cuePoint;
						}
					}
				}
			}
			if (sid != 0L) {
				if (plan != null) {
					plan.shipId = sid;
					if (plan.gps == null) {
						plan.gps = gps;
					}
					return plan;
				}
				return OrdinanceFirePlan.sam(mode, sid, gps);
			}
			if (gps != null && gps.lengthSqr() > 1.0) {
				if (plan != null) {
					plan.gps = gps;
					return plan;
				}
				OrdinanceFirePlan p = new OrdinanceFirePlan();
				p.profile = fcr != null ? OrdinanceFirePlan.airborneClamp(pf) : OrdinanceFirePlan.PROF_AUTO;
				p.gps = gps;
				return p;
			}
			if (fcr == null) {
				return plan;
			}
			if (pf == OrdinanceFirePlan.PROF_SAM) {
				pf = OrdinanceFirePlan.PROF_ALBM;
			}
			OrdinanceFirePlan p = new OrdinanceFirePlan();
			p.profile = pf;
			p.shipId = sid;
			p.gps = gps;
			return p;
		} catch (Throwable ignored) {
			return plan;
		}
	}

	@Nullable
	private static com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity lockedTrackingNear(
			ServerLevel level, BlockPos from) {
		if (level == null || from == null) {
			return null;
		}
		long own = 0L;
		Object ship = VS2ReflectionHelper.shipManaging(level, from);
		if (ship != null) {
			own = VS2ReflectionHelper.getShipId(ship);
		}
		com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity near = null;
		double nearD = 48.0 * 48.0;
		for (com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity t :
				com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity.getActiveRadars(level)) {
			if (t == null || t.isRemoved() || t.getLevel() != level || !t.isPowered()) {
				continue;
			}
			long lock = t.getLockedShipId();
			if (lock == 0L) {
				continue;
			}
			long sid = 0L;
			Object ts = VS2ReflectionHelper.shipManaging(level, t.getBlockPos());
			if (ts != null) {
				sid = VS2ReflectionHelper.getShipId(ts);
			}
			if (own != 0L && sid != 0L && own != sid) {
				continue;
			}
			if (own != 0L && sid == own) {
				return t;
			}
			double d = t.getBlockPos().distSqr(from);
			if (d < nearD) {
				nearD = d;
				near = t;
			}
		}
		return near;
	}

	private static void writeShipAim(Entity missile, long shipId) {
		if (missile == null || shipId == 0L || !(missile.level() instanceof ServerLevel sl)) {
			return;
		}
		Vec3 p = shipWorldPos(sl, shipId);
		if (p == null) {
			return;
		}
		writeAim(missile.getPersistentData(), p);
	}

	private static void writeAim(CompoundTag dst, Vec3 p) {
		if (dst == null || p == null) {
			return;
		}
		dst.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
		dst.putDouble("target_x", p.x);
		dst.putDouble("target_y", p.y);
		dst.putDouble("target_z", p.z);
		dst.putDouble("x_target", p.x);
		dst.putDouble("y_target", p.y);
		dst.putDouble("z_target", p.z);
	}

	@Nullable
	private static Vec3 worldAim(@Nullable ServerLevel sl, @Nullable Vec3 p) {
		if (p == null || !Double.isFinite(p.x) || !Double.isFinite(p.y) || !Double.isFinite(p.z)) {
			return null;
		}
		if (p.x * p.x + p.z * p.z < 1.0 && Math.abs(p.y) < 1.0) {
			return null;
		}
		if (com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(p)) {
			if (sl == null) {
				return null;
			}
			Vec3 w = VS2ReflectionHelper.worldPosForFlightTicket(sl, p.x, p.y, p.z);
			if (w == null || com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(w)) {
				return null;
			}
			return w;
		}
		return p;
	}

	@Nullable
	static Vec3 shipWorldPos(ServerLevel level, long shipId) {
		return com.yourname.radaraddon.radar.RadarContactResolve.pos(level, shipId);
	}

	/** 高空突防离轨俯仰：70°～90° 朝天，默认 80°。火控转架仍用；弹体离架后再爬升。 */
	public static final double HIGH_LAUNCH_PITCH_DEG = 80.0;

	private static Vec3 pinSpawnOnRail(ServerLevel level, Vec3 spawn) {
		if (spawn == null) {
			return Vec3.ZERO;
		}
		Vec3 world = VS2ReflectionHelper.worldPosForFlightTicket(level, spawn.x, spawn.y, spawn.z);
		if (world == null) {
			world = CannonScopeAttachments.ensureWorldCoords(level, BlockPos.containing(spawn), spawn);
		}
		return world != null ? world : spawn;
	}

	/** 相对发射架 0 速入座：只叠舰速，不把弹甩出挂架。 */
	private static void seatOnRail(OrdinanceMissileEntity missile, ServerLevel level, BlockPos velHint,
			Vec3 spawn, Vec3 worldDir) {
		Vec3 axis = worldDir == null || worldDir.lengthSqr() < 1.0e-12 ? new Vec3(0.0, 1.0, 0.0) : worldDir.normalize();
		missile.setPos(spawn.x, spawn.y, spawn.z);
		missile.shoot(axis.x, axis.y, axis.z, 0.04F, 0.0F);
		BreadMissileVsSafety.alignLookToDir(missile, axis, true);
		RackVsLaunch.stampShipVelocityBeforeSpawn(missile, level, velHint, false);
		missile.setPos(spawn.x, spawn.y, spawn.z);
		Vec3 d = missile.getDeltaMovement();
		double along = d.dot(axis);
		if (along > 0.0) {
			missile.setDeltaMovement(d.subtract(axis.scale(along)));
		}
		missile.hasImpulse = true;
	}

	/** 扬尘打在喷管/垫子，不要打弹体中心（会浮在半空）。 */
	private static Vec3 padOf(OrdinanceMissileEntity missile, Vec3 spawn, Vec3 axis) {
		Vec3 a = axis == null || axis.lengthSqr() < 1.0e-12 ? new Vec3(0.0, 1.0, 0.0) : axis.normalize();
		int n = missile == null ? 8 : Math.max(3, missile.segmentCount());
		return spawn.subtract(a.scale(n * 0.5));
	}

	private static void reassertWorldSpawn(ServerLevel level, Entity missile, Vec3 spawn) {
		if (missile == null || spawn == null) {
			return;
		}
		Vec3 now = VS2ReflectionHelper.worldPosForFlightTicket(level, missile.getX(), missile.getY(), missile.getZ());
		Vec3 pin = now != null ? now : spawn;
		int cx = net.minecraft.util.Mth.floor(missile.getX()) >> 4;
		int cz = net.minecraft.util.Mth.floor(missile.getZ()) >> 4;
		if (VS2ReflectionHelper.isOfficialShipyardChunk(level, cx, cz)) {
			pin = spawn;
		}
		if (Math.abs(pin.x - missile.getX()) > 0.25 || Math.abs(pin.z - missile.getZ()) > 0.25
				|| Math.abs(pin.y - missile.getY()) > 0.25) {
			missile.setPos(pin.x, pin.y, pin.z);
		}
		com.yourname.radaraddon.BreadMissileVsSafety.unstickLaunchCollision(missile);
	}

	public static Vec3 loftForPlan(Vec3 dir, @Nullable OrdinanceFirePlan plan) {
		if (plan == null || plan.profile != OrdinanceFirePlan.PROF_HIGH) {
			return dir == null || dir.lengthSqr() < 1.0e-12 ? new Vec3(0.0, 1.0, 0.0) : dir.normalize();
		}
		return loftHigh(dir);
	}

	public static Vec3 loftHigh(Vec3 dir) {
		Vec3 d = dir == null || dir.lengthSqr() < 1.0e-12 ? new Vec3(0.0, 1.0, 0.0) : dir.normalize();
		Vec3 flat = new Vec3(d.x, 0.0, d.z);
		if (flat.lengthSqr() < 1.0e-8) {
			return new Vec3(0.0, 1.0, 0.0);
		}
		double elev = Math.toRadians(HIGH_LAUNCH_PITCH_DEG);
		return flat.normalize().scale(Math.cos(elev)).add(0.0, Math.sin(elev), 0.0).normalize();
	}

	/** 火控 SAM：不要沿甲板贴面轴直冲天，压向锁定舰。 */
	private static Vec3 samPitchOver(ServerLevel level, Vec3 worldPos, Vec3 worldDir,
			@Nullable OrdinanceFirePlan plan) {
		Vec3 dir = worldDir == null || worldDir.lengthSqr() < 1.0e-12 ? new Vec3(0.0, 1.0, 0.0) : worldDir;
		if (plan == null || plan.profile != OrdinanceFirePlan.PROF_SAM) {
			return dir.normalize();
		}
		Vec3 ship = plan.shipId != 0L ? shipWorldPos(level, plan.shipId) : null;
		if (ship == null && plan.gps != null && plan.gps.lengthSqr() > 1.0) {
			ship = plan.gps;
		}
		if (ship != null && worldPos != null) {
			Vec3 flat = new Vec3(ship.x - worldPos.x, 0.0, ship.z - worldPos.z);
			if (flat.lengthSqr() > 4.0) {
				double up = Mth.clamp(Math.sqrt(flat.lengthSqr()) * 0.05, 0.10, 0.28);
				return flat.normalize().add(0.0, up, 0.0).normalize();
			}
		}
		if (Math.abs(dir.y) < 0.72) {
			return dir.normalize();
		}
		Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
		if (flat.lengthSqr() < 1.0e-8) {
			return new Vec3(0.0, 0.18, 1.0).normalize();
		}
		return flat.normalize().add(0.0, 0.18, 0.0).normalize();
	}

	private static void clearAim(CompoundTag dst) {
		dst.remove("target_ship");
		dst.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
		dst.remove("target_x");
		dst.remove("target_y");
		dst.remove("target_z");
		dst.remove("x_target");
		dst.remove("y_target");
		dst.remove("z_target");
	}

	private static void copyGps(CompoundTag src, CompoundTag dst) {
		copyGps(src, dst, null);
	}

	private static void copyGps(CompoundTag src, CompoundTag dst, @Nullable ServerLevel sl) {
		if (src == null || dst == null) {
			return;
		}
		if (src.contains("\u9501\u5B9A\u6A21\u5F0F")) {
			dst.putBoolean("\u9501\u5B9A\u6A21\u5F0F", src.getBoolean("\u9501\u5B9A\u6A21\u5F0F"));
		}
		long sid = src.getLong("target_ship");
		if (sid != 0L) {
			dst.putLong("target_ship", sid);
		}
		if (src.contains("\u9891\u9053")) {
			dst.putString("\u9891\u9053", src.getString("\u9891\u9053"));
		}
		boolean hasAim = src.getBoolean("\u5750\u6807\u6A21\u5F0F")
				|| src.contains("target_x") || src.contains("x_target");
		if (!hasAim) {
			return;
		}
		double x = src.contains("target_x") ? src.getDouble("target_x") : src.getDouble("x_target");
		double y = src.contains("target_y") ? src.getDouble("target_y") : src.getDouble("y_target");
		double z = src.contains("target_z") ? src.getDouble("target_z") : src.getDouble("z_target");
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
				|| x * x + z * z < 1.0 && !src.getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT)) {
			return;
		}
		Vec3 p = new Vec3(x, y, z);
		if (com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(p) && sl != null) {
			Vec3 w = VS2ReflectionHelper.worldPosForFlightTicket(sl, x, y, z);
			if (w != null && !com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(w)) {
				p = w;
			} else {
				return;
			}
		}
		writeAim(dst, p);
		if (src.getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT)) dst.putBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT,true);
	}

	public static boolean tryFireMounted(ServerLevel level, PitchOrientedContraptionEntity poce,
			MountedOrdinanceContraption contraption) {
		return tryFireMounted(level, poce, contraption, null, null);
	}

	public static boolean tryFireMounted(ServerLevel level, PitchOrientedContraptionEntity poce,
			MountedOrdinanceContraption contraption, @Nullable OrdinanceFirePlan plan) {
		return tryFireMounted(level, poce, contraption, plan, null);
	}

	public static boolean tryFireMounted(ServerLevel level, PitchOrientedContraptionEntity poce,
			MountedOrdinanceContraption contraption, @Nullable OrdinanceFirePlan plan,
			@Nullable BlockPos bindHint) {
		if (level == null || poce == null || contraption == null || contraption.getBlocks() == null) {
			return false;
		}
		if (OrdinancePlatform.crewOwned(poce)) return false;
		BlockPos seekerLocal = null;
		BlockPos ecmLocal = null;
		for (var e : contraption.getBlocks().entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				continue;
			}
			OrdinanceKind kind = OrdinanceKind.of(info.state().getBlock());
			if (kind != null && kind.isGuide()) {
				seekerLocal = e.getKey();
				break;
			}
			if (kind == OrdinanceKind.ECM && ecmLocal == null) {
				ecmLocal = e.getKey();
			}
		}
		if (seekerLocal == null) {
			seekerLocal = ecmLocal;
		}
		if (seekerLocal == null) {
			return false;
		}
		OrdinanceLayout layout = OrdinanceScan.scanContraption(contraption, seekerLocal);
		if (layout == null) {
			return false;
		}
		if (layout.fromTail.stream().anyMatch(p -> com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(level,contraption.anchor.offset(p)))) return false;
		OrdinanceBuild build = OrdinanceBuild.fromContraption(contraption, layout);
		if (!build.fuelReady) {
			return false;
		}
		if (!beginFire(layout)) {
			return false;
		}
		try {
		BlockPos mountHint = CannonScopeInteract.mountFromPoce(poce);
		Direction along = poce.getInitialOrientation();
		if (along == null) {
			along = layout.axis;
		}
		Vec3 localBase = layout.yardCenter != null ? layout.yardCenter : Vec3.atCenterOf(BlockPos.ZERO);
		Vec3 localAlong = new Vec3(along.getStepX(), along.getStepY(), along.getStepZ());
		Vec3 base = CannonScopeAttachments.ensureWorldCoords(
				level, mountHint, poce.toGlobalVector(localBase, 0.0F));
		Vec3 tip = CannonScopeAttachments.ensureWorldCoords(
				level, mountHint, poce.toGlobalVector(localBase.add(localAlong), 0.0F));
		Vec3 worldDir = stackedWorldDir(level, poce, mountHint, layout);
		if (worldDir == null || worldDir.lengthSqr() < 1.0e-10) {
			worldDir = tip.subtract(base);
		}
		if (worldDir.lengthSqr() < 1.0e-10) {
			Object ship = mountHint == null ? null : VS2ReflectionHelper.shipManaging(level, mountHint);
			worldDir = CannonScopeAim.worldLookFromPoce(poce, 1.0F, ship);
			if (worldDir == null || worldDir.lengthSqr() < 1.0e-10) {
				worldDir = localAlong;
			}
		}
		if (worldDir.lengthSqr() < 1.0e-10) {
			worldDir = new Vec3(0.0, 1.0, 0.0);
		} else {
			worldDir = worldDir.normalize();
		}
		BlockPos velHint = mountHint != null ? mountHint : poce.blockPosition();
		plan = resolveAirbornePlan(level, velHint, plan);
		if (plan != null && plan.profile == OrdinanceFirePlan.PROF_SAM) {
			worldDir = samPitchOver(level, base, worldDir, plan);
		}
		OrdinanceMissileEntity missile = new OrdinanceMissileEntity(
				RadarAddonMod.ORDINANCE_MISSILE.get(), level);
		missile.setLayout(build.kinds);
		missile.setLegacyMask(OrdinanceLook.maskFromStates(p -> {
			StructureBlockInfo info = contraption.getBlocks() == null ? null : contraption.getBlocks().get(p);
			return info == null ? null : info.state();
		}, layout.fromTail));
		missile.pickup = AbstractArrow.Pickup.DISALLOWED;
		missile.setSilent(true);
		missile.setBaseDamage(0.0);
		missile.setKnockback(0);
		missile.setNoGravity(true);
		missile.setCritArrow(false);
		CompoundTag dst = missile.getPersistentData();
		dst.putFloat(TaovHeBlast.NBT_AI_HE, build.hePower());
		build.stamp(dst);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LX, worldDir.x);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LY, worldDir.y);
		dst.putDouble(OrdinanceBallisticFlight.NBT_LZ, worldDir.z);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DX, worldDir.x);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DY, worldDir.y);
		dst.putDouble(BreadMissileVsSafety.NBT_MUZZLE_DZ, worldDir.z);
		Vec3 spawn = pinSpawnOnRail(level, base);
		seatOnRail(missile, level, velHint, spawn, worldDir);
		Vec3 pad = padOf(missile, spawn, worldDir);
		stampPlan(missile, pad, plan);
		stampIff(level, missile);
		boolean albm = OrdinanceFirePlan.isAlbm(missile.getPersistentData().getByte(OrdinanceBallisticFlight.NBT_PF));
		missile.setEngineLit(!albm);
		if (albm) {
			missile.getPersistentData().putBoolean(OrdinanceBallisticFlight.NBT_ENG, false);
		}
		if (!level.addFreshEntity(missile)) {
			return false;
		}
		if (com.yourname.radaraddon.diag.RadarDiagGate.on()) {
			com.yourname.radaraddon.diag.RadarDiagWeapons.launch(missile);
		}
		PendingPgBind.onSpawned(missile);
		ContraptionRackAccess.recordSpawnWorld(
				level, bindHint != null ? bindHint : velHint, spawn);
		reassertWorldSpawn(level, missile, spawn);
		for (BlockPos localPos : layout.fromTail) {
			if (localPos.equals(BlockPos.ZERO)) {
				continue;
			}
			poce.setBlock(localPos, new StructureBlockInfo(localPos, Blocks.AIR.defaultBlockState(), null));
			contraption.getBlocks().remove(localPos);
			contraption.presentBlockEntities.remove(localPos);
		}
		OrdinanceFlightAudio.playLaunch(level, spawn);
		if (!albm) {
			OrdinanceLaunchDust.burst(level, pad);
		}
		return true;
		} finally {
			endFire(layout);
		}
	}

	@Nullable
	private static Vec3 stackedWorldDir(ServerLevel level, PitchOrientedContraptionEntity poce,
			BlockPos mountHint, OrdinanceLayout layout) {
		if (poce == null || layout == null || layout.fromTail == null || layout.fromTail.size() < 2) {
			return null;
		}
		BlockPos tailL = layout.fromTail.get(0);
		BlockPos noseL = layout.fromTail.get(layout.fromTail.size() - 1);
		if (tailL == null || noseL == null || tailL.equals(noseL)) {
			return null;
		}
		Vec3 wt = CannonScopeAttachments.ensureWorldCoords(level, mountHint,
				poce.toGlobalVector(Vec3.atCenterOf(tailL), 0.0F));
		Vec3 wn = CannonScopeAttachments.ensureWorldCoords(level, mountHint,
				poce.toGlobalVector(Vec3.atCenterOf(noseL), 0.0F));
		if (wt == null || wn == null) {
			return null;
		}
		Vec3 stacked = wn.subtract(wt);
		return stacked.lengthSqr() > 1.0e-8 ? stacked.normalize() : null;
	}

	@Nullable
	private static Vec3 stackedWorldDirLand(Object ship, OrdinanceLayout layout) {
		if (ship == null || layout == null || layout.fromTail == null || layout.fromTail.size() < 2) {
			return null;
		}
		BlockPos tailL = layout.fromTail.get(0);
		BlockPos noseL = layout.fromTail.get(layout.fromTail.size() - 1);
		if (tailL == null || noseL == null || tailL.equals(noseL)) {
			return null;
		}
		Vec3 wt = VS2ReflectionHelper.shipyardPosToWorld(ship, tailL.getX() + 0.5, tailL.getY() + 0.5, tailL.getZ() + 0.5);
		Vec3 wn = VS2ReflectionHelper.shipyardPosToWorld(ship, noseL.getX() + 0.5, noseL.getY() + 0.5, noseL.getZ() + 0.5);
		if (wt == null || wn == null) {
			return null;
		}
		Vec3 stacked = wn.subtract(wt);
		return stacked.lengthSqr() > 1.0e-8 ? stacked.normalize() : null;
	}

	@Nullable
	private static Vec3 telAimNear(ServerLevel level, OrdinanceLayout layout) {
		if (layout == null || layout.fromTail == null) {
			return null;
		}
		for (BlockPos p : layout.fromTail) {
			for (Direction d : Direction.values()) {
				BlockEntity be = ExistingBlockEntities.get(level, p.relative(d));
				if (be instanceof OrdinanceTelBlockEntity tel) {
					Vec3 aim = tel.aimDir();
					if (aim != null && aim.lengthSqr() > 1.0e-8) {
						return aim;
					}
				}
			}
		}
		return null;
	}

	private static long fireKey(OrdinanceLayout layout) {
		if (layout == null || layout.fromTail == null || layout.fromTail.isEmpty()) {
			return 0L;
		}
		BlockPos a = layout.fromTail.get(0);
		BlockPos b = layout.fromTail.get(layout.fromTail.size() - 1);
		long av = a == null ? 0L : a.asLong();
		long bv = b == null ? 0L : b.asLong();
		return av ^ (bv * 31L) ^ ((long) layout.length() << 8);
	}

	private static boolean beginFire(OrdinanceLayout layout) {
		long k = fireKey(layout);
		if (k == 0L) {
			return true;
		}
		synchronized (FIRING_KEYS) {
			return FIRING_KEYS.add(k);
		}
	}

	private static void endFire(OrdinanceLayout layout) {
		long k = fireKey(layout);
		if (k == 0L) {
			return;
		}
		synchronized (FIRING_KEYS) {
			FIRING_KEYS.remove(k);
		}
	}

	private static void stampIff(ServerLevel level, Entity missile) {
		if (level == null || missile == null) {
			return;
		}
		long sid = com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(missile);
		if (sid == 0L) {
			return;
		}
		int iff = IffRegistry.get(level, sid);
		if (iff != 0) {
			missile.getPersistentData().putInt(LaserPointerOps.NBT_LAUNCH_IFF, iff);
		}
	}

	/**
	 * 拆掉弹体后把这一格船坞体素钉住。弹实体若曾进船坞 section，VS unwatch 会让投影缺一块，重进才恢复。
	 */
	private static void pinYardAfterBreak(ServerLevel level, Iterable<BlockPos> parts) {
		if (level == null || parts == null) {
			return;
		}
		java.util.HashSet<Long> seen = new java.util.HashSet<>();
		for (BlockPos p : parts) {
			if (p == null) {
				continue;
			}
			int cx = p.getX() >> 4;
			int cz = p.getZ() >> 4;
			if (Math.abs(cx) < 100_000 && Math.abs(cz) < 100_000) {
				continue;
			}
			if (!seen.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz))) {
				continue;
			}
			if (!VS2ReflectionHelper.isOfficialShipyardChunk(level, cx, cz)
					&& !VS2ReflectionHelper.isShipyardClaimChunk(level, cx, cz)) {
				continue;
			}
			try {
				level.getChunkSource().updateChunkForced(new net.minecraft.world.level.ChunkPos(cx, cz), true);
			} catch (Throwable ignored) {
			}
		}
	}
}
