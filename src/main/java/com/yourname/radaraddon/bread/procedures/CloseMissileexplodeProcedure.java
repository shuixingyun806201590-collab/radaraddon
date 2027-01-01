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

public class CloseMissileexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (com.yourname.radaraddon.AamDropSafe.isDud(immediatesourceentity)
				|| com.yourname.radaraddon.AamDropSafe.inFreefall(immediatesourceentity))
			{com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,com.yourname.radaraddon.AamDropSafe.isDud(immediatesourceentity)?"dud":"freefall",x,y,z);return;}
		if (!com.yourname.radaraddon.munition.MissileDetonateGate.claim(immediatesourceentity))
			{com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"already_claimed",x,y,z);return;}
		CloseBurstProfile burst = CloseBurstProfile.of(immediatesourceentity.getPersistentData());
		if (world instanceof ServerLevel bioLevel
				&& com.yourname.radaraddon.ai.BvrBioBurst.tryBurst(immediatesourceentity, bioLevel, x, y, z)) {
			float blockPower = com.yourname.radaraddon.bread.cannon.AirRoundMount.blockPower(immediatesourceentity, burst.power);
			com.yourname.radaraddon.munitions.TaovHeBlast.strike(world, immediatesourceentity, x, y, z, blockPower, false);
			return;
		}
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), 4)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		com.yourname.radaraddon.munitions.TaovHeBlast.strike(world, immediatesourceentity, x, y, z,
				com.yourname.radaraddon.munitions.AirDefenseHit.blockPower(world, immediatesourceentity, x, y, z, com.yourname.radaraddon.bread.cannon.AirRoundMount.blockPower(immediatesourceentity, burst.power)), true);
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_explode")), SoundSource.NEUTRAL, 12,
						(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_explode")), SoundSource.NEUTRAL, 12, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
			}
		}
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound3")), SoundSource.NEUTRAL, 32,
						(float) Mth.nextDouble(RandomSource.create(), 0.7, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound3")), SoundSource.NEUTRAL, 32, (float) Mth.nextDouble(RandomSource.create(), 0.7, 1), false);
			}
		}
		
		Explosionshrapnel2Procedure.execute(world, x, y, z);
		{
			final Vec3 _local = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			final Vec3 _world = world instanceof Level _fxLvl ? com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(_fxLvl, new Vec3((x + 0.5), (y + 0.5), (z + 0.5))) : null;
			final Vec3 _center = _world != null ? _world : _local;
			final Vec3 _ray = world instanceof ServerLevel _fxSl ? com.yourname.radaraddon.destruction.LegacyBlastShield.center(_fxSl, immediatesourceentity, x, y, z) : null;
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(burst.radius), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				double damage = burst.damage;
				if (burst == CloseBurstProfile.PORTABLE) {
					damage = burst.damageAt(Math.sqrt(entityiterator.getBoundingBox().distanceToSqr(_center)));
					if (!(damage > 0)) continue;
				}
				float s = 0f;
				if (_world != null && _ray != null && world instanceof ServerLevel _fxSeen) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(_fxSeen, _ray, entityiterator);
				if (s > 0f) {
					com.yourname.radaraddon.deadlystrike.DsHurtReceipts.hurtWithSource(immediatesourceentity, entityiterator, new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), (float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(damage, s));
				}
				if (entityiterator instanceof Player || entityiterator instanceof ServerPlayer) {
					{
						boolean _setval = true;
						entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
							capability.camera_shake = _setval;
							capability.syncPlayerVariables(entityiterator);
						});
					}
					{
						double _setval = burst.shakeTicks;
						entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
							capability.camera_shake_time = _setval;
							capability.syncPlayerVariables(entityiterator);
						});
					}
				}
			}
		}
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}
}
