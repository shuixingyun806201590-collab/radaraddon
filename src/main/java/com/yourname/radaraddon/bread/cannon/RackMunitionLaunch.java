package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.bread.entity.Agm1tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm2tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm3tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm4tansheEntity;
import com.yourname.radaraddon.bread.entity.Antitankmissile5tansheEntity;
import com.yourname.radaraddon.bread.entity.Antitankmissile6tansheEntity;
import com.yourname.radaraddon.bread.entity.TvguidedtansheEntity;
import com.yourname.radaraddon.bread.entity.ArmmissiletansheEntity;
import com.yourname.radaraddon.bread.entity.BombtansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile2tansheEntity;
import com.yourname.radaraddon.bread.entity.ClusterbombtansheEntity;
import com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity;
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
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.entity.NuclearbombtansheEntity;
import com.yourname.radaraddon.bread.entity.NuclearcruisemissiletansheEntity;
import com.yourname.radaraddon.bread.entity.RocketstanshewuEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.munitions.TaovNukeStrike;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * Spawn munitions from a pylon {@link BlockState} that may live in a Create contraption
 * (world {@code getBlockState} is air after assembly).
 */
public final class RackMunitionLaunch {

	private RackMunitionLaunch() {}

	public static boolean spawn(ServerLevel sl, BlockState state, RackLaunchSpawn launch, BlockPos tagPos) {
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
					: (LaserPodRackScan.isAgmKind(kind) || LaserPodRackScan.isOpticalMitlKind(kind) || kind == 13 || kind == 14
					|| kind == 16 || kind == 17 || kind == 20 || kind == 15 || kind == 0 || kind == 1 ? 2.0F : 1.0F);
			arrow.shoot(launch.dx(), launch.dy(), launch.dz(), speed, 0.0F);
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
		if (arrow instanceof com.yourname.radaraddon.pbk.PbkBombEntity pbk)
			com.yourname.radaraddon.pbk.PbkRackLaunch.configure(pbk, sl, tagPos);
		if (!sl.addFreshEntity(arrow)) {
			return false;
		}
		play(sl, arrow, slot.kind());
		if (LaserPodRackScan.isAgmKind(kind) || LaserPodRackScan.isOpticalMitlKind(kind)
				|| LaserPodRackScan.isAtgmDualKind(kind)) {
			PendingPgBind.onSpawned(arrow);
		}
		if (kind == 13 || kind == 14 || kind == 16 || kind == 17 || kind == 20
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
		if (!sl.addFreshEntity(arrow)) {
			return false;
		}
		play(sl, arrow, (byte) 9);
		PendingPgBind.onSpawned(arrow);
		AamDropSafe.flushLaunchDirSync(arrow);
		return true;
	}

	@Nullable
	private static AbstractArrow createArrow(ServerLevel sl, BlockState state, byte kind) {
		AbstractArrow kg = com.yourname.radaraddon.munitions.kg.KgDrop.arrowFor(sl, state);
		if (kg != null) return kg;
		if (state.getBlock() == com.yourname.radaraddon.pbk.PbkContent.RACK)
			return new com.yourname.radaraddon.pbk.PbkBombEntity(com.yourname.radaraddon.pbk.PbkContent.BOMB_ENTITY, sl);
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
			case 5 -> new CruisemissiletansheEntity(MianbaosModernwarfareModEntities.CRUISEMISSILETANSHE.get(), sl);
			case 6 -> new EarthpenetratorbombtansheEntity(MianbaosModernwarfareModEntities.EARTHPENETRATORBOMBTANSHE.get(), sl);
			case 7 -> new Agm1tansheEntity(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(), sl);
			case 8 -> new Agm2tansheEntity(MianbaosModernwarfareModEntities.AGM_2TANSHE.get(), sl);
			case 9 -> new Antitankmissile6tansheEntity(MianbaosModernwarfareModEntities.ANTITANKMISSILE_6TANSHE.get(), sl);
			case 18 -> new Agm3tansheEntity(MianbaosModernwarfareModEntities.AGM_3TANSHE.get(), sl);
			case 19 -> new Agm4tansheEntity(MianbaosModernwarfareModEntities.AGM_4TANSHE.get(), sl);
			case 10 -> new GroundmissiletansheEntity(MianbaosModernwarfareModEntities.GROUNDMISSILETANSHE.get(), sl);
			case 11 -> new Groundmissile2tansheEntity(MianbaosModernwarfareModEntities.GROUNDMISSILE_2TANSHE.get(), sl);
			case 12 -> new Groundmissile3tansheEntity(MianbaosModernwarfareModEntities.GROUNDMISSILE_3TANSHE.get(), sl);
			case 13 -> new Closemissile1tansheEntity(MianbaosModernwarfareModEntities.CLOSEMISSILE_1TANSHE.get(), sl);
			case 16 -> new Closemissile2tansheEntity(MianbaosModernwarfareModEntities.CLOSEMISSILE_2TANSHE.get(), sl);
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
			case 28 -> new NuclearcruisemissiletansheEntity(MianbaosModernwarfareModEntities.NUCLEARCRUISEMISSILETANSHE.get(), sl);
			case 30 -> new GlidebombtansheEntity(MianbaosModernwarfareModEntities.GLIDEBOMBTANSHE.get(), sl);
			case 31, 32 -> new RocketstanshewuEntity(MianbaosModernwarfareModEntities.ROCKETSTANSHEWU.get(), sl);
			case 33 -> new TvguidedtansheEntity(MianbaosModernwarfareModEntities.TV_GUIDED_TANSHE.get(), sl);
			default -> null;
		};
	}

	private static void play(ServerLevel sl, AbstractArrow arrow, byte kind) {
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
