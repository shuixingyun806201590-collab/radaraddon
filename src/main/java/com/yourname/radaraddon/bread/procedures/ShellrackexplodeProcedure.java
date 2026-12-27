package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.director.NativeBreaks;

import java.util.Comparator;
import java.util.List;

/**
 * 面包小型高爆药架殉爆（{@code h_eshellrack} / {@code ShellrackexplodeProcedure}）原样移植。
 */
public class ShellrackexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		execute(world, x, y, z, 0L);
	}

	/** Keep the firing hull's identity with the original delayed callbacks, even after the hull is recycled. */
	public static void execute(LevelAccessor world, double x, double y, double z, long sourceShip) {
		if (world instanceof net.minecraft.world.level.Level level && level.isClientSide())
			return;
		double fromZ = 0;
		double angle = 0;
		double fromX = 0;
		double fromY = 0;
		McreatorTimedLoop.run(3, 100, () -> {
				if (world instanceof Level _level && !_level.isClientSide()) {
					// 只要原版爆炸外观；周围方块耐久由 MagazinePartialBlast 走 CBC 机炮那套
					com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 5, null);
					_level.explode(null, x, y, z, 5, Level.ExplosionInteraction.NONE);
				}
				if (world instanceof Level _level) {
					if (!_level.isClientSide()) {
						_level.playSound(null, BlockPos.containing(x, y, z),
								ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_explode")),
								SoundSource.NEUTRAL, 16, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
					} else {
						_level.playLocalSound(x, y, z,
								ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_explode")),
								SoundSource.NEUTRAL, 16, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
					}
				}
				if (world instanceof Level _level) {
					if (!_level.isClientSide()) {
						_level.playSound(null, BlockPos.containing(x, y, z),
								ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound3")),
								SoundSource.NEUTRAL, 32, (float) Mth.nextDouble(RandomSource.create(), 0.7, 1));
					} else {
						_level.playLocalSound(x, y, z,
								ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound3")),
								SoundSource.NEUTRAL, 32, (float) Mth.nextDouble(RandomSource.create(), 0.7, 1), false);
					}
				}
				
				Explosionshrapnel1Procedure.execute(world, x, y, z);
				ShellRackExplodeFx.blastSparks(world, x, y, z);
				if (world instanceof ServerLevel sl && NativeBreaks.accepting(sl))
					NativeBreaks.note(sl, "NATIVE_FX_CUE", sourceShip, x, y, z, "shellrack_blast", null);
				{
					final Vec3 _center = new Vec3(x + 0.5, y + 0.5, z + 0.5);
					List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(64), e -> true).stream()
							.sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
					for (Entity entityiterator : _entfound) {
						if (entityiterator instanceof Player || entityiterator instanceof ServerPlayer) {
							{
								boolean _setval = true;
								entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
									capability.camera_shake = _setval;
									capability.syncPlayerVariables(entityiterator);
								});
							}
							{
								double _setval = 60;
								entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
									capability.camera_shake_time = _setval;
									capability.syncPlayerVariables(entityiterator);
								});
							}
						}
					}
				}});
		McreatorTimedLoop.run(4, 75, () -> {
				if (world instanceof Level _level) {
					if (!_level.isClientSide()) {
						_level.playSound(null, BlockPos.containing(x, y, z),
								ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:shell_rack_explode")),
								SoundSource.NEUTRAL, 8, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
					} else {
						_level.playLocalSound(x, y, z,
								ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:shell_rack_explode")),
								SoundSource.NEUTRAL, 8, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
					}
				}});
		McreatorTimedLoop.run(150, 2, () -> {
				ShellRackExplodeFx.cookoff(world, x, y, z);
				if (world instanceof ServerLevel sl && NativeBreaks.accepting(sl))
					NativeBreaks.note(sl, "NATIVE_FX_CUE", sourceShip, x, y, z, "shellrack_flames", null);
			});
		MianbaosModernwarfareMod.queueServerWork(300, () -> ShellrackexplodeafterProcedure.execute(world, x, y, z));
	}

	private static void particle(LevelAccessor world, double x, double y, double z, String cmd) {
		ShellRackExplodeFx.particle(world, x, y, z, cmd);
	}
}
