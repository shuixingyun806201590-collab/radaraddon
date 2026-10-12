package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.bread.block.FlamelauncherBlock;
import com.yourname.radaraddon.bread.block.FlamelauncherbarrelBlock;
import com.yourname.radaraddon.bread.entity.FireballtansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeInteract;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * 面包火焰喷射器：炮口前连续炮管自动识别；CBC 火炮底座组装后跟俯仰开火。
 */
public final class FlameLauncherOps {

	public static final int MAX_BARRELS = 8;
	private static final float SPEED = 2.15F;
	private static final float INACCURACY = 2.5F;

	private FlameLauncherOps() {}

	public static boolean isLauncher(Block block) {
		if (block instanceof FlamelauncherBlock) {
			return true;
		}
		var id = ForgeRegistries.BLOCKS.getKey(block);
		return id != null && "flamelauncher".equals(id.getPath());
	}

	public static boolean isBarrel(Block block) {
		if (block instanceof FlamelauncherbarrelBlock) {
			return true;
		}
		var id = ForgeRegistries.BLOCKS.getKey(block);
		return id != null && "flamelauncherbarrel".equals(id.getPath());
	}

	public static Direction facing(BlockState state) {
		return MountableWeaponRack.facing(state);
	}

	/** 炮口方向连续同朝向炮管格数（不含本体）。 */
	public static int barrelCount(Level level, BlockPos origin, Direction facing) {
		int n = 0;
		BlockPos cur = origin;
		for (int i = 0; i < MAX_BARRELS; i++) {
			cur = cur.relative(facing);
			BlockState st = level.getBlockState(cur);
			if (!isBarrel(st.getBlock()) || facing(st) != facing) {
				break;
			}
			n++;
		}
		return n;
	}

	public static boolean fillMounted(Contraption contraption, Level level, BlockPos origin,
			BiFunction<Level, BlockPos, CompoundTag> nbtGetter) {
		BlockState start = level.getBlockState(origin);
		if (!isLauncher(start.getBlock())) {
			return false;
		}
		Direction facing = facing(start);
		List<BlockPos> world = new ArrayList<>(MAX_BARRELS + 1);
		world.add(origin);
		BlockPos cur = origin;
		for (int i = 0; i < MAX_BARRELS; i++) {
			cur = cur.relative(facing);
			BlockState st = level.getBlockState(cur);
			if (!isBarrel(st.getBlock()) || facing(st) != facing) {
				break;
			}
			world.add(cur);
		}
		contraption.getBlocks().clear();
		contraption.presentBlockEntities.clear();
		for (BlockPos worldPos : world) {
			BlockState state = level.getBlockState(worldPos);
			if (state.hasProperty(FlamelauncherbarrelBlock.OVERHEAT) && state.getValue(FlamelauncherbarrelBlock.OVERHEAT)) {
				state = state.setValue(FlamelauncherbarrelBlock.OVERHEAT, false);
			}
			CompoundTag nbt = nbtGetter.apply(level, worldPos);
			BlockPos local = worldPos.subtract(origin);
			contraption.getBlocks().put(local, new StructureBlockInfo(local, state, nbt));
			if (nbt != null) {
				BlockEntity be = BlockEntity.loadStatic(local, state, nbt);
				if (be != null) {
					be.setLevel(level);
					contraption.presentBlockEntities.put(local, be);
				}
			}
		}
		return !contraption.getBlocks().isEmpty();
	}

	public static AABB boundsOf(Contraption contraption) {
		AABB bb = new AABB(BlockPos.ZERO);
		for (BlockPos p : contraption.getBlocks().keySet()) {
			bb = bb.minmax(new AABB(p));
		}
		return bb;
	}

