package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.MediumBombtansheEntity;

import java.util.Map;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class MixedmediumbombrackfireProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		BlockPos rackPos = BlockPos.containing(x, y, z);
		// 航弹实体生成后由 WeaponFlightChunkSupport 挂临时票。
		RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(world, x, y, z);
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, rackPos, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.8);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.8, false);
			}
		}
		if (world instanceof ServerLevel projectileLevel) {
			Projectile _entityToSpawn = McreatorArrow.of(new MediumBombtansheEntity(MianbaosModernwarfareModEntities.MEDIUM_BOMBTANSHE.get(), projectileLevel), 20, 5);
			_entityToSpawn.setPos(launch.x(), launch.y(), launch.z());
			// 软抛离由 tagBombDrop 写速度/朝向，避�?shoot(0) 瞬清零像瞬生�?
			RackVsLaunch.tagBombDrop(_entityToSpawn, projectileLevel, rackPos, launch);
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
		}
		BlockState block = world.getBlockState(rackPos);
		if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_3.get()) {
			decrementBlock(world, rackPos, MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get().defaultBlockState());
		} else if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get()) {
			decrementBlock(world, rackPos, MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get().defaultBlockState());
		} else if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get()) {
			decrementBlock(world, rackPos, MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get().defaultBlockState());
		}
	}

	private static void decrementBlock(LevelAccessor world, BlockPos pos, BlockState target) {
		BlockState source = world.getBlockState(pos);
		for (Map.Entry<Property<?>, Comparable<?>> entry : source.getValues().entrySet()) {
			Property property = target.getBlock().getStateDefinition().getProperty(entry.getKey().getName());
			if (property != null && target.getValue(property) != null) {
				try {
					target = target.setValue(property, (Comparable) entry.getValue());
				} catch (Exception ignored) {
				}
			}
		}
		world.setBlock(pos, target, 3);
	}
}
