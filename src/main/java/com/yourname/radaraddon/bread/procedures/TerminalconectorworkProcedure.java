package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;

public class TerminalconectorworkProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity entity) {
		if (entity == null)
			return;
		var b = world.getBlockState(BlockPos.containing(x, y, z)).getBlock();
		if (b == MianbaosModernwarfareModBlocks.RACK.get() || b == MianbaosModernwarfareModBlocks.AGM_MISSILE_1RACK.get()
				|| b == MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK.get()
				|| b == MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK.get()
				|| b == MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK.get()
				|| b == MianbaosModernwarfareModBlocks.TV_GUIDED_MISSILE_RACK.get()
				|| b == MianbaosModernwarfareModBlocks.JDAM_2RACK.get()
				|| b == MianbaosModernwarfareModBlocks.GLIDEBOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.EARTHPENETRATORBOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_1.get()
				|| b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_2.get()
				|| b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_3.get()
				|| b == MianbaosModernwarfareModBlocks.CRUISEMISSILEBLOCK.get()
				|| b == MianbaosModernwarfareModBlocks.CRUISEMISSILERACK.get()
				|| b == MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILE.get()
				|| b == MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILERACK.get()
				|| b == MianbaosModernwarfareModBlocks.BOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.LASER_GUIDED_MISSILE_RACK.get()
				|| b == MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK.get()
				|| b == MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get()
				|| b == MianbaosModernwarfareModBlocks.JDAM_1RACK.get()
				|| b == MianbaosModernwarfareModBlocks.CLUSTER_BOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.CLOSE_MISSILE_1RACK.get()
				|| b == MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK.get()
				|| b == MianbaosModernwarfareModBlocks.CLOSE_MISSILE_3RACK.get()
				|| b == MianbaosModernwarfareModBlocks.FAR_MISSILE_1RACK.get()
				|| b == MianbaosModernwarfareModBlocks.FAR_MISSILE_2RACK.get()
				|| b == MianbaosModernwarfareModBlocks.ARM_MISSILE_RACK.get()
				|| b == MianbaosModernwarfareModBlocks.HIGHRESISTANCEBOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.FIRE_BOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.GASBOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.GASBOMB.get()
				|| b == MianbaosModernwarfareModBlocks.AIRMINE_AP_RACK.get()
				|| b == MianbaosModernwarfareModBlocks.AIRMINE_AT_RACK.get()
				|| b == MianbaosModernwarfareModBlocks.AIRMINE_FIRE_RACK.get()
				|| b == MianbaosModernwarfareModBlocks.MEDIUM_BOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.NUCLEARBOMBRACK.get()
				|| b == MianbaosModernwarfareModBlocks.RACKCONTROLTERMINAL.get()
				|| b == MianbaosModernwarfareModBlocks.AG_MMISSILEMIXED_RACK.get()
				|| com.yourname.radaraddon.bread.cannon.RocketpodOps.isFamily(b)) {
			(entity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getOrCreateTag().putDouble("x\u5750\u6807", x);
			(entity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getOrCreateTag().putDouble("y\u5750\u6807", y);
			(entity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getOrCreateTag().putDouble("z\u5750\u6807", z);
			if (world instanceof Level _level) {
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.experience_orb.pickup")), SoundSource.PLAYERS, (float) 0.8, (float) 0.8);
				} else {
					_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.experience_orb.pickup")), SoundSource.PLAYERS, (float) 0.8, (float) 0.8, false);
				}
			}
			if (entity instanceof Player _player && !_player.level().isClientSide())
				_player.displayClientMessage(Component.literal("\u8BBE\u7F6E\u6210\u529F/SET"), true);
		}
	}
}
