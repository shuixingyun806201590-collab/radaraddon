package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.block.AGMmissilemixedRACKBlock;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

public class AgmmissilemixedrackreloadProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity entity) {
		if (entity == null) {
			return;
		}
		BlockPos pos = BlockPos.containing(x, y, z);
		int cap = AGMmissilemixedRACKBlock.ammoCapAt(world, pos);
		ItemStack hand = entity instanceof LivingEntity liv ? liv.getMainHandItem() : ItemStack.EMPTY;
		double m1 = BlockPersistentNbt.getDouble(world, pos, "missile1ammo");
		double m2 = BlockPersistentNbt.getDouble(world, pos, "missile2ammo");
		if (hand.getItem() == MianbaosModernwarfareModItems.ANTITANKMISSILE_1.get() && m1 < cap && m2 == 0) {
			playLoad(world, pos);
			writeAmmo(world, pos, "missile1ammo", m1 + 1);
			tell(entity, "已装填普通导弹/LOAD :" + (int) (m1 + 1) + "发");
			consume(entity, MianbaosModernwarfareModItems.ANTITANKMISSILE_1.get());
		}
		m1 = BlockPersistentNbt.getDouble(world, pos, "missile1ammo");
		m2 = BlockPersistentNbt.getDouble(world, pos, "missile2ammo");
		if (m1 >= cap || m2 >= cap) {
			tell(entity, "装填完成/LOADED");
		}
		if (hand.getItem() == MianbaosModernwarfareModItems.ANTITANKMISSILE_2.get() && m2 < cap && m1 == 0) {
			playLoad(world, pos);
			writeAmmo(world, pos, "missile2ammo", m2 + 1);
			tell(entity, "已装填攻顶导弹/LOAD :" + (int) (m2 + 1) + "发");
			consume(entity, MianbaosModernwarfareModItems.ANTITANKMISSILE_2.get());
		}
	}

	private static void playLoad(LevelAccessor world, BlockPos pos) {
		if (world instanceof Level level) {
			if (!level.isClientSide()) {
				level.playSound(null, pos, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.candle.place")), SoundSource.BLOCKS, 1, 1);
			} else {
				level.playLocalSound(pos.getX(), pos.getY(), pos.getZ(),
						ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.candle.place")), SoundSource.BLOCKS, 1, 1, false);
			}
		}
	}

	private static void writeAmmo(LevelAccessor world, BlockPos pos, String key, double value) {
		if (world.isClientSide()) {
			return;
		}
		BlockEntity be = world.getBlockEntity(pos);
		BlockState bs = world.getBlockState(pos);
		if (be != null) {
			be.getPersistentData().putDouble(key, value);
		}
		if (world instanceof Level level) {
			level.sendBlockUpdated(pos, bs, bs, 3);
		}
	}

	private static void tell(Entity entity, String msg) {
		if (entity instanceof Player player && !player.level().isClientSide()) {
			player.displayClientMessage(Component.literal(msg), true);
		}
	}

	private static void consume(Entity entity, net.minecraft.world.item.Item item) {
		if (!(entity instanceof Player player) || McreatorGamemode.isCreative(entity)) {
			return;
		}
		ItemStack want = new ItemStack(item);
		player.getInventory().clearOrCountMatchingItems(p -> want.getItem() == p.getItem(), 1, player.inventoryMenu.getCraftSlots());
	}
}
