package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.particles.ParticleTypes;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

import java.util.List;
import java.util.Comparator;

public class CountermeasureTtrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double velocity = 0;
		double dis_x = 0;
		double dis_y = 0;
		double dis_z = 0;
		double dis = 0;
		Entity target = null;
		immediatesourceentity.setNoGravity(true);
		immediatesourceentity.setDeltaMovement(new Vec3((immediatesourceentity.getDeltaMovement().x()), (immediatesourceentity.getDeltaMovement().y() - 0.02), (immediatesourceentity.getDeltaMovement().z())));
		immediatesourceentity.getPersistentData().putDouble("jilu1", (immediatesourceentity.getPersistentData().getDouble("jilu1") + 1));
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.COUNTERMEASURE_TRAIL.get()), x, y, z, 0, 0, 0);
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.COUNTERMEASURETRAIL_1.get()), x, y, z, 0, 0, 0);
		world.addParticle(ParticleTypes.FLAME, x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_5.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
				(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
		{
			final Vec3 _center = new Vec3(x, y, z);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(11 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (Math.random() < 0.5 && !entityiterator.getType().is(TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("radaraddon:missile")))
						&& ((ForgeRegistries.ENTITY_TYPES.getKey(entityiterator.getType()).toString()).equals("tallyho:missile") || (ForgeRegistries.ENTITY_TYPES.getKey(entityiterator.getType()).toString()).equals("crusty_chunks:ir_missile")
								|| (ForgeRegistries.ENTITY_TYPES.getKey(entityiterator.getType()).toString()).equals("superbwarfare:javelin_missile")
								|| (ForgeRegistries.ENTITY_TYPES.getKey(entityiterator.getType()).toString()).equals("pointblank:javelin_rocket"))) {
					target = entityiterator;
					break;
				}
			}
		}
		if (!(target == null)) {
			velocity = Math.sqrt(Math.pow(target.getDeltaMovement().x(), 2) + Math.pow(target.getY(), 2) + Math.pow(target.getZ(), 2));
			dis_x = x - target.getX();
			dis_y = y - target.getY();
			dis_z = z - target.getZ();
			dis_x = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
			target.setDeltaMovement(new Vec3((velocity * (dis_x / dis)), (velocity * (dis_y / dis)), (velocity * (dis_z / dis))));
		}
		if (immediatesourceentity.getPersistentData().getDouble("jilu1") >= 200) {
			if (!immediatesourceentity.level().isClientSide())
				immediatesourceentity.discard();
		}
	}
}
