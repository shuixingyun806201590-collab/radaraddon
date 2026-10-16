package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.tags.BlockTags;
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
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.FirebombfiretansheEntity;

import java.util.List;
import java.util.Comparator;

public class FireBombexplodebyhitProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 12.0F, null);
		double explosion_radius = 0;
		double particleRadius = 0;
		double particleAmount = 0;
		if (Math.random() < 0.3) {
			com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(world, x, y, z,
					com.yourname.radaraddon.munitions.WeaponSpectacle.LARGE);
			BreadBoomSounds.heavyBomb(world, x, y, z);
			if (world instanceof Level _level && !_level.isClientSide())
				_level.explode(null, x, y, z, 12, Level.ExplosionInteraction.NONE);
			if (world instanceof ServerLevel _level) {
				com.yourname.radaraddon.munitions.BreadSpreadFields.igniteSphere(_level, x, y, z);
				com.yourname.radaraddon.munitions.BreadSpreadFields.startNapalm(_level, x, y, z);
				Entity entityToSpawn = MianbaosModernwarfareModEntities.FIRE_BOMBTANSHE.get().spawn(_level, BlockPos.containing(x, y, z), MobSpawnType.MOB_SUMMONED);
				if (entityToSpawn != null) {
					entityToSpawn.setYRot(world.getRandom().nextFloat() * 360F);
				}
			}
			{
				final Vec3 _local = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
				final Vec3 _world = world instanceof Level _fxLvl ? com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(_fxLvl, new Vec3((x + 0.5), (y + 0.5), (z + 0.5))) : null;
				final Vec3 _center = _world != null ? _world : _local;
				final com.yourname.radaraddon.destruction.LegacyBlastShield.BlockCenter _block = world instanceof ServerLevel _fxSl ? com.yourname.radaraddon.destruction.LegacyBlastShield.centerOfBlock(_fxSl, x, y, z) : null;
				final Vec3 _ray = _block == null ? null : _block.point();
				List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(35 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
				for (Entity entityiterator : _entfound) {
					float s = 0f;
					if (_world != null && _ray != null && world instanceof ServerLevel _fxSeen) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(_fxSeen, _ray, entityiterator, _block.ignore());
					if (s > 0f) {
						entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), (float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(30, s));
						entityiterator.setSecondsOnFire(30);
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
							double _setval = 100;
							entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
								capability.camera_shake_time = _setval;
								capability.syncPlayerVariables(entityiterator);
							});
						}
					}
				}
			}
		}
	}
}
