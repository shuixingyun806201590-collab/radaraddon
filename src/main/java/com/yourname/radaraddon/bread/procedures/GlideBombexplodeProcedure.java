package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;

import java.util.List;
import java.util.Comparator;

public class GlideBombexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (com.yourname.radaraddon.BombDropSafe.blockDetonation(immediatesourceentity))
			return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 10.0F, immediatesourceentity);
		if (world instanceof Level _level && !_level.isClientSide()) {
			_level.explode(null, x, y, z, 10, Level.ExplosionInteraction.BLOCK);
			_level.explode(null, x, y, z, 12, Level.ExplosionInteraction.NONE);
		}
		if (world instanceof ServerLevel sl) {
			com.yourname.radaraddon.munitions.TaovHeBlast.splashNearbyShips(
					sl, immediatesourceentity, new Vec3(x, y, z), 10.0F, null);
		}
		BreadBoomSounds.heavyBomb(world, x, y, z);

		com.yourname.radaraddon.munitions.BlastDestroyPass.crater(world, x, y, z, 17, 13, true);
		Explosionshrapnel1Procedure.execute(world, x, y, z);
		WaterexplosionblastworkProcedure.execute(world, x, y, z);
		{
			final Vec3 _center = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(10.5), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), 35);
				if (entityiterator instanceof Player || entityiterator instanceof ServerPlayer) {
					entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
						capability.camera_shake = true;
						capability.syncPlayerVariables(entityiterator);
					});
					entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
						capability.camera_shake_time = 100;
						capability.syncPlayerVariables(entityiterator);
					});
				}
			}
		}
		if (!immediatesourceentity.level().isClientSide()) {
			if (immediatesourceentity.level() instanceof ServerLevel _sl) {
				com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(_sl, immediatesourceentity.getId());
			}
			immediatesourceentity.discard();
		}
	}
}
