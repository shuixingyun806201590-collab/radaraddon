package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 反导近炸：只做声/粒子/轻量空爆，禁止 BLOCK 爆炸与命令粒子刷屏（会在船上拖死 tick）。
 */
public class PortableantimissilemissiletansheexplodeProcedure {

	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null) return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 1.85f, immediatesourceentity);
		airburst(world, x, y, z);
		if (!immediatesourceentity.level().isClientSide()) {
			immediatesourceentity.discard();
		}
	}

	/** 空中近炸特效（命中威胁后由制导调用） */
	public static void airburst(LevelAccessor world, double x, double y, double z) {
		if (!(world instanceof ServerLevel sl)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(world, x, y, z,
				com.yourname.radaraddon.munitions.WeaponSpectacle.SMALL);

		var explodeSnd = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "missile_explode"));
		var farSnd = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "explode_far_sound3"));
		BlockPos bp = BlockPos.containing(x, y, z);
		if (explodeSnd != null) {
			sl.playSound(null, bp, explodeSnd, SoundSource.NEUTRAL, 10f,
					(float) Mth.nextDouble(RandomSource.create(), 0.85, 1.05));
		}
		if (farSnd != null) {
			sl.playSound(null, bp, farSnd, SoundSource.NEUTRAL, 18f,
					(float) Mth.nextDouble(RandomSource.create(), 0.75, 1.0));
		}

		// 绝不使用 BLOCK：船上拆方块 + VS 物理会直接卡死 tick
		sl.explode(null, x, y, z, 1.85f, Level.ExplosionInteraction.NONE);

		SimpleParticleType small = MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get();
		SimpleParticleType smoke = MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get();
		for (ServerPlayer player : sl.players()) {
			if (player.distanceToSqr(x, y, z) > 384 * 384) continue;
			sl.sendParticles(player, small, true, x, y, z, 12, 0.9, 1.1, 0.9, 0.12);
			sl.sendParticles(player, smoke, true, x, y, z, 10, 1.2, 1.0, 1.2, 0.04);
		}

		// 少量破片，避免原版半球命令粒子
		try {
			Explosionshrapnel2Procedure.execute(world, x, y, z);
		} catch (Throwable ignored) {}
	}
}
