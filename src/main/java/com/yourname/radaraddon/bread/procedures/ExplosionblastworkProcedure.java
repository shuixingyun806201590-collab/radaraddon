package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

import java.util.List;
import java.util.Comparator;

public class ExplosionblastworkProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		if (world instanceof net.minecraft.world.level.Level level && level.isClientSide()) return;
		double fromZ = 0;
		double angle = 0;
		double fromX = 0;
		double fromY = 0;
		double particleRadius = 0;
		BlockState block2 = Blocks.AIR.defaultBlockState();
		boolean no_air = false;
		if (!world.getEntitiesOfClass(Player.class, AABB.ofSize(new Vec3(x, y, z), 150, 150, 150), e -> true).isEmpty() || !world.getEntitiesOfClass(ServerPlayer.class, AABB.ofSize(new Vec3(x, y, z), 150, 150, 150), e -> true).isEmpty()) {
			{
				final Vec3 _center = new Vec3(x, y, z);
				List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(150 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
				for (Entity entityiterator : _entfound) {
					if (entityiterator instanceof Player || entityiterator instanceof ServerPlayer) {
						{
							boolean _setval = true;
							entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
								capability.camera_shake = _setval;
								capability.syncPlayerVariables(entityiterator);
							});
						}
						{
							double _setval = 40;
							entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
								capability.camera_shake_time = _setval;
								capability.syncPlayerVariables(entityiterator);
							});
						}
					}
				}
			}
		}
		com.yourname.radaraddon.munitions.BlastDestroyPass.crater(world, x, y, z, 17, 13, true);
		while (particleRadius < 10 && !no_air) {
			block2 = (world.getBlockState(
					BlockPos.containing(x + 0 + Mth.nextInt(RandomSource.create(), -1, 1) * particleRadius, y + 0 + Mth.nextInt(RandomSource.create(), -1, 1) * particleRadius, z + 0 + Mth.nextInt(RandomSource.create(), -1, 1) * particleRadius)));
			if (!(block2.getBlock() == Blocks.AIR) && !(block2.getBlock() == Blocks.VOID_AIR) && !(block2.getBlock() == Blocks.CAVE_AIR)) {
				no_air = true;
				if (Math.random() < 0.5) {
					MianbaosModernwarfareMod.queueServerWork(350, () -> {
						McreatorTimedLoop.run(Mth.nextInt(RandomSource.create(), 35, 40), Mth.nextInt(RandomSource.create(), 18, 22), () -> {
								if (world.hasChunkAt(BlockPos.containing(x, y, z))) {
									if (world instanceof ServerLevel _level)
										_level.getServer().getCommands()
												.performPrefixedCommand(new CommandSourceStack(CommandSource.NULL,
														new Vec3((x + Mth.nextInt(RandomSource.create(), -5, 0)), (y + Mth.nextInt(RandomSource.create(), -5, 0)), (z + Mth.nextInt(RandomSource.create(), -5, 5))), Vec2.ZERO, _level, 4, "",
														Component.literal(""), _level.getServer(), null).withSuppressedOutput(), "particle radaraddon:scorchedstonesmokeparticle ~ ~ ~ -3 0.5 -3 0.25 0 force");
									if (world instanceof ServerLevel _level)
										_level.getServer().getCommands()
												.performPrefixedCommand(new CommandSourceStack(CommandSource.NULL,
														new Vec3((x + Mth.nextInt(RandomSource.create(), 0, 5)), (y + Mth.nextInt(RandomSource.create(), -5, 0)), (z + Mth.nextInt(RandomSource.create(), -5, 5))), Vec2.ZERO, _level, 4, "",
														Component.literal(""), _level.getServer(), null).withSuppressedOutput(), "particle radaraddon:scorchedstonesmokeparticle ~ ~ ~ -3 0.5 -3 0.25 0 force");
								}
								});
					});
				}
			}
			particleRadius = particleRadius + 1;
		}
	}
}
