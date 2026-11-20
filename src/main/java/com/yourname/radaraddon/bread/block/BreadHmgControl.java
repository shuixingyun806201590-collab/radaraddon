package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.turret.TurretSignals;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Server mount, aim and trigger. State lives on the block entity. */
public final class BreadHmgControl {
	private BreadHmgControl() {}

	public static void mount(ServerPlayer player, BlockPos pos) {
		if (!(player.level().getBlockEntity(pos) instanceof BreadHmgGun gun)) return;
		if (gun.operator() != null && !gun.operator().equals(player.getUUID()) && stillRiding(player.serverLevel(), gun)) {
			player.displayClientMessage(Component.literal("有人在用"), true);
			return;
		}
		Vec3 at = seatPoint(player.serverLevel(), pos);
		BreadHmgSeatEntity seat = new BreadHmgSeatEntity(MianbaosModernwarfareModEntities.BREAD_HMG_SEAT.get(), player.serverLevel());
		seat.setGun(pos);
		seat.setPos(at.x, at.y, at.z);
		player.serverLevel().addFreshEntity(seat);
		player.startRiding(seat, true);
		gun.setOperator(player.getUUID());
	}

	public static void tick(ServerLevel level, BlockPos pos, BreadHmgGun gun) {
		long now = level.getGameTime();
		ServerPlayer operator = operator(level, gun);
		if (gun.operator() != null && (operator == null || !ridingThis(operator, pos))) {
			gun.setOperator(null);
			gun.setTriggerUntil(Long.MIN_VALUE);
			operator = null;
		}
		if (operator != null) {
			Vec3 look = operator.getLookAngle();
			Vec3 built = BreadHmgAim.toBuilt(level, pos, look);
			double[] rel = BreadHmgRules.relAim(built.x, built.y, built.z, level.getBlockState(pos).getValue(BreadHmgBlock.FACING).toYRot());
			double[] clamped = BreadHmgRules.clampAim(rel[0], rel[1]);
			if (Math.abs(clamped[0] - gun.aimYaw()) > 0.1 || Math.abs(clamped[1] - gun.aimPitch()) > 0.1) {
				gun.setAim(clamped[0], clamped[1]);
				level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
			}
		}
		if (gun.reloadUntil() != Long.MIN_VALUE && gun.reloadUntil() <= now && operator != null) {
			int inGun = count(gun.items());
			int inPlayer = count(operator.getInventory());
			int take = BreadHmgRules.reloadTake(gun.belt(), inGun, inPlayer);
			remove(gun.items(), Math.min(take, inGun));
			remove(operator.getInventory(), take - Math.min(take, inGun));
			gun.setBelt(gun.belt() + take);
			gun.setReloadUntil(Long.MIN_VALUE);
			level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
		}
		boolean reloading = gun.reloadUntil() != Long.MIN_VALUE && gun.reloadUntil() > now;
		if (BreadHmgRules.mayFire(
				TurretSignals.powered(level, pos), now < gun.triggerUntil(), gun.belt(), reloading, gun.operator() != null)) {
			if (BreadHmgFire.fire(level, pos, level.getBlockState(pos), (net.minecraft.world.level.block.entity.BlockEntity) gun)) {
				if (gun.operator() != null) gun.setBelt(gun.belt() - 1);
				level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
			}
		}
	}

	public static void trigger(ServerPlayer player, BlockPos pos, boolean held) {
		if (!(player.level().getBlockEntity(pos) instanceof BreadHmgGun gun)) return;
		if (gun.operator() == null || !gun.operator().equals(player.getUUID()) || !ridingThis(player, pos)) return;
		gun.setTriggerUntil(held ? player.serverLevel().getGameTime() + BreadHmgRules.TRIGGER_HOLD_TICKS : Long.MIN_VALUE);
	}

	public static void reload(ServerPlayer player, BlockPos pos) {
		if (!(player.level().getBlockEntity(pos) instanceof BreadHmgGun gun)) return;
		if (gun.operator() == null || !gun.operator().equals(player.getUUID()) || !ridingThis(player, pos)) return;
		long now = player.serverLevel().getGameTime();
		if (gun.belt() < BreadHmgRules.BELT && (gun.reloadUntil() == Long.MIN_VALUE || gun.reloadUntil() <= now)) {
			gun.setReloadUntil(now + BreadHmgRules.RELOAD_TICKS);
			player.serverLevel().sendBlockUpdated(pos, player.serverLevel().getBlockState(pos), player.serverLevel().getBlockState(pos), 3);
		}
	}

	public static void aimAt(BlockPos pos, Vec3 worldDir) {}

	public static void trigger(BlockPos pos, boolean held) {}

	private static Vec3 seatPoint(ServerLevel level, BlockPos pos) {
		var facing = level.getBlockState(pos).getValue(BreadHmgBlock.FACING);
		Vec3 built = new Vec3(pos.getX() + 0.5 - facing.getStepX() * 0.9, pos.getY() + 0.1, pos.getZ() + 0.5 - facing.getStepZ() * 0.9);
		return BreadHmgAim.toWorld(level, pos, built);
	}

	private static boolean stillRiding(ServerLevel level, BreadHmgGun gun) {
		Player p = level.getPlayerByUUID(gun.operator());
		return p instanceof ServerPlayer sp && ridingThis(sp, ((net.minecraft.world.level.block.entity.BlockEntity) gun).getBlockPos());
	}

	private static boolean ridingThis(ServerPlayer player, BlockPos pos) {
		return player.getVehicle() instanceof BreadHmgSeatEntity seat && pos.equals(seat.gun());
	}

	private static ServerPlayer operator(ServerLevel level, BreadHmgGun gun) {
		if (gun.operator() == null) return null;
		Player p = level.getPlayerByUUID(gun.operator());
		return p instanceof ServerPlayer sp ? sp : null;
	}

	private static int count(Container c) {
		int n = 0;
		for (int i = 0; i < c.getContainerSize(); i++) if (BreadHmgFire.isAmmo(c.getItem(i))) n += c.getItem(i).getCount();
		return n;
	}

	private static void remove(Container c, int n) {
		for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
			ItemStack s = c.getItem(i);
			if (!BreadHmgFire.isAmmo(s)) continue;
			int take = Math.min(n, s.getCount());
			s.shrink(take);
			n -= take;
		}
	}
}
