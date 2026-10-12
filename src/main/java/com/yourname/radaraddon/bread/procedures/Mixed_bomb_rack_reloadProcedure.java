package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.client.Minecraft;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;

import java.util.Map;

public class Mixed_bomb_rack_reloadProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity entity) {
		if (entity == null)
			return;
		BlockState block = world.getBlockState(BlockPos.containing(x, y, z));
		if ((entity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getItem() == MianbaosModernwarfareModItems.MEDIUM_BOMBITEM.get()) {
			if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.MEDIUM_BOMBITEM.get());
			} else if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.MEDIUM_BOMBITEM.get());
			} else if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_3.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.MEDIUM_BOMBITEM.get());
			}
		}
		if ((entity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getItem() == MianbaosModernwarfareModItems.JDAM_1.get()) {
			if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.JDAM_1.get());
			} else if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.JDAM_1.get());
			} else if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.JDAM_1.get());
			}
		}
		if ((entity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getItem() == MianbaosModernwarfareModItems.GLIDEBOMBITEM.get()) {
			if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.GLIDEBOMBITEM.get());
			} else if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.GLIDEBOMBITEM.get());
			} else if (block.getBlock() == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get()) {
				playReloadSound(world, x, y, z);
				setBlockKeepingProperties(world, BlockPos.containing(x, y, z), MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_3.get().defaultBlockState());
				consumeItem(entity, MianbaosModernwarfareModItems.GLIDEBOMBITEM.get());
			}
		}
	}

	private static void playReloadSound(LevelAccessor world, double x, double y, double z) {
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.candle.place")), SoundSource.BLOCKS, 1, 1);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.candle.place")), SoundSource.BLOCKS, 1, 1, false);
			}
		}
	}

	private static void setBlockKeepingProperties(LevelAccessor world, BlockPos pos, BlockState target) {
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

	private static void consumeItem(Entity entity, net.minecraft.world.item.Item item) {
		if (checkGamemode(entity))
			return;
		if (entity instanceof Player _player) {
			ItemStack toRemove = new ItemStack(item);
			_player.getInventory().clearOrCountMatchingItems(p -> toRemove.getItem() == p.getItem(), 1, _player.inventoryMenu.getCraftSlots());
		}
	}

	private static boolean checkGamemode(Entity entity) {
		if (entity instanceof ServerPlayer _serverPlayer) {
			return _serverPlayer.gameMode.getGameModeForPlayer() == GameType.CREATIVE;
		} else if (entity.level().isClientSide() && entity instanceof Player _player) {
			return Minecraft.getInstance().getConnection().getPlayerInfo(_player.getGameProfile().getId()) != null
					&& Minecraft.getInstance().getConnection().getPlayerInfo(_player.getGameProfile().getId()).getGameMode() == GameType.CREATIVE;
		}
		return false;
	}
}
