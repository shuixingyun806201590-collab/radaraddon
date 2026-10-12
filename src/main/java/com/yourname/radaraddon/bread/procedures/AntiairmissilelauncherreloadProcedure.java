package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.AaLauncherAmmo;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Center / mixed / antitank AA launcher reload: accepts IR and IR+radar rounds (max 4).
 */
public class AntiairmissilelauncherreloadProcedure {
	private static final int MAX_AMMO = 4;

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
			if (!isCreative(entity) && entity instanceof Player player) {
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
			applyChannel(world, pos, x, y, z, entity, hand);
		}
	}

	static void applyChannel(LevelAccessor world, BlockPos pos, double x, double y, double z, Entity entity, ItemStack hand) {
		if (world instanceof Level level) {
			if (!level.isClientSide()) {
				level.playSound(null, pos, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.experience_orb.pickup")), SoundSource.BLOCKS, 1, 1);
			} else {
				level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.experience_orb.pickup")), SoundSource.BLOCKS, 1, 1, false);
			}
		}
		if (!world.isClientSide()) {
			BlockEntity be = world.getBlockEntity(pos);
			BlockState bs = world.getBlockState(pos);
			if (be != null) {
				be.getPersistentData().putBoolean("频道模式", true);
				be.getPersistentData().putString("频道", hand.getOrCreateTag().getString("频道"));
			}
			if (world instanceof Level level) level.sendBlockUpdated(pos, bs, bs, 3);
		}
		if (entity instanceof Player player && !player.level().isClientSide()) {
			BlockEntity be = world.getBlockEntity(pos);
			String ch = be != null ? be.getPersistentData().getString("频道") : "";
			player.displayClientMessage(Component.literal("频道名：" + ch), true);
		}
	}

	static boolean isCreative(Entity ent) {
		if (ent instanceof ServerPlayer sp) {
			return sp.gameMode.getGameModeForPlayer() == GameType.CREATIVE;
		}
		if (ent.level().isClientSide() && ent instanceof Player player) {
			return Minecraft.getInstance().getConnection() != null
					&& Minecraft.getInstance().getConnection().getPlayerInfo(player.getGameProfile().getId()) != null
					&& Minecraft.getInstance().getConnection().getPlayerInfo(player.getGameProfile().getId()).getGameMode() == GameType.CREATIVE;
		}
		return false;
	}
}
