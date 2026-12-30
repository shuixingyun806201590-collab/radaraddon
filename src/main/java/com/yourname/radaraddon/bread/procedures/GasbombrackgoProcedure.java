package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import com.yourname.radaraddon.bread.entity.GasbombtansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

import java.util.Map;

public class GasbombrackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		BlockPos rackPos = BlockPos.containing(x, y, z);
		RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(world, x, y, z);
		if (world instanceof ServerLevel projectileLevel) {
			Projectile spawned = McreatorArrow.of(new GasbombtansheEntity(MianbaosModernwarfareModEntities.GASBOMBTANSHE.get(), projectileLevel), 20, 5);
			spawned.setPos(launch.x(), launch.y(), launch.z());
			RackVsLaunch.tagBombDrop(spawned, projectileLevel, rackPos, launch);
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), spawned)) return;
		}
		BlockPos bp = rackPos;
		BlockState bs = MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
		BlockState bso = world.getBlockState(bp);
		for (Map.Entry<Property<?>, Comparable<?>> entry : bso.getValues().entrySet()) {
			Property<?> property = bs.getBlock().getStateDefinition().getProperty(entry.getKey().getName());
			if (property != null && bs.getValue(property) != null) {
				try {
					bs = setCopied(bs, property, entry.getValue());
				} catch (Exception ignored) {
				}
			}
		}
		world.setBlock(bp, bs, 3);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static BlockState setCopied(BlockState bs, Property property, Comparable value) {
		return bs.setValue(property, value);
	}
}
