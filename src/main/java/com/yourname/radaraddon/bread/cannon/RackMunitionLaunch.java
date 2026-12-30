package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.bread.block.Lmur305RackBlock;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.bread.entity.Agm1tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm2tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm3tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm4tansheEntity;
import com.yourname.radaraddon.bread.entity.Antitankmissile5tansheEntity;
import com.yourname.radaraddon.bread.entity.Antitankmissile6tansheEntity;
import com.yourname.radaraddon.bread.entity.TvguidedtansheEntity;
import com.yourname.radaraddon.bread.entity.ArmmissiletansheEntity;
import com.yourname.radaraddon.bread.entity.BombtansheEntity;
import com.yourname.radaraddon.bread.entity.ClusterbombtansheEntity;
import com.yourname.radaraddon.bread.entity.Kh101CruisemissileEntity;
import com.yourname.radaraddon.bread.entity.EarthpenetratorbombtansheEntity;
import com.yourname.radaraddon.bread.entity.Farmissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.Farmissile2tansheEntity;
import com.yourname.radaraddon.bread.entity.FireBombtansheEntity;
import com.yourname.radaraddon.bread.entity.GasbombtansheEntity;
import com.yourname.radaraddon.bread.entity.Groundmissile2tansheEntity;
import com.yourname.radaraddon.bread.entity.Groundmissile3tansheEntity;
import com.yourname.radaraddon.bread.entity.GroundmissiletansheEntity;
import com.yourname.radaraddon.bread.entity.HighresistancebombtansheEntity;
import com.yourname.radaraddon.bread.entity.Jdam1tansheEntity;
import com.yourname.radaraddon.bread.entity.Jdam2TansheEntity;
import com.yourname.radaraddon.bread.entity.GlidebombtansheEntity;
import com.yourname.radaraddon.bread.entity.MediumBombtansheEntity;
import com.yourname.radaraddon.bread.entity.Missile2tansheEntity;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.entity.NuclearbombtansheEntity;
import com.yourname.radaraddon.bread.entity.NuclearcruisemissiletansheEntity;
import com.yourname.radaraddon.bread.entity.RocketstanshewuEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.munitions.TaovNukeStrike;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * Spawn munitions from a pylon {@link BlockState} that may live in a Create contraption
 * (world {@code getBlockState} is air after assembly).
 */
public final class RackMunitionLaunch {

	private RackMunitionLaunch() {}

    /** Check the arming interval and match the exact loaded rail. */
    public static boolean fireLmur(ServerLevel level, BlockPos pos, BlockState state) {
        if (!VsPhysics.isLiveLevel(level) || !(state.getBlock() instanceof Lmur305RackBlock)
                || ExistingBlockEntities.blockState(level, pos) != state || RackNativeFire.blocked(level, pos)
                || !MunitionLoad.canFire(level, pos)) return false;
        var be = ExistingBlockEntities.get(level, pos);
        if (be == null || be.isRemoved()) return false;
        Vec3 local = Lmur305RackBlock.railCenter(state, pos, RackVisualShift.readForge(be));
        Object ship = VsPhysics.shipAt(level, pos);
        Vec3 center = ship == null ? local : VsPhysics.pointToWorld(ship, local, false);
        if (center == null) return false;
        Vec3 axis = RackVsLaunch.resolveSeat(level, pos.getX(), pos.getY(), pos.getZ(),
                RackVsLaunch.pitchBiasAt(level, pos.getX(), pos.getY(), pos.getZ())).dir();
        var launch = new RackLaunchSpawn(center.x, center.y, center.z, axis.x, axis.y, axis.z);
        return spawn(level, state, launch, pos, () -> {
            if (level.getBlockState(pos) != state || be.isRemoved()) return false;
            BlockState next = MountableWeaponRack.nextAfterFire(state);
            // The empty mixed rack has no inventory. Let onRemove return any unrelated stored items.
            if (next.hasBlockEntity()) RackStateSwap.setKeepingData(level, pos, next);
            else level.setBlock(pos, next, 3);
            return level.getBlockState(pos) == next;
        });
    }

