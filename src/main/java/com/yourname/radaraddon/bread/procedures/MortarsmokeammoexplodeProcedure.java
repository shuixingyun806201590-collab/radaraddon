package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

public class MortarsmokeammoexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		double particleRadius = 0;
		double particleAmount = 0;
		double phi = 0;
		double P = 0;
		double R = 0;
		double dx = 0;
		double dy = 0;
		double dz = 0;
		double theta = 0;
		double dis = 0;
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:smokeexplode")), SoundSource.NEUTRAL, 8, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:smokeexplode")), SoundSource.NEUTRAL, 8, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
			}
		}
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound")), SoundSource.NEUTRAL, 32,
						(float) Mth.nextDouble(RandomSource.create(), 0.7, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound")), SoundSource.NEUTRAL, 32, (float) Mth.nextDouble(RandomSource.create(), 0.7, 1), false);
			}
		}
		int horizontalRadiusHemiTop = (int) 5 - 1;
		int verticalRadiusHemiTop = (int) 5;
		int yIterationsHemiTop = verticalRadiusHemiTop;
		for (int i = 0; i < yIterationsHemiTop; i++) {
			if (i == verticalRadiusHemiTop) {
				continue;
			}
			for (int xi = -horizontalRadiusHemiTop; xi <= horizontalRadiusHemiTop; xi++) {
				for (int zi = -horizontalRadiusHemiTop; zi <= horizontalRadiusHemiTop; zi++) {
					double distanceSq = (xi * xi) / (double) (horizontalRadiusHemiTop * horizontalRadiusHemiTop) + (i * i) / (double) (verticalRadiusHemiTop * verticalRadiusHemiTop)
							+ (zi * zi) / (double) (horizontalRadiusHemiTop * horizontalRadiusHemiTop);
					if (distanceSq <= 1.0) {
						for (int index0 = 0; index0 < 20; index0++) {
							R = Mth.nextInt(RandomSource.create(), 2, 5);
							phi = Mth.nextDouble(RandomSource.create(), 0, 6.28);
							theta = Mth.nextDouble(RandomSource.create(), 0, 3.14);
							dx = R * Math.sin(theta) * Math.cos(phi);
							dy = R * Math.sin(theta) * Math.sin(phi);
							dz = R * Math.cos(theta);
							dis = Math.sqrt(Math.pow(dx, 2) + Math.pow(dy, 2) + Math.pow(dz, 2));
							P = 1 - Math.pow(R / 5, 2);
						}
						if (world instanceof ServerLevel _level)
							_level.getServer().getCommands().performPrefixedCommand(
									new CommandSourceStack(CommandSource.NULL, new Vec3((x + xi + Mth.nextInt(RandomSource.create(), -1, 1)), (y + i + Mth.nextInt(RandomSource.create(), -1, 1)), (z + zi + Mth.nextInt(RandomSource.create(), -1, 1))),
											Vec2.ZERO, _level, 4, "", Component.literal(""), _level.getServer(), null).withSuppressedOutput(),
									("particle radaraddon:newsmoke_1 ~ ~ ~ " + (dx / dis) * 5 + " " + (dy / dis) * 5 + " " + (dz / dis) * 5 + " 0.25 0 force"));
						if (world instanceof ServerLevel _level)
							_level.getServer().getCommands().performPrefixedCommand(
									new CommandSourceStack(CommandSource.NULL, new Vec3((x + xi + Mth.nextInt(RandomSource.create(), -1, 1)), (y + i + Mth.nextInt(RandomSource.create(), -1, 1)), (z + zi + Mth.nextInt(RandomSource.create(), -1, 1))),
											Vec2.ZERO, _level, 4, "", Component.literal(""), _level.getServer(), null).withSuppressedOutput(),
									("particle radaraddon:newsmoke_6 ~ ~ ~ " + (dx / dis) * 5 + " " + (dy / dis) * 5 + " " + (dz / dis) * 5 + " 0.25 0 force"));
					}
				}
			}
		}
		Smokeshrapnel1Procedure.execute(world, x, y, z);
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}
}
