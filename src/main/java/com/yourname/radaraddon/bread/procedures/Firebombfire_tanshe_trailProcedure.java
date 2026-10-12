package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;

import java.util.List;

public class Firebombfire_tanshe_trailProcedure {
	private static final TagKey<Block> LOGS = BlockTags.LOGS;
	private static final TagKey<Block> DIRT = BlockTags.DIRT;
	private static final TagKey<Block> MINEABLE_PICKAXE = BlockTags.MINEABLE_WITH_PICKAXE;

	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		immediatesourceentity.getPersistentData().putDouble("shijian", (immediatesourceentity.getPersistentData().getDouble("shijian") + 1));
		double age = immediatesourceentity.getPersistentData().getDouble("shijian");
		if (age >= 100) {
			if (!immediatesourceentity.level().isClientSide())
				immediatesourceentity.discard();
			return;
		}
		ServerLevel sl = world instanceof ServerLevel s ? s : null;
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (FarCoordEntityGuard.isLethalWorldPos(x, y, z) || VS2ShipOps.looksLikeShipyardCoord(new Vec3(x, y, z))) {
			return;
		}
		RandomSource rng = sl.random;
		var large = MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get();
		long skip = BreadMissileVsSafety.launchShipId(immediatesourceentity);
		Vec3 now = new Vec3(x, y, z);
		Vec3 prev = new Vec3(immediatesourceentity.xo, immediatesourceentity.yo, immediatesourceentity.zo);
		if (((long) age & 1L) == 0L) {
			FireSpreadHandler.tryIgniteShipsAlong(sl, prev, now, skip, immediatesourceentity.getDeltaMovement());
			FireSpreadHandler.igniteAtWorld(sl, now, immediatesourceentity.getDeltaMovement(), skip);
		}
		if (large != null && ((long) age & 1L) == 0L) {
			sl.sendParticles(large, x, y, z, 2, 0.45, 0.25, 0.45, 0.08);
		}
		boolean scorchTick = ((long) age & 3L) == 0L;
		if (scorchTick) {
			int horizontalRadiusHemiTop = 3;
			int verticalRadiusHemiTop = 4;
			for (int i = -verticalRadiusHemiTop; i <= verticalRadiusHemiTop; i++) {
				for (int xi = -horizontalRadiusHemiTop; xi <= horizontalRadiusHemiTop; xi++) {
					for (int zi = -horizontalRadiusHemiTop; zi <= horizontalRadiusHemiTop; zi++) {
						double distanceSq = (xi * xi) / (double) (horizontalRadiusHemiTop * horizontalRadiusHemiTop)
								+ (i * i) / (double) (verticalRadiusHemiTop * verticalRadiusHemiTop)
								+ (zi * zi) / (double) (horizontalRadiusHemiTop * horizontalRadiusHemiTop);
						if (distanceSq > 1.0) continue;
						double px = x + xi;
						double py = y + i;
						double pz = z + zi;
						if (FarCoordEntityGuard.isLethalWorldPos(px, py, pz)) continue;
						BlockPos pos = BlockPos.containing(px, py, pz);
						ChunkAccess chunk = sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
						if (!(chunk instanceof LevelChunk)) continue;
						BlockState block = chunk.getBlockState(pos);
						if (block.is(LOGS)) {
							world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDWOOD.get().defaultBlockState(), 3);
						} else if (block.is(DIRT)) {
							float roll = rng.nextFloat();
							if (roll < 0.4f) {
								world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDLAND.get().defaultBlockState(), 3);
							} else if (roll < 0.8f) {
								world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDLAND_2.get().defaultBlockState(), 3);
							} else {
								world.setBlock(pos, Blocks.PACKED_MUD.defaultBlockState(), 3);
							}
						} else if (block.is(MINEABLE_PICKAXE)) {
							if (rng.nextFloat() < 0.3f) {
								world.setBlock(pos, Blocks.COAL_BLOCK.defaultBlockState(), 3);
							} else {
								world.setBlock(pos, MianbaosModernwarfareModBlocks.SCORCHEDSTONE.get().defaultBlockState(), 3);
							}
						} else if (block.getBlock() == Blocks.GRAVEL) {
							world.setBlock(pos, Blocks.MUD.defaultBlockState(), 3);
						} else if (block.getBlock() instanceof LiquidBlock || block.getFluidState().isSource()) {
							world.setBlock(pos, Blocks.LAVA.defaultBlockState(), 3);
						}
						if (block.isAir() && Blocks.FIRE.defaultBlockState().canSurvive(world, pos)) {
							world.setBlock(pos, Blocks.FIRE.defaultBlockState(), 3);
						}
					}
				}
			}
		}
		if (((long) age & 1L) == 0L) {
			final Vec3 _center = new Vec3(x, y, z);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(6.0), e -> true);
			for (Entity entityiterator : _entfound) {
				if (isCreativeOrSpectator(entityiterator)) {
					continue;
				}
				entityiterator.setSecondsOnFire(20);
			}
		}
	}

	private static boolean isCreativeOrSpectator(Entity entity) {
		if (entity instanceof ServerPlayer sp) {
			GameType mode = sp.gameMode.getGameModeForPlayer();
			return mode == GameType.CREATIVE || mode == GameType.SPECTATOR;
		}
		if (entity instanceof Player p && p.isCreative()) {
			return true;
		}
		return entity instanceof Player p && p.isSpectator();
	}
}
