package com.yourname.radaraddon.compat.cc;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import dan200.computercraft.api.ForgeComputerCraftAPI;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.Nullable;

/**
 * 仅在 {@code computercraft} 已加载时由 {@link com.yourname.radaraddon.RadarAddonMod} 反射登记。
 */
public final class CcPeripherals {

	private CcPeripherals() {}

	public static void register() {
		ForgeComputerCraftAPI.registerPeripheralProvider(CcPeripherals::getPeripheral);
		RadarAddonMod.LOGGER.info("[radaraddon] CC Tweaked radar peripherals registered");
	}

	private static LazyOptional<IPeripheral> getPeripheral(Level level, BlockPos pos, net.minecraft.core.Direction side) {
		BlockEntity be = existingBe(level, pos);
		if (be instanceof HeliRotorBlockEntity rotor) {
			return LazyOptional.of(() -> new HeliRotorPeripheral(rotor));
		}
		try {
			LazyOptional<IPeripheral> turret = CcTurretOps.tryGet(level, pos, be);
			if (turret != null && turret.isPresent()) return turret;
		} catch (Throwable ignored) {
		}
		String type = typeOf(be);
		if (type == null) return LazyOptional.empty();
		WsoQuery q = WsoQuery.of(level, pos);
		if (q == null) return LazyOptional.empty();
		return LazyOptional.of(() -> new WsoPeripheral(q, type, pos));
	}

	@Nullable
	private static String typeOf(@Nullable BlockEntity be) {
		if (be instanceof SearchRadarBlockEntity) return "radaraddon_search";
		if (be instanceof TrackingRadarBlockEntity) return "radaraddon_tracking";
		if (be instanceof AirborneRadarBlockEntity) return "radaraddon_airborne";
		if (be instanceof AirborneFcrBlockEntity) return "radaraddon_fcr";
		if (be instanceof LaserTargetingPodBlockEntity) return "radaraddon_pod";
		if (be instanceof CoordinateDesignatorBlockEntity) return "radaraddon_designator";
		return null;
	}

	@Nullable
	private static BlockEntity existingBe(@Nullable Level level, @Nullable BlockPos pos) {
		if (level == null || pos == null || level.isClientSide()) return null;
		if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return null;
		LevelChunk chunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
		return chunk.getBlockEntities().get(pos);
	}
}
