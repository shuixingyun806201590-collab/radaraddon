package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;

public class TargetpointerlockedwarningProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity entity) {
		if (entity == null)
			return;
		if (entity instanceof Player _player && !_player.level().isClientSide())
			_player.displayClientMessage(Component.literal("\u88AB\u76EE\u6807\u6307\u793A\u5668\u9501\u5B9A\uFF01\uFF01\uFF01"), true);
		entity.getPersistentData().putDouble("targetpointerlocked", (entity.getPersistentData().getDouble("targetpointerlocked") + 1));
		if (entity.getPersistentData().getDouble("targetpointerlocked") >= 40) {
			if (world instanceof Level _level) {
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y + entity.getEyeHeight(), z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:aps_on")), SoundSource.PLAYERS, 1, 1);
				} else {
					_level.playLocalSound(x, (y + entity.getEyeHeight()), z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:aps_on")), SoundSource.PLAYERS, 1, 1, false);
				}
			}
			entity.getPersistentData().putDouble("targetpointerlocked", 0);
		}
	}
}
