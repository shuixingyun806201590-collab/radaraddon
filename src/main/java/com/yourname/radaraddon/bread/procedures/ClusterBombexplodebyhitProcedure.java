package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.entity.LittlebombEntity;

public class ClusterBombexplodebyhitProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		double explosion_radius = 0;
		double particleRadius = 0;
		double particleAmount = 0;
		double littlebombnumber = 0;
		double fromZ = 0;
		double angle = 0;
		double fromX = 0;
		double fromY = 0;
		if (Math.random() < 0.3) {
			com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(world, x, y, z,
					com.yourname.radaraddon.munitions.WeaponSpectacle.LARGE,
					com.yourname.radaraddon.munitions.TaovHeBlast.CLUSTER_POWER);
			BreadBoomSounds.heavyBomb(world, x, y, z);
			com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, com.yourname.radaraddon.munitions.TaovHeBlast.CLUSTER_POWER, null);
			if (world instanceof Level _level && !_level.isClientSide())
				_level.explode(null, x, y, z, com.yourname.radaraddon.munitions.TaovHeBlast.CLUSTER_POWER, Level.ExplosionInteraction.BLOCK);
			com.yourname.radaraddon.munitions.TaovHeBlast.craterForHe(world, x, y, z, com.yourname.radaraddon.munitions.TaovHeBlast.CLUSTER_POWER);
			Explosionshrapnel1Procedure.execute(world, x, y, z);
			com.yourname.radaraddon.munitions.ClusterSubOps.scatter(world, x, y, z);
		}
	}
}
