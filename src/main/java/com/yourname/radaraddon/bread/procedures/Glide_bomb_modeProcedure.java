package com.yourname.radaraddon.bread.procedures;

public class Glide_bomb_modeProcedure {
	/** 与 JDAM-2 同一套坐标设置器 / 电钻；电钻提示走作者「重置/RESET」。 */
	public static void execute(net.minecraft.world.level.LevelAccessor world, double x, double y, double z,
			net.minecraft.world.entity.Entity entity) {
		boolean drill = entity instanceof net.minecraft.world.entity.LivingEntity liv
				&& liv.getMainHandItem().getItem() == com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems.DIANZUAN.get();
		Jdam2modeProcedure.execute(world, x, y, z, entity);
		if (drill && entity instanceof net.minecraft.world.entity.player.Player player && !player.level().isClientSide()) {
			player.displayClientMessage(net.minecraft.network.chat.Component.literal("\u91CD\u7F6E/RESET"), true);
		}
	}
}
