package com.yourname.radaraddon.parachute;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * PC-6: the T-5 pack worn in the chest slot (user 11-14 "穿在胸甲栏") - is one worn, and pulling it: by hand
 * (ParachutePullPacket) or by the static line (StaticLineHooks). The hand-held right click stays ParachuteItem.use's own.
 * Server side; no client classes. Top-level class.
 */
public final class ParachutePacks {
	private ParachutePacks() {}

	/** A round pack (降落伞包) in the chest slot - a player's or an NPC's (PC-7). */
	public static boolean worn(LivingEntity p) {
		ItemStack s = p.getItemBySlot(EquipmentSlot.CHEST);
		return s.getItem() instanceof ParachuteItem item && item.kind() == ParachuteEntity.ROUND;
	}

	/**
	 * Server: open the worn pack - only if it is worn, the jumper is free to open (ParachuteItem.canDeploy: in the air,
	 * not riding, not in water, not flying) and the pack is not cooling down; else nothing at all. The pack loses one use
	 * and cools down as a hand-held one does. {@code auto} (the static line) while sneak is held: the canopy will not cut
	 * away until sneak has been let go once (Fable r1 #8). Returns the canopy, or null.
	 */
	@Nullable
	public static ParachuteEntity pull(ServerPlayer player, boolean auto) {
		if (EjectionReserve.ready(player)) return null;
		ItemStack stack = player.getItemBySlot(EquipmentSlot.CHEST);
		if (!(stack.getItem() instanceof ParachuteItem item) || item.kind() != ParachuteEntity.ROUND) {
			return null;
		}
		if (!ParachuteItem.canDeploy(player) || player.getCooldowns().isOnCooldown(item)) {
			return null;
		}
		ParachuteEntity chute = ParachuteEntity.deploy(player.level(), player, item.getColor(stack), ParachuteEntity.ROUND);
		if (auto && player.isShiftKeyDown()) {
			chute.holdCutUntilReleased();
		}
		stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(EquipmentSlot.CHEST));
		player.getCooldowns().addCooldown(item, ParachuteItem.COOLDOWN);
		return chute;
	}
}