	public static boolean tryFireWorld(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel sl) || !level.hasNeighborSignal(pos)) {
			return false;
		}
		BlockState state = sl.getBlockState(pos);
		if (!isLauncher(state.getBlock())) {
			return false;
		}
		Direction facing = facing(state);
		int barrels = barrelCount(sl, pos, facing);
		if (barrels <= 0) {
			return false;
		}
		double along = barrels + 0.6;
		RackLaunchSpawn launch = RackVsLaunch.resolve(sl, pos.getX(), pos.getY(), pos.getZ(), along, 0.5, 0.01);
		spawnBurst(sl, launch, pos);
		return true;
	}

	public static void fireMounted(ServerLevel sl, PitchOrientedContraptionEntity poce, Contraption c) {
		if (sl == null || poce == null || c == null || c.getBlocks() == null) {
			return;
		}
		Direction facing = null;
		BlockPos launcherLocal = BlockPos.ZERO;
		int maxAlong = 0;
		int barrels = 0;
		for (var e : c.getBlocks().entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				continue;
			}
			BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
			if (isLauncher(info.state().getBlock())) {
				facing = facing(info.state());
				launcherLocal = local;
			}
			if (isBarrel(info.state().getBlock())) {
				barrels++;
				maxAlong = Math.max(maxAlong, Math.abs(local.getX()) + Math.abs(local.getY()) + Math.abs(local.getZ()));
			}
		}
		if (facing == null || barrels <= 0) {
			return;
		}
		BlockPos mountHint = CannonScopeInteract.mountFromPoce(poce);
		double along = maxAlong + 0.6;
		Vec3 localBase = Vec3.atCenterOf(launcherLocal);
		Vec3 localAlong = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ()).scale(along);
		Vec3 localTip = localBase.add(localAlong);
		Vec3 base = CannonScopeAttachments.ensureWorldCoords(sl, mountHint, poce.toGlobalVector(localBase, 0.0F));
		Vec3 tip = CannonScopeAttachments.ensureWorldCoords(sl, mountHint, poce.toGlobalVector(localTip, 0.0F));
		Vec3 look = tip.subtract(base);
		if (look.lengthSqr() < 1.0E-8) {
			look = localAlong;
		} else {
			look = look.normalize();
		}
		BlockPos tag = c.anchor != null ? c.anchor.offset(launcherLocal) : poce.blockPosition();
		spawnBurst(sl, new RackLaunchSpawn(tip.x, tip.y, tip.z, look.x, look.y, look.z), tag);
	}

	public static void paintWorldBarrels(Level level, BlockPos origin, Direction facing, boolean overheat) {
		if (level == null || origin == null || facing == null) {
			return;
		}
		BlockPos cur = origin;
		for (int i = 0; i < MAX_BARRELS; i++) {
			cur = cur.relative(facing);
			BlockState st = level.getBlockState(cur);
			if (!isBarrel(st.getBlock()) || facing(st) != facing) {
				break;
			}
			if (!st.hasProperty(FlamelauncherbarrelBlock.OVERHEAT)) {
				continue;
			}
			if (st.getValue(FlamelauncherbarrelBlock.OVERHEAT) == overheat) {
				continue;
			}
			level.setBlock(cur, st.setValue(FlamelauncherbarrelBlock.OVERHEAT, overheat), 2);
		}
	}

	public static void paintMounted(Contraption c, boolean overheat) {
		if (c == null || c.getBlocks() == null) {
			return;
		}
		for (var e : List.copyOf(c.getBlocks().entrySet())) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null || !isBarrel(info.state().getBlock())) {
				continue;
			}
			BlockState st = info.state();
			if (!st.hasProperty(FlamelauncherbarrelBlock.OVERHEAT)
					|| st.getValue(FlamelauncherbarrelBlock.OVERHEAT) == overheat) {
				continue;
			}
			c.getBlocks().put(e.getKey(), new StructureBlockInfo(
					info.pos(), st.setValue(FlamelauncherbarrelBlock.OVERHEAT, overheat), info.nbt()));
		}
	}

	public static void onMountedOverheatEvent(PitchOrientedContraptionEntity poce, boolean overheat) {
		if (poce == null) {
			return;
		}
		Contraption c = poce.getContraption();
		if (c instanceof MountedFlameLauncherContraption flame) {
			flame.applyClientOverheat(overheat);
		} else {
			paintMounted(c, overheat);
		}
	}

	private static void spawnBurst(ServerLevel sl, RackLaunchSpawn launch, BlockPos tagPos) {
		sl.sendParticles(ParticleTypes.FLAME, launch.x(), launch.y(), launch.z(), 2, 0.25, 0.25, 0.25, 0.1);
		float pitch = (float) Mth.nextDouble(sl.random, 0.7, 1.0);
		sl.playSound(null, BlockPos.containing(launch.x(), launch.y(), launch.z()),
				SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 10.0F, pitch);
		for (int i = 0; i < 2; i++) {
			AbstractArrow ball = new FireballtansheEntity(MianbaosModernwarfareModEntities.FIREBALLTANSHE.get(), sl);
			ball.setBaseDamage(5);
			ball.setKnockback(1);
			ball.setSilent(true);
			ball.setPierceLevel((byte) 0);
			ball.setSecondsOnFire(100);
			ball.setNoPhysics(false);
			ball.setPos(launch.x(), launch.y(), launch.z());
			ball.shoot(launch.dx(), launch.dy() + 0.01, launch.dz(), SPEED, INACCURACY);
			if (launch.dir().lengthSqr() > 1.0E-8) {
				AamDropSafe.setLaunchDir(ball, launch.dir());
			}
			RackVsLaunch.stampShipVelocityBeforeSpawn(ball, sl, tagPos);
			sl.addFreshEntity(ball);
		}
	}
}
