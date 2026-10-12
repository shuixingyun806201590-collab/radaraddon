package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffectInstance;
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

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.entity.SmokelauncherammoentityEntity;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.bread.entity.MortargasammoexplodeentityEntity;
import com.yourname.radaraddon.bread.entity.Laserpoint4Entity;
import com.yourname.radaraddon.bread.entity.Laserpoint3Entity;

import java.util.List;
import java.util.Comparator;

public class MortargasexplodeentityworkProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity entity) {
		if (entity == null)
			return;
		double phi = 0;
		double P = 0;
		double R = 0;
		double dx = 0;
		double dy = 0;
		double dz = 0;
		double theta = 0;
		double dis = 0;
		if (entity instanceof MortargasammoexplodeentityEntity _datEntSetI)
			_datEntSetI.getEntityData().set(MortargasammoexplodeentityEntity.DATA_time, (int) ((entity instanceof MortargasammoexplodeentityEntity _datEntI ? _datEntI.getEntityData().get(MortargasammoexplodeentityEntity.DATA_time) : 0) + 1));
		if ((entity instanceof MortargasammoexplodeentityEntity _datEntI ? _datEntI.getEntityData().get(MortargasammoexplodeentityEntity.DATA_time) : 0) >= 100) {
			if (entity instanceof MortargasammoexplodeentityEntity _datEntSetI)
				_datEntSetI.getEntityData().set(MortargasammoexplodeentityEntity.DATA_time2, (int) ((entity instanceof MortargasammoexplodeentityEntity _datEntI ? _datEntI.getEntityData().get(MortargasammoexplodeentityEntity.DATA_time2) : 0) + 1));
			if (entity instanceof MortargasammoexplodeentityEntity _datEntSetI)
				_datEntSetI.getEntityData().set(MortargasammoexplodeentityEntity.DATA_time, 0);
			int horizontalRadiusSphere = (int) 4 - 1;
			int verticalRadiusSphere = (int) 4 - 1;
			int yIterationsSphere = verticalRadiusSphere;
			for (int i = -yIterationsSphere; i <= yIterationsSphere; i++) {
				for (int xi = -horizontalRadiusSphere; xi <= horizontalRadiusSphere; xi++) {
					for (int zi = -horizontalRadiusSphere; zi <= horizontalRadiusSphere; zi++) {
						double distanceSq = (xi * xi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere) + (i * i) / (double) (verticalRadiusSphere * verticalRadiusSphere)
								+ (zi * zi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere);
						if (distanceSq <= 1.0) {
							for (int index0 = 0; index0 < 20; index0++) {
								R = Mth.nextInt(RandomSource.create(), 2, 5);
								phi = Mth.nextDouble(RandomSource.create(), 0, 6.28);
								theta = Mth.nextDouble(RandomSource.create(), 0, 3.14);
								dx = R * Math.sin(theta) * Math.cos(phi);
								dy = R * Math.sin(theta) * Math.sin(phi);
								dz = R * Math.cos(theta);
								dis = Math.sqrt(Math.pow(dx, 2) + Math.pow(dy, 2) + Math.pow(dz, 2));
								P = 1 - Math.pow(R / 5, 2);
							}
							if (world instanceof ServerLevel _level)
								_level.getServer().getCommands().performPrefixedCommand(
										new CommandSourceStack(CommandSource.NULL,
												new Vec3((x + xi + Mth.nextInt(RandomSource.create(), -1, 1)), (y + i + Mth.nextInt(RandomSource.create(), -1, 1)), (z + zi + Mth.nextInt(RandomSource.create(), -1, 1))), Vec2.ZERO, _level, 4, "",
												Component.literal(""), _level.getServer(), null).withSuppressedOutput(),
										("particle radaraddon:gassmoke_1 ~ ~ ~ " + (dx / dis) * 10 + " " + (dy / dis) * 10 + " " + (dz / dis) * 10 + " 0.25 0 force"));
						}
					}
				}
			}
			if (world instanceof Level _level) {
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.fire.extinguish")), SoundSource.BLOCKS, 2, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
				} else {
					_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.fire.extinguish")), SoundSource.BLOCKS, 2, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
				}
			}
		}
		{
			final Vec3 _center = new Vec3(x, y, z);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(21 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (!((entityiterator instanceof LivingEntity _entGetArmor ? _entGetArmor.getItemBySlot(EquipmentSlot.HEAD) : ItemStack.EMPTY).getItem() == net.minecraft.world.item.Items.AIR) && !(entityiterator == entity)
						&& !(entityiterator instanceof Laserpoint3Entity) && !(entityiterator instanceof Laserpoint4Entity) && !(entityiterator instanceof MortargasammoexplodeentityEntity) && !(entityiterator instanceof SmokelauncherammoentityEntity)
						&& !(entityiterator instanceof Seat2Entity)) {
					if (!((entityiterator instanceof LivingEntity _entGetArmor ? _entGetArmor.getItemBySlot(EquipmentSlot.HEAD) : ItemStack.EMPTY).getItem() == net.minecraft.world.item.Items.AIR) && !(McreatorGamemode.isCreative(entityiterator)) && !(McreatorGamemode.isSpectator(entityiterator))) {
						if (entityiterator instanceof LivingEntity _entity && !_entity.level().isClientSide())
							_entity.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.GAS.get(), 20, 1, false, false));
					}
				}
			}
		}
		if ((entity instanceof MortargasammoexplodeentityEntity _datEntI ? _datEntI.getEntityData().get(MortargasammoexplodeentityEntity.DATA_time2) : 0) >= 4) {
			if (!entity.level().isClientSide())
				entity.discard();
		}
	}
}
