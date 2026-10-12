package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

/**
 * 弹药架殉爆弹片的尾迹。靠近玩家时带一声熄火。
 */
public class Shellrack_explode_tanshe_trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (!world.getEntitiesOfClass(Player.class, new AABB(new Vec3(x, y, z), new Vec3(x, y, z)).inflate(5), e -> true).isEmpty()
				&& world instanceof Level level) {
			if (!level.isClientSide()) {
				level.playSound(null, x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.fire.extinguish")), SoundSource.NEUTRAL, 0.25f,
						(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
			} else {
				level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.fire.extinguish")), SoundSource.NEUTRAL, 0.25f,
						(float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
			}
		}
		world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.SHRAPNELTRAILPARTICLE_1.get(), immediatesourceentity.getX(), immediatesourceentity.getY(),
				immediatesourceentity.getZ(), 0, 0, 0);
	}
}
