package com.yourname.radaraddon.bread.procedures;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import com.yourname.radaraddon.bread.entity.ShellrackexplodetansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

/**
 * 面包 2.5.0 药架殉爆粒子命令。顶层工具，不要写成 Procedure 内部类。
 */
public final class ShellRackExplodeFx {
	private static final String[] FLAMES = {
			"shellrackexplodepraticlered",
			"shellrackexplodepraticleorange",
			"shellrackexplodepraticleyellow",
			"shellrackexplodepraticleblack"
	};
	private static final String[] EMBERS = {
			"shellrackexplodepraticleredsmall",
			"shellrackexplodepraticleorangesmall",
			"shellrackexplodepraticleyellowsmall"
	};

	private ShellRackExplodeFx() {}

	static void cookoff(LevelAccessor world, double x, double y, double z) {
		if (world instanceof Level level) {
			AABB box = new AABB(x - 3, y, z - 3, x + 3, y + 10, z + 3);
			for (Entity entity : level.getEntities((Entity) null, box)) {
				if (entity instanceof LivingEntity living && living.isAlive())
					living.setSecondsOnFire(30);
			}
		}
		if (Math.random() < 0.2)
			launchFragment(world, x, y, z);
		spawnFlames(world, x, y, z);
	}

	static void blastSparks(LevelAccessor world, double x, double y, double z) {
		RandomSource rng = RandomSource.create();
		for (int i = 0; i < 15; i++) {
			particle(world,
					x + Mth.nextDouble(rng, -3, 3),
					y + Mth.nextInt(rng, 0, 2),
					z + Mth.nextDouble(rng, -3, 3),
					"particle radaraddon:spark_2 ~ ~ ~ "
							+ Mth.nextDouble(rng, -1, 1) + " "
							+ Mth.nextDouble(rng, 0.5, 2.5) + " "
							+ Mth.nextDouble(rng, -1, 1) + " 2 0 force");
		}
	}

	private static void launchFragment(LevelAccessor world, double x, double y, double z) {
		if (!(world instanceof ServerLevel level))
			return;
		RandomSource rng = RandomSource.create();
		double sx = x + Mth.nextDouble(rng, -2, 2);
		double sy = y + 1 + Mth.nextDouble(rng, -1, 2);
		double sz = z + Mth.nextDouble(rng, -2, 2);
		level.playSound(null, BlockPos.containing(sx, sy, sz),
				ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("item.firecharge.use")),
				SoundSource.NEUTRAL, 4f, (float) Mth.nextDouble(rng, 0.8, 1));
		ShellrackexplodetansheEntity frag = new ShellrackexplodetansheEntity(MianbaosModernwarfareModEntities.SHELLRACKEXPLODETANSHE.get(), level);
		frag.setBaseDamage(0);
		frag.setKnockback(1);
		frag.setSilent(true);
		frag.setPos(sx, sy, sz);
		frag.shoot(Mth.nextDouble(rng, -1, 1), Mth.nextDouble(rng, 0.5, 3), Mth.nextDouble(rng, -1, 1), (float) Mth.nextDouble(rng, 1.5, 2), 10f);
		level.addFreshEntity(frag);
	}

	static void spawnFlames(LevelAccessor world, double x, double y, double z) {
		RandomSource rng = RandomSource.create();
		for (String kind : FLAMES) {
			particle(world,
					x + Mth.nextInt(rng, -3, 3),
					y + Mth.nextInt(rng, -1, 2),
					z + Mth.nextInt(rng, -3, 3),
					"particle radaraddon:" + kind + " ~ ~ ~ "
							+ Mth.nextDouble(rng, -0.15, 0.15) + " "
							+ Mth.nextDouble(rng, 1.5, 2.25) + " "
							+ Mth.nextDouble(rng, -0.15, 0.15) + " 1 0 force");
		}
		particle(world,
				x + Mth.nextDouble(rng, -3, 3),
				y + Mth.nextInt(rng, 1, 2),
				z + Mth.nextDouble(rng, -3, 3),
				"particle radaraddon:shrapneltrailparticle_2 ~ ~ ~ "
						+ Mth.nextDouble(rng, -1, 1) + " "
						+ Mth.nextDouble(rng, 1, 2.5) + " "
						+ Mth.nextDouble(rng, -1, 1) + " 1 0 force");
	}

	static void spawnEmbers(LevelAccessor world, double x, double y, double z) {
		RandomSource rng = RandomSource.create();
		for (String kind : EMBERS) {
			particle(world,
					x + Mth.nextInt(rng, -4, 4),
					y + Mth.nextInt(rng, -1, 2),
					z + Mth.nextInt(rng, -4, 4),
					"particle radaraddon:" + kind + " ~ ~ ~ "
							+ Mth.nextDouble(rng, -0.15, 0.15) + " "
							+ Mth.nextDouble(rng, 0.25, 0.75) + " "
							+ Mth.nextDouble(rng, -0.15, 0.15) + " 1 0 force");
		}
		if (Math.random() < 0.25) {
			for (int i = 0; i < 2; i++) {
				particle(world,
						x + Mth.nextInt(rng, -1, 1),
						y + Mth.nextInt(rng, 1, 2),
						z + Mth.nextInt(rng, -1, 1),
						"particle radaraddon:shrapneltrailparticle_2 ~ ~ ~ "
								+ Mth.nextDouble(rng, -1, 1) + " "
								+ Mth.nextDouble(rng, 0.5, 2) + " "
								+ Mth.nextDouble(rng, -1, 1) + " 1 0 force");
			}
		}
	}

	static void spawnSmoke(LevelAccessor world, double x, double y, double z) {
		RandomSource rng = RandomSource.create();
		particle(world,
				x + Mth.nextInt(rng, -4, 4),
				y + Mth.nextInt(rng, -1, 2),
				z + Mth.nextInt(rng, -4, 4),
				"particle radaraddon:shellrackexplodepraticlegray ~ ~ ~ "
						+ Mth.nextDouble(rng, -0.15, 0.15) + " "
						+ Mth.nextDouble(rng, 0.25, 0.75) + " "
						+ Mth.nextDouble(rng, -0.15, 0.15) + " 1 0 force");
		particle(world,
				x + Mth.nextInt(rng, -4, 4),
				y + Mth.nextInt(rng, -1, 2),
				z + Mth.nextInt(rng, -4, 4),
				"particle radaraddon:shellrackexplodepraticleblacksmall ~ ~ ~ "
						+ Mth.nextDouble(rng, -0.15, 0.15) + " "
						+ Mth.nextDouble(rng, 0.25, 0.75) + " "
						+ Mth.nextDouble(rng, -0.15, 0.15) + " 1 0 force");
	}

	static void particle(LevelAccessor world, double x, double y, double z, String cmd) {
		if (world instanceof ServerLevel level) {
			level.getServer().getCommands().performPrefixedCommand(
					new CommandSourceStack(CommandSource.NULL, new Vec3(x, y, z), Vec2.ZERO, level, 4, "",
							Component.literal(""), level.getServer(), null).withSuppressedOutput(),
					cmd);
		}
	}
}
