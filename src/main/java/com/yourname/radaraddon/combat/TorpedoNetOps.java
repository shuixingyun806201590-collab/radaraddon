package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.TorpedoNetBlock;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * CBCMS 鱼雷打到防护网：吞弹、不引爆、按发数扣 {@link TorpedoNetBlock#CAUGHT}。
 * 本体格及其下方两格都算拦到。不读 BE。
 */
public final class TorpedoNetOps {

	public static final int MAX_CATCHES = 5;
	/** 本体 + 下方这么多格。 */
	public static final int COVER_BELOW = 2;

	private TorpedoNetOps() {}

	public static boolean isNet(BlockState state) {
		return state != null && state.is(RadarAddonMod.TORPEDO_NET_BLOCK.get());
	}

	public static boolean isCbcmsTorpedo(Entity entity) {
		if (entity == null) {
			return false;
		}
		for (Class<?> type = entity.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
			String name = type.getName();
			if (!name.startsWith("com.cainiao1053.cbcmoreshells.")) {
				continue;
			}
			if (name.contains("TorpedoProjectile") || name.endsWith("AbstractCannonTorpedoProjectile")
					|| name.endsWith("AbstractTorpedoProjectile")) {
				return true;
			}
		}
		return false;
	}

	/** 命中格是网，或正上方最多 {@link #COVER_BELOW} 格是网。 */
	public static BlockPos netPosCovering(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		BlockPos cursor = pos;
		for (int i = 0; i <= COVER_BELOW; i++) {
			if (isNet(level.getBlockState(cursor))) {
				return cursor.immutable();
			}
			cursor = cursor.above();
		}
		return null;
	}

	/**
	 * {@code onClip}：线段先碰到网则拦截，避免引信在穿甲前起爆。
	 * 只步进方块，禁止 {@code Level.clip}（VS clipIncludeShips 会把鱼雷拖进船坞）。
	 */
	public static boolean tryCatchClip(Entity projectile, Vec3 start, Vec3 end) {
		if (projectile == null || start == null || end == null) {
			return false;
		}
		if (!isCbcmsTorpedo(projectile)) {
			return false;
		}
		Level level = projectile.level();
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		double dx = end.x - start.x;
		double dy = end.y - start.y;
		double dz = end.z - start.z;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		int steps = Math.max(1, Math.min(48, (int) Math.ceil(len * 2.0) + 1));
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps;
			BlockPos at = BlockPos.containing(start.x + dx * t, start.y + dy * t, start.z + dz * t);
			if (tryCatchAt(projectile, at)) {
				return true;
			}
		}
		return false;
	}

	public static boolean tryCatch(Entity projectile, BlockState state, BlockPos pos) {
		if (projectile == null || pos == null) {
			return false;
		}
		Level level = projectile.level();
		if (level == null) {
			return false;
		}
		BlockPos netPos = isNet(state) ? pos : netPosCovering(level, pos);
		if (netPos == null) {
			return false;
		}
		return tryCatchAt(projectile, netPos);
	}

	public static boolean tryCatchAt(Entity projectile, BlockPos pos) {
		if (projectile == null || pos == null) {
			return false;
		}
		if (projectile.isRemoved()) {
			return true;
		}
		if (!isCbcmsTorpedo(projectile)) {
			return false;
		}
		Level level = projectile.level();
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		BlockPos netPos = netPosCovering(level, pos);
		if (netPos == null) {
			return false;
		}
		BlockState netState = level.getBlockState(netPos);
		if (!level.isClientSide) {
			applyCatch(level, netPos, netState, projectile);
			projectile.discard();
		}
		return true;
	}

	private static void applyCatch(Level level, BlockPos pos, BlockState state, Entity projectile) {
		int caught = state.hasProperty(TorpedoNetBlock.CAUGHT) ? state.getValue(TorpedoNetBlock.CAUGHT) : 0;
		int next = caught + 1;
		level.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.9F, 0.8F + level.random.nextFloat() * 0.3F);
		if (level instanceof ServerLevel server) {
			Vec3 at = Vec3.atCenterOf(pos);
			server.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 12, 0.25, 0.25, 0.25, 0.12);
		}
		if (next >= MAX_CATCHES) {
			level.destroyBlock(pos, false, projectile);
			return;
		}
		level.setBlock(pos, state.setValue(TorpedoNetBlock.CAUGHT, next), Block.UPDATE_ALL);
	}
}
