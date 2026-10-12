package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.entity.FireBombtansheEntity;

public class FireBombgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		Direction faceDir = facingOf(world.getBlockState(pos));
		double fromX = x + 0.5 + faceDir.getStepX() * 0.6;
		double fromY = y - 2 + faceDir.getStepY() * 0.6;
		double fromZ = z + 0.5 + faceDir.getStepZ() * 0.6;
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, pos, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.6);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.6, false);
			}
		}
		if (world instanceof ServerLevel projectileLevel) {
			Projectile _entityToSpawn = spawnArrow(projectileLevel, 20, 5);
			_entityToSpawn.setPos(fromX, fromY, fromZ);
			Vec3 face = new Vec3(faceDir.getStepX(), faceDir.getStepY(), faceDir.getStepZ());
			if (face.lengthSqr() < 1.0e-8) {
				face = new Vec3(0.0, -1.0, 0.0);
			} else {
				face = face.normalize();
			}
			RackLaunchSpawn launch = new RackLaunchSpawn(fromX, fromY, fromZ, face.x, face.y, face.z);
			RackVsLaunch.tagBombDrop(_entityToSpawn, projectileLevel, pos, launch);
			projectileLevel.addFreshEntity(_entityToSpawn);
		}
		world.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
	}

	private static Direction facingOf(BlockState bs) {
		Property<?> prop = bs.getBlock().getStateDefinition().getProperty("facing");
		if (prop instanceof DirectionProperty dp) {
			return bs.getValue(dp);
		}
		prop = bs.getBlock().getStateDefinition().getProperty("axis");
		if (prop instanceof EnumProperty<?> ep && ep.getPossibleValues().toArray()[0] instanceof Direction.Axis) {
			@SuppressWarnings("unchecked")
			EnumProperty<Direction.Axis> axisProp = (EnumProperty<Direction.Axis>) ep;
			return Direction.fromAxisAndDirection(bs.getValue(axisProp), Direction.AxisDirection.POSITIVE);
		}
		return Direction.NORTH;
	}

	private static Projectile spawnArrow(Level level, float damage, int knockback) {
		AbstractArrow entityToSpawn = new FireBombtansheEntity(MianbaosModernwarfareModEntities.FIRE_BOMBTANSHE.get(), level);
		entityToSpawn.setBaseDamage(damage);
		entityToSpawn.setKnockback(knockback);
		entityToSpawn.setSilent(true);
		return entityToSpawn;
	}
}
