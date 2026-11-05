package com.yourname.radaraddon.mixin.vs;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Logs 11-01: 3252 VS errors "Collision box is too big! AABB[-2.5217031625E7, …, -1654…] -> [6484…, …, 1.2290056625E7]
 * returning empty list", one per 100 ticks per seated player. Vanilla {@code Player.aiStep} builds its touch box as
 * {@code getBoundingBox().minmax(getVehicle().getBoundingBox()).inflate(1, 0, 1)}. A Create seat on a VS ship stays in
 * the shipyard (~±2.6e7) while VS keeps the seated player in world coordinates, so the union spans the whole map and VS
 * returns nothing (no item/XP pickup while seated, log spam).
 * <p>
 * Only when that box is absurd (wider than any real seat + player), use the box vanilla uses for an unseated player.
 * Uses only MC types; no radaraddon reference.
 */
@Mixin(value = Player.class, priority = 1200)
public abstract class MixinPlayerShipSeatTouchBox {

	/** No real touch box is this wide; a shipyard/world union is ~2.5e7. */
	@Unique
	private static final double RADAR_MAX_TOUCH_SPAN = 4096.0;

	@ModifyArg(method = "m_8107_",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/world/level/Level;m_45933_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;",
					remap = false),
			index = 1, remap = false, require = 0)
	private AABB radaraddon$worldTouchBox(AABB box) {
		return radaraddon$sane(box);
	}

	@ModifyArg(method = "aiStep",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;",
					remap = false),
			index = 1, remap = false, require = 0)
	private AABB radaraddon$worldTouchBoxDev(AABB box) {
		return radaraddon$sane(box);
	}

	@Unique
	private AABB radaraddon$sane(AABB box) {
		if (box == null || (box.getXsize() <= RADAR_MAX_TOUCH_SPAN && box.getZsize() <= RADAR_MAX_TOUCH_SPAN)) {
			return box;
		}
		return ((Player) (Object) this).getBoundingBox().inflate(1.0, 0.5, 1.0);
	}
}
