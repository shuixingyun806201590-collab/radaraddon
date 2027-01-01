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

public class BombexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(immediatesourceentity, new Vec3(x,y,z))) {com.yourname.radaraddon.fleet.FleetBurstDiag.gate(immediatesourceentity,new Vec3(x,y,z),"munition_runtime");return;}
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) {com.yourname.radaraddon.fleet.FleetBurstDiag.gate(immediatesourceentity,new Vec3(x,y,z),"foreign");return;}
		if (immediatesourceentity.level().isClientSide())
			return;
		if (com.yourname.radaraddon.BombDropSafe.blockDetonation(immediatesourceentity)) {
			com.yourname.radaraddon.fleet.FleetBurstDiag.gate(immediatesourceentity,new Vec3(x,y,z),"drop_fuse");return;}
		if (com.yourname.radaraddon.BreadMissileVsSafety.isOwnShipBlast(immediatesourceentity, new Vec3(x, y, z))) {
			com.yourname.radaraddon.fleet.FleetBurstDiag.gate(immediatesourceentity,new Vec3(x,y,z),"own_ship_blast");return;}
		boolean heavy = immediatesourceentity instanceof com.yourname.radaraddon.bread.entity.BombtansheEntity;
		var fleet = com.yourname.radaraddon.fleet.FleetRound.of(immediatesourceentity);
		if(fleet!=null&&fleet!=com.yourname.radaraddon.fleet.FleetRound.KH58
				&&(fleet.airDefense()||fleet.antiRadiation()||fleet==com.yourname.radaraddon.fleet.FleetRound.KH38MT)){
			com.yourname.radaraddon.fleet.NavalWarhead.explode(immediatesourceentity,new Vec3(x,y,z),fleet.power);return;
		}
        float he = fleet != null ? fleet.power : heavy ? com.yourname.radaraddon.munitions.TaovHeBlast.bombHe(immediatesourceentity) : 20.0F;
        if (immediatesourceentity instanceof com.yourname.radaraddon.bread.entity.Kh101CruisemissileEntity)
            he = com.yourname.radaraddon.bread.entity.Kh101CruisemissileEntity.HE_POWER;
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), he)) {com.yourname.radaraddon.fleet.FleetBurstDiag.gate(immediatesourceentity,new Vec3(x,y,z),"terminal_refused");return;}
		com.yourname.radaraddon.fleet.FleetBurstDiag.detonated(immediatesourceentity, new Vec3(x, y, z), he);
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, he, immediatesourceentity);
		if (world instanceof Level _level && !_level.isClientSide())
			com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(world, immediatesourceentity, x, y, z, he);
		if (world instanceof ServerLevel sl) {
			com.yourname.radaraddon.munitions.TaovHeBlast.splashNearbyShips(
					sl, immediatesourceentity, new Vec3(x, y, z), he, null);
		}
		BreadBoomSounds.heavyBomb(world, x, y, z);
		Explosionshrapnel1Procedure.execute(world, x, y, z);
		{
			final Vec3 _local = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			final Vec3 _world = world instanceof Level _fxLvl ? com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(_fxLvl, new Vec3((x + 0.5), (y + 0.5), (z + 0.5))) : null;
			final Vec3 _center = _world != null ? _world : _local;
			final Vec3 _ray = world instanceof ServerLevel _fxSl ? com.yourname.radaraddon.destruction.LegacyBlastShield.center(_fxSl, immediatesourceentity, x, y, z) : null;
			double hurtR = com.yourname.radaraddon.munitions.TaovHeBlast.bombHurtRadius(he);
			float hurt = com.yourname.radaraddon.munitions.TaovHeBlast.bombHurt(he);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(hurtR), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				double damage = hurt * LegacyBlastFalloff.factor(Math.sqrt(entityiterator.getBoundingBox().distanceToSqr(_center)), hurtR);
				if (!(damage > 0)) continue;
				float s = 0f;
				if (_world != null && _ray != null && world instanceof ServerLevel _fxSeen) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(_fxSeen, _ray, entityiterator);
				if (s > 0f)
					entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), (float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(damage, s));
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
		if (!immediatesourceentity.level().isClientSide()) {
			if (immediatesourceentity.level() instanceof ServerLevel _sl) {
				com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(_sl, immediatesourceentity.getId());
			}
			immediatesourceentity.discard();
		}
	}
}
