package com.yourname.radaraddon.transition;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignBases;
import com.yourname.radaraddon.industry.IndustryDim;
import com.yourname.radaraddon.transition.rail.RailCarriageEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * CVBG-RAIL-1 §3.9: turn a rail carriage back into a VS ship where it stands - a click on its slide rail, Create or
 * another mod asking for a disassembly, /kill, falling out of the world; step ③ adds the rail end and derailing. The
 * steps, checks and rollback are {@link TransitionSteps#release}'s; the game side is {@link ReleasePortImpl}. KILL /
 * DISASSEMBLE while settling are deferred by the entity until it is on the rail (§3.9-1). Server main thread; top-level
 * class.
 */
public final class CarriageToShip {

	/** Why the carriage is released (logged; step ③ adds RAIL_END / DERAIL callers). */
	public enum Cause {
		CLICK,
		DISASSEMBLE,
		KILL,
		RAIL_END,
		DERAIL
	}

	private CarriageToShip() {}

	public static TransitionOutcome release(RailCarriageEntity e, Cause cause, @Nullable ServerPlayer player) {
		if (!(e.level() instanceof ServerLevel level) || e.released() || e.isRemoved() || e.railContraption() == null) {
			return TransitionOutcome.refused(ShipEligibility.Reason.CHECK_FAILED);
		}
		BlockPos at = BlockPos.containing(e.getX() + 0.5, e.getY() + 0.5, e.getZ() + 0.5);
		if (IndustryDim.is(level) || CampaignBases.at(level, at) != null) {
			return tell(player, TransitionOutcome.refused(ShipEligibility.Reason.FORBIDDEN_PLACE));
		}
		if (e.broken()) {
			RadarAddonMod.LOGGER.warn("[CVBG] rail carriage {} has an unreadable rail state; releasing it where it stands", e.getId());
		}
		ReleasePortImpl port = new ReleasePortImpl(level, e, cause);
		TransitionOutcome o = TransitionSteps.release(port);
		if (o.isOk()) {
			RadarAddonMod.LOGGER.info("[CVBG] rail carriage {} '{}' ({}) turned back into VS ship #{}", e.getId(), e.shipName(), cause,
					port.newShipId());
		} else if (o.status != TransitionOutcome.Status.REFUSED) {
			RadarAddonMod.LOGGER.error("[CVBG] rail carriage {} ({}): release did not complete: {}", e.getId(), cause, o);
		}
		return tell(player, o);
	}

	private static TransitionOutcome tell(@Nullable ServerPlayer p, TransitionOutcome o) {
		if (p != null) {
			p.displayClientMessage(o.isOk() ? Component.translatable("radaraddon.slide_rail.released").withStyle(ChatFormatting.GREEN)
					: Component.literal(o.message()).withStyle(ChatFormatting.RED), false);
		}
		return o;
	}
}
