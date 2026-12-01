package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.entity.Groundmissile3tansheEntity;

public class Groundmissile3goProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
		BlockPos cell = BlockPos.containing(x, y, z);
		if (com.yourname.radaraddon.munition.MunitionLoad.vlsFuelPct(world, cell) <= 0) {
			return;
		}
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missilelaunch")), SoundSource.NEUTRAL, 12, (float) 0.8);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missilelaunch")), SoundSource.NEUTRAL, 12, (float) 0.8, false);
			}
		}
		if (world instanceof ServerLevel projectileLevel) {
			AbstractArrow missile = new Groundmissile3tansheEntity(MianbaosModernwarfareModEntities.GROUNDMISSILE_3TANSHE.get(), projectileLevel);
			missile.setBaseDamage(5);
			missile.setKnockback(1);
			missile.setSilent(true);
			if (!com.yourname.radaraddon.munition.VlsFlight.prepare(missile, world, cell)) {
				return;
			}
			com.yourname.radaraddon.guidance.aam.AamKind.VLS_SAM.tag(missile);
			RackLaunchSpawn launch = RackVsLaunch.resolveAlongFacing(world, x, y, z);
			missile.setPos(launch.x(), launch.y(), launch.z());
			missile.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
			RackVsLaunch.copyVlsCellTarget(missile, world, cell);
			RackVsLaunch.stampShipVelocityBeforeSpawn(missile, projectileLevel, cell);
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), missile)) {
				return;
			}
			com.yourname.radaraddon.munition.VlsFlight.leaveTube(missile, launch);
		} else {
			return;
		}
		world.setBlock(BlockPos.containing(x, y, z), Blocks.AIR.defaultBlockState(), 3);
	}
}
