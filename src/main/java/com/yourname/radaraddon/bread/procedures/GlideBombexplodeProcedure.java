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
			{com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"drop_fuse",x,y,z);return;}
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), 10)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 10.0F, immediatesourceentity);
        com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(world, immediatesourceentity, x, y, z, 10);
        if(world instanceof ServerLevel level)com.yourname.radaraddon.munitions.TaovHeBlast.splashNearbyShips(level,immediatesourceentity,new Vec3(x,y,z),10,null);

		BreadBoomSounds.heavyBomb(world, x, y, z);

		Explosionshrapnel1Procedure.execute(world, x, y, z);
		WaterexplosionblastworkProcedure.execute(world, x, y, z);
		{
			final Vec3 _local = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			final Vec3 _world = world instanceof Level _fxLvl ? com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(_fxLvl, new Vec3((x + 0.5), (y + 0.5), (z + 0.5))) : null;
			final Vec3 _center = _world != null ? _world : _local;
			final Vec3 _ray = world instanceof ServerLevel _fxSl ? com.yourname.radaraddon.destruction.LegacyBlastShield.center(_fxSl, immediatesourceentity, x, y, z) : null;
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(10.5), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				float s = 0f;
				if (_world != null && _ray != null && world instanceof ServerLevel _fxSeen) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(_fxSeen, _ray, entityiterator);
				if (s > 0f)
					entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), (float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(35, s));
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
