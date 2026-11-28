package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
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
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;

import java.util.List;
import java.util.Comparator;

public class MediumBombexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (com.yourname.radaraddon.BombDropSafe.blockDetonation(immediatesourceentity))
			{com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"drop_fuse",x,y,z);return;}
		if (immediatesourceentity.getPersistentData().getBoolean("cluster_done"))
			return;
		boolean cluster = com.yourname.radaraddon.munitions.TaovHeBlast.isCluster(immediatesourceentity);
		if (cluster) {
			immediatesourceentity.getPersistentData().putBoolean("cluster_done", true);
		}
		float he = com.yourname.radaraddon.munitions.TaovHeBlast.bombHe(immediatesourceentity);
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), he)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, he, immediatesourceentity);
		double explosion_radius = 0;
		double particleRadius = 0;
		double particleAmount = 0;
		if (world instanceof Level _level && !_level.isClientSide())
			com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(world, immediatesourceentity, x, y, z, he);
		if (world instanceof ServerLevel sl) {
			com.yourname.radaraddon.munitions.TaovHeBlast.splashNearbyShips(
					sl, immediatesourceentity, new Vec3(x, y, z), he, null);
		}
		if (!com.yourname.radaraddon.munitions.TaovHeBlast.isJdam(immediatesourceentity))
			BreadBoomSounds.mediumOrJdam(world, x, y, z, false);

		Explosionshrapnel1Procedure.execute(world, x, y, z);
		if (cluster) {
			scatterClusterSubmunitions(world, x, y, z);
		}
		{
			final Vec3 _local = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			final Vec3 _world = world instanceof Level _fxLvl ? com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(_fxLvl, new Vec3((x + 0.5), (y + 0.5), (z + 0.5))) : null;
			final Vec3 _center = _world != null ? _world : _local;
			final Vec3 _ray = world instanceof ServerLevel _fxSl ? com.yourname.radaraddon.destruction.LegacyBlastShield.center(_fxSl, immediatesourceentity, x, y, z) : null;
			double hurtR = com.yourname.radaraddon.munitions.TaovHeBlast.bombHurtRadius(he);
			float hurt = com.yourname.radaraddon.munitions.TaovHeBlast.bombHurt(he);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(hurtR), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				float s = 0f;
				if (_world != null && _ray != null && world instanceof ServerLevel _fxSeen) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(_fxSeen, _ray, entityiterator);
				if (s > 0f)
					entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), (float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(hurt, s));
				if (entityiterator instanceof Player || entityiterator instanceof ServerPlayer) {
					{
						boolean _setval = true;
						entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
							capability.camera_shake = _setval;
							capability.syncPlayerVariables(entityiterator);
						});
					}
					{
						double _setval = 100;
						entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
							capability.camera_shake_time = _setval;
							capability.syncPlayerVariables(entityiterator);
						});
					}
				}
			}
		}
		com.yourname.radaraddon.bread.BreadShockRing.at(world, x, y, z, immediatesourceentity, false);
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}

	private static void scatterClusterSubmunitions(LevelAccessor world, double x, double y, double z) {
		com.yourname.radaraddon.munitions.ClusterSubOps.scatter(world, x, y, z);
	}
}