	public static boolean spawn(ServerLevel sl, BlockState state, RackLaunchSpawn launch, BlockPos tagPos) {
        return spawn(sl, state, launch, tagPos, null);
    }

    static boolean spawn(ServerLevel sl, BlockState state, RackLaunchSpawn launch, BlockPos tagPos,
                         @Nullable BooleanSupplier consumeLmur) {
		if (sl == null || state == null || launch == null) {
			return false;
		}
		// Fleet rounds launch through FleetLauncherBlockEntity.request only; the shared kind 5 is the bread cruise missile.
		if (state.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock) {
			return false;
		}
		LaserPodRackScan.Slot slot = LaserPodRackScan.classify(state, tagPos);
		if (slot == null || !slot.loaded()) {
			return false;
		}
        boolean lmur = LaserPodRackScan.isLmurKind(slot.kind());
        if (lmur && (consumeLmur == null || !OpticalWeaponService.canLaunchLmur(sl, tagPos))) return false;
		if (state.getBlock() instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock heavy) {
			BlockEntity source = ContraptionRackAccess.blockEntityAt(sl, tagPos);
			if (source == null || source.isRemoved()) return false;
			var bomb = com.yourname.radaraddon.munitions.heavy.HeavyBombDrop.create(sl, tagPos, heavy.type, source.getPersistentData(), launch);
			if (!RackNativeFire.add(sl, tagPos, bomb)) return false;
			play(sl, bomb, slot.kind());
			return true;
		}
		AbstractArrow arrow = createArrow(sl, state, slot.kind());
		if (arrow == null) {
			return false;
		}
		if (com.yourname.radaraddon.guidance.AgmFamily.role(arrow) != com.yourname.radaraddon.guidance.AgmFamily.NONE
				&& !com.yourname.radaraddon.eo.OpticalWeaponService.canLaunchAgm(sl, tagPos)) return false;
		arrow.setBaseDamage(20);
		arrow.setKnockback(5);
		arrow.setSilent(true);
		if (LaserPodRackScan.isRocketKind(slot.kind())) {
			arrow.setBaseDamage(slot.kind() == 32 ? 28 : 16);
			arrow.setKnockback(4);
		}
		arrow.setPos(launch.x(), launch.y(), launch.z());
		byte kind = slot.kind();
		boolean ir = FleetRackKinds.isCloseIr(kind);
		boolean mediumAam = FleetRackKinds.base(kind) == 20;
		if (mediumAam) AamKind.fromEntity(arrow).tag(arrow);
		if (arrow instanceof com.yourname.radaraddon.minefield.MineDispenserTansheEntity mine) {
			mine.setMineKind(com.yourname.radaraddon.minefield.GhostMineKind.byRackKind(kind));
			mine.setScatterAgl(com.yourname.radaraddon.minefield.GhostMineServer.scatterAglOf(sl, tagPos, state));
		}
		if (LaserPodRackScan.isBombKind(kind) || kind == 5 || kind == 28) {
			RackVsLaunch.tagBombDrop(arrow, sl, tagPos, launch);
			if (kind == 22) {
				TaovNukeStrike.stampDropOwner(arrow, sl, launch.x(), launch.y(), launch.z());
			}
		} else {
			float speed = LaserPodRackScan.isRocketKind(kind)
					? RocketpodOps.muzzleSpeed(kind)
					: (LaserPodRackScan.isAgmKind(kind) || LaserPodRackScan.isOpticalMitlKind(kind) || ir || kind == 14
					|| kind == 17 || mediumAam || kind == 15 || kind == 0 || kind == 1 ? 2.0F : 1.0F);
			arrow.shoot(launch.dx(), launch.dy(), launch.dz(), speed, 0.0F);
			if (lmur) arrow.setNoGravity(true);
			if (LaserPodRackScan.isRocketKind(kind)) {
				arrow.setNoGravity(true);
				arrow.getPersistentData().putFloat(RocketpodOps.NBT_MOTOR_CAP, RocketpodOps.motorCap(kind));
			}
			Vec3 seeker = launch.dir();
			if (seeker.lengthSqr() > 1.0E-8) {
				AamDropSafe.setLaunchDir(arrow, seeker);
			}
			AamDropSafe.markFromRack(arrow, sl, tagPos, seeker.lengthSqr() > 1.0E-8 ? seeker : null);
			RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, sl, tagPos);
			if (RocketpodOps.isRocketKind(kind)) {
				com.yourname.radaraddon.BreadMissileVsSafety.stampPodRocketFuse(arrow, sl, tagPos);
			}
		}
		if (!com.yourname.radaraddon.eo.OpticalWeaponService.defaultAgmBeforeSpawn(arrow, tagPos)) return false;
        if (lmur && !OpticalWeaponService.owns(arrow)) return false;
		if (arrow instanceof com.yourname.radaraddon.pbk.PbkBombEntity pbk)
			com.yourname.radaraddon.pbk.PbkRackLaunch.configure(pbk, sl, tagPos);
		if (!RackNativeFire.add(sl,tagPos,arrow) || (ir && arrow.isRemoved())) {
			if (ir) PendingPgBind.reject();
			return false;
		}
		// ContraptionRackAccess consumes the rail only on success. Confirm the exact IR handoff first.
		if (ir && PendingPgBind.hasIrTarget()) {
			PendingPgBind.acceptAdded(arrow);
			if (!PendingPgBind.committed()) {
				arrow.discard();
				PendingPgBind.reject();
				return false;
			}
		}
        if (lmur) {
            // Join listeners can deny admission or replace the rack. Never consume a replacement or duplicate a shot.
            if (arrow.isRemoved() || sl.getEntity(arrow.getUUID()) != arrow || !consumeLmur.getAsBoolean()) {
                if (!arrow.isRemoved()) arrow.discard();
                PendingPgBind.reject();
                return false;
            }
            MunitionLoad.onFired(sl, tagPos);
            LaserPodRackScan.invalidateCacheNear(tagPos);
        }
		play(sl, arrow, slot.kind());
		if (LaserPodRackScan.isAgmKind(kind) || LaserPodRackScan.isOpticalMitlKind(kind)
				|| LaserPodRackScan.isAtgmDualKind(kind)) {
			PendingPgBind.onSpawned(arrow);
		}
		if (ir || kind == 14 || kind == 17 || mediumAam
				|| kind == 0 || kind == 1 || LaserPodRackScan.isAgmKind(kind) || LaserPodRackScan.isOpticalMitlKind(kind) || kind == 15
				|| LaserPodRackScan.isRocketKind(kind) || LaserPodRackScan.isAtgmDualKind(kind)) {
			AamDropSafe.flushLaunchDirSync(arrow);
		}
		return true;
	}

	public static boolean spawnAtgm(ServerLevel sl, BlockState state, RackLaunchSpawn launch, BlockPos tagPos,
			boolean topAttack) {
		if (sl == null || state == null || launch == null || state.isAir()) {
			return false;
		}
		AbstractArrow arrow = topAttack
				? new Antitankmissile5tansheEntity(MianbaosModernwarfareModEntities.ANTITANKMISSILE_5TANSHE.get(), sl)
				: new Antitankmissile6tansheEntity(MianbaosModernwarfareModEntities.ANTITANKMISSILE_6TANSHE.get(), sl);
		arrow.setBaseDamage(20);
		arrow.setKnockback(5);
		arrow.setSilent(true);
		arrow.setPos(launch.x(), launch.y(), launch.z());
		arrow.shoot(launch.dx(), launch.dy(), launch.dz(), 2.0F, 0.0F);
		Vec3 seeker = launch.dir();
		if (seeker.lengthSqr() > 1.0E-8) {
			AamDropSafe.setLaunchDir(arrow, seeker);
		}
		AamDropSafe.markFromRack(arrow, sl, tagPos, seeker.lengthSqr() > 1.0E-8 ? seeker : null);
		RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, sl, tagPos);
		if (!RackNativeFire.add(sl,tagPos,arrow)) {
			return false;
		}
		play(sl, arrow, (byte) 9);
		PendingPgBind.onSpawned(arrow);
		AamDropSafe.flushLaunchDirSync(arrow);
		return true;
	}

	@Nullable
	private static AbstractArrow createArrow(ServerLevel sl, BlockState state, byte kind) {
        if (LaserPodRackScan.isLmurKind(kind)) return MianbaosModernwarfareModEntities.LMUR_305.get().create(sl);
		if(kind==80)return MianbaosModernwarfareModEntities.LIGHT_IR_A.get().create(sl);
        if(kind==81)return MianbaosModernwarfareModEntities.LIGHT_IR_B.get().create(sl);
        if(kind==82)return MianbaosModernwarfareModEntities.LIGHT_IR_C.get().create(sl);
        if (kind == FleetRackKinds.MEDIUM_RADAR_A) return MianbaosModernwarfareModEntities.MEDIUM_RADAR_A.get().create(sl);
        if (kind == FleetRackKinds.MEDIUM_RADAR_D) return MianbaosModernwarfareModEntities.MEDIUM_RADAR_D.get().create(sl);
        if (AirRoundMount.fitted(state)) return AirRoundMount.create(state, sl);
		AbstractArrow kg = com.yourname.radaraddon.munitions.kg.KgDrop.arrowFor(sl, state);
		if (kg != null) return kg;
		if (state.getBlock() instanceof com.yourname.radaraddon.pbk.PbkRackBlock rack)
			return rack.createRound(sl);
		if (state.getBlock() == MianbaosModernwarfareModBlocks.TV_GUIDED_MISSILE_RACK.get()) {
			return new TvguidedtansheEntity(MianbaosModernwarfareModEntities.TV_GUIDED_TANSHE.get(), sl);
		}
		if (state.getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK.get()) {
			return new Agm2tansheEntity(MianbaosModernwarfareModEntities.AGM_2TANSHE.get(), sl);
		}
		if (state.getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK.get()) {
			return new Agm3tansheEntity(MianbaosModernwarfareModEntities.AGM_3TANSHE.get(), sl);
		}
		if (state.getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK.get()) {
			return new Agm4tansheEntity(MianbaosModernwarfareModEntities.AGM_4TANSHE.get(), sl);
		}
		return switch (kind) {
			case 0, 1 -> new MissiletansheEntity(MianbaosModernwarfareModEntities.MISSILETANSHE.get(), sl);
			case 3 -> new Jdam1tansheEntity(MianbaosModernwarfareModEntities.JDAM_1TANSHE.get(), sl);
			case 4 -> new Jdam2TansheEntity(MianbaosModernwarfareModEntities.JDAM_2_TANSHE.get(), sl);
			case 5 -> Kh101CruisemissileEntity.fromRack(state, sl);
			case 6 -> new EarthpenetratorbombtansheEntity(MianbaosModernwarfareModEntities.EARTHPENETRATORBOMBTANSHE.get(), sl);
			case 7 -> new Agm1tansheEntity(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(), sl);
			case 8 -> new Agm2tansheEntity(MianbaosModernwarfareModEntities.AGM_2TANSHE.get(), sl);
			case 9 -> new Antitankmissile6tansheEntity(MianbaosModernwarfareModEntities.ANTITANKMISSILE_6TANSHE.get(), sl);
			case 18 -> new Agm3tansheEntity(MianbaosModernwarfareModEntities.AGM_3TANSHE.get(), sl);
			case 19 -> new Agm4tansheEntity(MianbaosModernwarfareModEntities.AGM_4TANSHE.get(), sl);
			case 10 -> new GroundmissiletansheEntity(MianbaosModernwarfareModEntities.GROUNDMISSILETANSHE.get(), sl);
			case 11 -> new Groundmissile2tansheEntity(MianbaosModernwarfareModEntities.GROUNDMISSILE_2TANSHE.get(), sl);
			case 12 -> new Groundmissile3tansheEntity(MianbaosModernwarfareModEntities.GROUNDMISSILE_3TANSHE.get(), sl);
			case 13, 16, LaserPodRackScan.KIND_CLOSE_3 -> AirRoundMount.createClose(kind, sl);
			case 14 -> new Farmissile1tansheEntity(MianbaosModernwarfareModEntities.FARMISSILE_1TANSHE.get(), sl);
			case 17 -> new Farmissile2tansheEntity(MianbaosModernwarfareModEntities.FARMISSILE_2TANSHE.get(), sl);
			case 15 -> new ArmmissiletansheEntity(MianbaosModernwarfareModEntities.ARM_MISSILE_TANSHE.get(), sl);
			case 20 -> new Missile2tansheEntity(MianbaosModernwarfareModEntities.MISSILE_2TANSHE.get(), sl);
			case 22 -> new NuclearbombtansheEntity(MianbaosModernwarfareModEntities.NUCLEARBOMBTANSHE.get(), sl);
			case 23 -> new BombtansheEntity(MianbaosModernwarfareModEntities.BOMBTANSHE.get(), sl);
			case 24 -> new ClusterbombtansheEntity(MianbaosModernwarfareModEntities.CLUSTERBOMBTANSHE.get(), sl);
			case 25 -> new FireBombtansheEntity(MianbaosModernwarfareModEntities.FIRE_BOMBTANSHE.get(), sl);
			case 45 -> new GasbombtansheEntity(MianbaosModernwarfareModEntities.GASBOMBTANSHE.get(), sl);
			case 36, 37, 38 -> new com.yourname.radaraddon.minefield.MineDispenserTansheEntity(
					MianbaosModernwarfareModEntities.AIRMINETANSHE.get(), sl);
			case 26 -> new MediumBombtansheEntity(MianbaosModernwarfareModEntities.MEDIUM_BOMBTANSHE.get(), sl);
			case 27 -> new HighresistancebombtansheEntity(MianbaosModernwarfareModEntities.HIGHRESISTANCEBOMBTANSHE.get(), sl);
			case 28 -> com.yourname.radaraddon.bread.entity.HeavyNuclearCruiseEntity.fromRack(state, sl);
			case 30 -> new GlidebombtansheEntity(MianbaosModernwarfareModEntities.GLIDEBOMBTANSHE.get(), sl);
			case 31, 32 -> new RocketstanshewuEntity(MianbaosModernwarfareModEntities.ROCKETSTANSHEWU.get(), sl);
			case 33 -> new TvguidedtansheEntity(MianbaosModernwarfareModEntities.TV_GUIDED_TANSHE.get(), sl);
			default -> null;
		};
	}

    public static boolean fireCombined(ServerLevel level, BlockPos pos, int rail, byte expected) {
        if (RackNativeFire.blocked(level,pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof com.yourname.radaraddon.bread.block.CombinedRackBlock rack))
            return ContraptionRackAccess.tryFire(level, pos, rail, expected);
        if (expected == 2 || rack.round(state, rail).kind != expected) return false;
        if (!com.yourname.radaraddon.munition.MunitionLoad.hud(level, pos, expected, 1).fireReady(expected, true))
            return false;
        int shift = com.yourname.radaraddon.aam.RackVisualShift.readForge(level.getBlockEntity(pos));
        Vec3 local = rack.railCenter(state, pos, rail, shift);
        Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, pos);
        Vec3 center = ship == null ? local : com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, local, false);
        if (center == null) return false;
        var tune = com.yourname.radaraddon.aam.RackTune.read(level, pos);
        var launch = RackVsLaunch.resolveSeat(level, pos.getX(), pos.getY(), pos.getZ(),
                com.yourname.radaraddon.aam.AamRackSettings.pitchBiasFromDeg(tune.pitchDeg()));
        Vec3 axis = RackVsLaunch.seekerBoresight(level, pos.getX(), pos.getY(), pos.getZ());
        var arrow = spawnCombined(level, state, pos, expected, center, launch.dir(), axis);
        if (arrow == null) return false;
        if (level.getBlockState(pos) != state || !level.setBlock(pos, rack.remove(state, rail), 3)) {
            arrow.discard();
            PendingPgBind.reject();
            return false;
        }
        finishCombined(level, pos, arrow, expected);
        com.yourname.radaraddon.munition.MunitionLoad.onFired(level, pos);
        LaserPodRackScan.invalidateCacheNear(pos);
        return true;
    }

    @Nullable
    static AbstractArrow spawnCombined(ServerLevel level, BlockState state, BlockPos pos, byte kind,
                                 Vec3 center, Vec3 direction, Vec3 axis) {
        var fleet = com.yourname.radaraddon.bread.block.RackRound.byKind(kind).fleet;
        if (fleet != null) {
            var projectile = com.yourname.radaraddon.fleet.FleetLaunch.create(level, fleet);
            if (!(projectile instanceof AbstractArrow named)) return null;
            named.getPersistentData().putBoolean(AamDropSafe.NBT_COMBINED_RELEASE,true);
            long target = PendingPgBind.peekShipId();
            if (target != 0L) named.getPersistentData().putLong("target_ship", target);
            com.yourname.radaraddon.fleet.FleetFlight.course(named, axis);
            if (!com.yourname.radaraddon.fleet.FleetLaunch.spawn(level, named, pos, center, axis) || named.isRemoved())
                return null;
            if (PendingPgBind.spawned() != named) PendingPgBind.onSpawned(named);
            return named;
        }
        var arrow = createArrow(level, state, kind);
        if (arrow == null) return null;
        byte baseKind = FleetRackKinds.base(kind);
        boolean ir = FleetRackKinds.isCloseIr(baseKind);
        boolean ownTransaction = false;
        if (ir && !PendingPgBind.active()) {
            var cue = com.yourname.radaraddon.guidance.aam.IrLaunchCueService.evaluateAutonomous(level, pos, baseKind);
            if (cue.captured()) {
                PendingPgBind.begin(null, cue.targetId, cue.shotId, cue.irCue);
                ownTransaction = true;
            }
        }
        try {
            arrow.setBaseDamage(20);
            arrow.setKnockback(5);
            arrow.setSilent(true);
            if (baseKind == 20) AamKind.fromEntity(arrow).tag(arrow);
            var be = level.getBlockEntity(pos);
            if (be == null) be = ContraptionRackAccess.blockEntityAt(level, pos);
            if (be != null) {
                var data = be.getPersistentData();
                for (String key : java.util.List.of("所属", "频道", "锁定模式"))
                    if (data.contains(key)) arrow.getPersistentData().put(key, data.get(key).copy());
            }
            arrow.setPos(center.x, center.y, center.z);
            arrow.shoot(direction.x, direction.y, direction.z, 2, 0);
            AamDropSafe.setLaunchDir(arrow, axis);
            AamDropSafe.markFromCombinedRail(arrow, level, pos, axis);
            if (!RackNativeFire.add(level,pos,arrow) || arrow.isRemoved()) {
                PendingPgBind.reject();
                return null;
            }
            if (ir && PendingPgBind.hasIrTarget()) {
                PendingPgBind.acceptAdded(arrow);
                if (!PendingPgBind.committed()) {
                    arrow.discard();
                    PendingPgBind.reject();
                    return null;
                }
            } else if (PendingPgBind.spawned() != arrow) {
                PendingPgBind.onSpawned(arrow);
            }
            return arrow;
        } finally {
            if (ownTransaction) PendingPgBind.end();
        }
    }

    static void finishCombined(ServerLevel level, BlockPos pos, AbstractArrow arrow, byte kind) {
        if (com.yourname.radaraddon.bread.block.RackRound.byKind(kind).fleet != null) return;
        AamDropSafe.flushLaunchDirSync(arrow);
        play(level, arrow, kind);
    }

    private static void play(ServerLevel sl, AbstractArrow arrow, byte kind) {
        if (com.yourname.radaraddon.bread.BombReleaseAudio.supports(arrow)) return;
		boolean rocket = LaserPodRackScan.isRocketKind(kind);
		boolean bomb = LaserPodRackScan.isBombKind(kind) || kind == 5 || kind == 28;
		if (!rocket && !bomb && AamDropSafe.isColdLaunchMissile(arrow)) {
            com.yourname.radaraddon.network.RackFlightSoundPacket.play(sl, arrow);
            return;
        }
		var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(
				rocket ? "radaraddon:rocket_launcher"
						: (bomb ? "block.metal_pressure_plate.click_off" : "radaraddon:missile_launcher")));
		if (sound != null) {
			sl.playSound(null, arrow.getX(), arrow.getY(), arrow.getZ(), sound, SoundSource.BLOCKS, rocket && kind == 32 ? 8.0F : 5.0F,
					bomb ? 0.6F : 0.8F);
		}
	}
}
