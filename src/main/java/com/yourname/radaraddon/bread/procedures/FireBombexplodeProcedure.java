package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.munitions.BreadSpreadFields;

import java.util.Comparator;
import java.util.List;

public class FireBombexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null || !(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(live))
			return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (com.yourname.radaraddon.BombDropSafe.blockDetonation(immediatesourceentity))
			{com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"drop_fuse",x,y,z);return;}
		if (world instanceof ServerLevel sl) {
			Vec3 snap = FireBombScorch.snapDown(sl, new Vec3(x, y, z),
					com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(immediatesourceentity));
			x = snap.x;
			y = snap.y;
			z = snap.z;
		}
		double scale = immediatesourceentity instanceof com.yourname.radaraddon.munitions.kg.KgFireBombtansheEntity kg ? kg.kind().effectScale() : 1.0;
        float power = (float) (6.0 * scale);
		boolean wet = immediatesourceentity.isInWater();
        if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity,new net.minecraft.world.phys.Vec3(x,y,z),power)) return;
		if (world instanceof Level level && !level.isClientSide()) {
			if (level instanceof ServerLevel sl) com.yourname.radaraddon.destruction.WeaponEntityBlast.apply(sl,immediatesourceentity,new net.minecraft.world.phys.Vec3(x,y,z),power);
		}
		// Napalm uses bread's flame/smoke animation, not the generic HE/Warium fireball.
        com.yourname.radaraddon.FcrStrikeTracker.notifyImpact(immediatesourceentity, new Vec3(x, y, z));
		BreadBoomSounds.heavyBomb(world, x, y, z);
		if (world instanceof Level level) {
			float pitch = (float) Mth.nextDouble(RandomSource.create(), 0.7, 1.0);
			if (!level.isClientSide()) {
				level.playSound(null, BlockPos.containing(x, y, z), MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND5.get(),
						SoundSource.NEUTRAL, 24.0F, pitch);
			} else {
				level.playLocalSound(x, y, z, MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND5.get(),
						SoundSource.NEUTRAL, 24.0F, pitch, false);
			}
		}
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, (float)(12.0 * scale), immediatesourceentity);
		if (world instanceof ServerLevel sl) {
			if (wet) {
				BreadSpreadFields.waterBurst(sl, x, y, z);
			} else {
				BreadSpreadFields.igniteSphere(sl, x, y, z, scale);
				BreadSpreadFields.startNapalm(sl, x, y, z, scale);
			}
		}
		final Vec3 _center = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
		List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(15 * scale), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
		for (Entity entityiterator : _entfound) {
			entityiterator.setSecondsOnFire(30);
			if (entityiterator instanceof Player || entityiterator instanceof ServerPlayer) {
				entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
					capability.camera_shake = true;
					capability.camera_shake_time = 100;
					capability.syncPlayerVariables(entityiterator);
				});
			}
		}
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}
}
