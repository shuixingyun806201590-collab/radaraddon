package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.munitions.BreadSpreadFields;

public class GasBombexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null) {
			return;
		}
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) {
			return;
		}
		if (com.yourname.radaraddon.BombDropSafe.blockDetonation(immediatesourceentity)) {
			com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"drop_fuse",x,y,z);
			return;
		}
        if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity,new net.minecraft.world.phys.Vec3(x,y,z),5)) return;
		if (world instanceof Level level && !level.isClientSide()) {
			if (level instanceof ServerLevel sl) com.yourname.radaraddon.destruction.WeaponEntityBlast.apply(sl,immediatesourceentity,new net.minecraft.world.phys.Vec3(x,y,z),5.0F);
		}
		play(world, x, y, z, MianbaosModernwarfareModSounds.SMOKEEXPLODE.get(), 8.0F, 0.8, 1.0);
		play(world, x, y, z, MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND.get(), 16.0F, 0.7, 1.0);
		if (world instanceof ServerLevel sl) {
			BreadSpreadFields.gasBurst(sl, x, y, z);
			BreadSpreadFields.startGas(sl, x, y, z);
		}
		if (!immediatesourceentity.level().isClientSide()) {
			immediatesourceentity.discard();
		}
	}

	private static void play(LevelAccessor world, double x, double y, double z,
			net.minecraft.sounds.SoundEvent snd, float vol, double pitch0, double pitch1) {
		if (!(world instanceof Level level) || snd == null) {
			return;
		}
		float pitch = (float) Mth.nextDouble(RandomSource.create(), pitch0, pitch1);
		if (!level.isClientSide()) {
			level.playSound(null, BlockPos.containing(x, y, z), snd, SoundSource.BLOCKS, vol, pitch);
		} else {
			level.playLocalSound(x, y, z, snd, SoundSource.BLOCKS, vol, pitch, false);
		}
	}
}
