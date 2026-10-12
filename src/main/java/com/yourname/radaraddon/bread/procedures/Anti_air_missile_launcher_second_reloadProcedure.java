package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.AaLauncherAmmo;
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

/**
 * Left/right AA wing reload: accepts IR and IR+radar rounds (max 2).
 */
public class Anti_air_missile_launcher_second_reloadProcedure {
	private static final int MAX_AMMO = 2;

	public static void execute(LevelAccessor world, double x, double y, double z, Entity entity) {
		if (entity == null) return;
		BlockPos pos = BlockPos.containing(x, y, z);
		ItemStack hand = entity instanceof LivingEntity liv ? liv.getMainHandItem() : ItemStack.EMPTY;
		int variant = AaLauncherAmmo.variantOf(hand);
		BlockEntity be = world.getBlockEntity(pos);
		int ammo = AaLauncherAmmo.ammoCount(be);

		if (variant > 0 && ammo < MAX_AMMO) {
			if (world instanceof Level level) {
				if (!level.isClientSide()) {
					level.playSound(null, pos, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.candle.place")), SoundSource.BLOCKS, 1, 1);
				} else {
					level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.candle.place")), SoundSource.BLOCKS, 1, 1, false);
				}
			}
			if (!world.isClientSide() && be != null) {
				AaLauncherAmmo.pushLoad(be, variant);
				BlockState bs = world.getBlockState(pos);
				if (world instanceof Level level) level.sendBlockUpdated(pos, bs, bs, 3);
			}
			String name = variant == 1 ? "红外防空导弹" : "高速防空导弹";
			if (entity instanceof Player player && !player.level().isClientSide()) {
				player.displayClientMessage(Component.literal("已装填" + name + AaLauncherAmmo.ammoCount(world.getBlockEntity(pos)) + "发"), true);
			}
			if (!AntiairmissilelauncherreloadProcedure.isCreative(entity) && entity instanceof Player player) {
				ItemStack remove = new ItemStack(hand.getItem());
				player.getInventory().clearOrCountMatchingItems(p -> remove.getItem() == p.getItem(), 1, player.inventoryMenu.getCraftSlots());
			}
		}
		ammo = AaLauncherAmmo.ammoCount(world.getBlockEntity(pos));
		if (ammo == MAX_AMMO && entity instanceof Player player && !player.level().isClientSide()) {
			player.displayClientMessage(Component.literal("装填完成"), true);
		}
		if (hand.isEmpty() && ammo != 0 && entity instanceof Player player && !player.level().isClientSide()) {
			player.displayClientMessage(Component.literal("已装填防空导弹" + ammo + "发"), true);
		}
		if (hand.getItem() == MianbaosModernwarfareModItems.CHENNELCHANGER.get()) {
			AntiairmissilelauncherreloadProcedure.applyChannel(world, pos, x, y, z, entity, hand);
		}
	}
}
