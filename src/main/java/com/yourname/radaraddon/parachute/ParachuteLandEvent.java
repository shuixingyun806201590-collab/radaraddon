package com.yourname.radaraddon.parachute;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.Event;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * PC-7 (PL-021): a canopy's jump is over - its jumper touched down ({@link ParachuteEntity#LANDED}) or left it in the
 * air ({@link ParachuteEntity#CUT}: a player's cut-away, an NPC's dismount, its death). Server only, on the Forge bus,
 * for players and NPCs alike; not cancellable.
 * <p>
 * At most once a canopy, and not at all when the canopy and its jumper are unloaded with their chunk, killed by a
 * command or discarded: a listener waiting on it (the paratroopers' rally) must also time out or look at
 * {@code jumper.getVehicle()}. Never posted for a canopy that never had a rider. Top-level class.
 */
public class ParachuteLandEvent extends Event {
	/**
	 * The jumper if he is still in the level (a cut-away's jumper may be gone), else null. He may be dead: a hard landing
	 * that kills him posts his LivingDeathEvent first - check {@code isAlive()} (Fable code r1 #9).
	 */
	@Nullable
	public final LivingEntity jumper;
	@Nullable
	public final UUID jumperId;
	public final ParachuteEntity chute;
	/** {@link ParachuteEntity#LANDED} or {@link ParachuteEntity#CUT}. */
	public final byte outcome;
	/** The landing's hurt (ParachuteMath.landingDamage), 0 for a cut-away. */
	public final float damage;
	/** Where the canopy was (world). */
	public final Vec3 at;

	public ParachuteLandEvent(@Nullable LivingEntity jumper, @Nullable UUID jumperId, ParachuteEntity chute, byte outcome, float damage, Vec3 at) {
		this.jumper = jumper;
		this.jumperId = jumperId;
		this.chute = chute;
		this.outcome = outcome;
		this.damage = damage;
		this.at = at;
	}
}
