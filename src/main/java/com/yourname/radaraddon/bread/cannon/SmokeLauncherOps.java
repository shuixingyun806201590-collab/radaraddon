package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.block.SmokeLauncherBlock;
import com.yourname.radaraddon.bread.block.SmokeLauncherKind;
import com.yourname.radaraddon.bread.block.entity.SmokeLauncherBlockEntity;
import com.yourname.radaraddon.bread.entity.SmokelauncherammogoEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.bread.item.DianzuanItem;
import com.yourname.radaraddon.bread.item.SmokelauncherammoItem;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretRegistry;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

public final class SmokeLauncherOps {

	public static final int FIRE_INTERVAL = 8;
	private static final float SPEED = 1.2F;
	private static final float INACCURACY = 8.0F;
	private static final double[] PITCH_BIAS = {0.35, 0.55, 0.80};

	private SmokeLauncherOps() {}

	public static boolean isLauncher(Block block) {
		return block instanceof SmokeLauncherBlock;
	}

	public static boolean isAmmo(Item item) {
		if (item == null) {
			return false;
		}
		if (item instanceof SmokelauncherammoItem) {
			return true;
		}
		var id = ForgeRegistries.ITEMS.getKey(item);
		return id != null && "smokelauncherammo".equals(id.getPath());
	}

	public static boolean isAmmo(ItemStack stack) {
		return stack != null && !stack.isEmpty() && isAmmo(stack.getItem());
	}

	public static boolean isDrill(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		if (stack.getItem() instanceof DianzuanItem) {
			return true;
		}
		var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
		return id != null && "dianzuan".equals(id.getPath());
	}

	public static boolean tryFireWorld(Level level, BlockPos pos) {
        return tryFire(level, pos, false);
    }

    public static boolean tryFireCommanded(Level level, BlockPos pos) { return tryFire(level, pos, true); }

    private static boolean tryFire(Level level, BlockPos pos, boolean commanded) {
		if (!(level instanceof ServerLevel sl)) {
			return false;
		}
        if (pos == null || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(sl)
                || !sl.hasChunkAt(pos)) return false;
		BlockState state = sl.getBlockState(pos);
		if (!(state.getBlock() instanceof SmokeLauncherBlock launcher)) {
			return false;
		}
		BlockEntity raw = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, pos);
		if (!(raw instanceof SmokeLauncherBlockEntity be)) {
			return false;
		}
		if ((!commanded && !sl.hasNeighborSignal(pos)) || be.getAmmo() < 1) {
			return false;
		}
		long now = sl.getGameTime();
		if (now - be.getLastFireTick() < FIRE_INTERVAL) {
			return false;
		}
		SmokeLauncherKind kind = launcher.kind();
		int pitch = state.hasProperty(SmokeLauncherBlock.PITCH) ? state.getValue(SmokeLauncherBlock.PITCH) : 0;
		double bias = PITCH_BIAS[Math.max(0, Math.min(PITCH_BIAS.length - 1, pitch))];
		RackLaunchSpawn launch = launchPose(sl,pos,state,kind.along(),bias);
		if (launch == null) return false;
		sl.playSound(null, launch.x(), launch.y(), launch.z(),
				MianbaosModernwarfareModSounds.SMOKELAUNCHER.get(),
				SoundSource.BLOCKS, 4.0F, 1.0F);
		sl.sendParticles(ParticleTypes.POOF, launch.x(), launch.y(), launch.z(), 4, 0.2, 0.2, 0.2, 0.02);
		AbstractArrow grenade = new SmokelauncherammogoEntity(MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO.get(), sl);
		grenade.setBaseDamage(kind.shase() ? 5 : 0);
		grenade.setKnockback(kind.shase() ? 1 : 0);
		grenade.setSilent(true);
		grenade.pickup = AbstractArrow.Pickup.DISALLOWED;
		grenade.setPos(launch.x(), launch.y(), launch.z());
		grenade.shoot(launch.dx(), launch.dy(), launch.dz(), SPEED, INACCURACY);
		if (launch.dir().lengthSqr() > 1.0E-8) {
			AamDropSafe.setLaunchDir(grenade, launch.dir());
		}
		BreadMissileVsSafety.rememberLaunchContextAt(grenade, pos);
		BreadMissileVsSafety.applyLaunchInertiaNow(grenade);
        if (!sl.addFreshEntity(grenade)) return false;
        be.setLastFireTick(now);
        be.setAmmo(be.getAmmo() - 1);
		sl.sendBlockUpdated(pos, state, state, 3);
		return true;
	}

	private static RackLaunchSpawn launchPose(ServerLevel level, BlockPos pos, BlockState state, double along, double bias) {
		if (!state.getValue(TurretRegistry.CARRIED)) {
			return RackVsLaunch.resolve(level,pos.getX(),pos.getY(),pos.getZ(),along,1,bias);
		}
		var ring = TurretFrames.ringAt(level,pos);
		if (ring == null || ring.part() == null) return null;
		Vec3 facing = Vec3.atLowerCornerOf(state.getValue(SmokeLauncherBlock.FACING).getNormal());
		Vec3 local = TurretFrames.point(level,pos,Vec3.atCenterOf(pos).add(0,.5,0).add(facing.scale(along)),1);
		Vec3 line = TurretFrames.direction(level,pos,facing.add(0,bias,0),1);
		Object ship = VsPhysics.shipAt(level,ring.getBlockPos());
		Vec3 origin = ship == null ? local : VsPhysics.pointToWorld(ship,local,false);
		Vec3 direction = ship == null ? line : VsPhysics.directionToWorld(ship,line,false);
		if (origin == null || direction == null || VsPhysics.inShipyard(level,origin)) return null;
		direction = direction.normalize();
		return new RackLaunchSpawn(origin.x,origin.y,origin.z,direction.x,direction.y,direction.z,ship == null ? null : local);
	}

	public static void cyclePitch(Level level, BlockPos pos, Player player) {
		if (level.isClientSide()) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (!state.hasProperty(SmokeLauncherBlock.PITCH)) {
			return;
		}
		int next = (state.getValue(SmokeLauncherBlock.PITCH) + 1) % 3;
		level.setBlock(pos, state.setValue(SmokeLauncherBlock.PITCH, next), 3);
		var ring = TurretFrames.ringAt(level,pos);
		if (ring != null) ring.refreshStandIn(pos,state.setValue(SmokeLauncherBlock.PITCH,next).setValue(TurretRegistry.CARRIED,false));
		level.playSound(null, pos, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON, SoundSource.BLOCKS, 1.0F, 1.0F);
		if (player != null) {
			player.displayClientMessage(Component.literal("高度 " + (next + 1) + "/3"), true);
		}
	}

	public static void tryUse(Level level, BlockPos pos, Player player) {
		if (level.isClientSide() || player == null) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		if (isDrill(held)) {
			cyclePitch(level, pos, player);
			return;
		}
		BlockEntity raw = level.getBlockEntity(pos);
		if (!(raw instanceof SmokeLauncherBlockEntity be)) {
			return;
		}
		if (held.isEmpty()) {
			player.displayClientMessage(Component.literal("已装填：" + be.getAmmo() + "/" + be.maxAmmo()), true);
			return;
		}
		if (!isAmmo(held)) {
			return;
		}
		if (be.getAmmo() >= be.maxAmmo()) {
			player.displayClientMessage(Component.literal("装填完成"), true);
			return;
		}
		be.setAmmo(be.getAmmo() + 1);
		if (!player.getAbilities().instabuild) {
			held.shrink(1);
		}
		level.playSound(null, pos, SoundEvents.CANDLE_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		player.displayClientMessage(Component.literal("已装填：" + be.getAmmo()), true);
		level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
	}
}
