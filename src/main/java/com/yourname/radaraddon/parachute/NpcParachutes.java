package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PC-7 (PL-021, the paratrooper NPCs): PC-6's static line for any living jumper - the server API the paratroopers' drop
 * run calls, and its NPCs' ticks. A player passed in goes to PC-6's own API (StaticLineHooks / ParachutePacks), untouched;
 * an NPC is hooked here, ticked at the end of his level's tick by the same rules (NpcJumpRules on StaticLineMath), armed
 * out of the door, opened after his free fall, and flown and landed by ParachuteEntity on the server.
 * <ul>
 * <li>{@link #hook} / {@link #unhook} / {@link #hooked} / {@link #armed} / {@link #pull} (open now) /
 * {@link #greenLight} (the jump lights round a cable green from the run itself, or-ed with redstone);</li>
 * <li>a hook coming off is not announced: poll {@link #hooked}; the end of a jump is {@link ParachuteLandEvent} (at most
 * once a canopy - also time out);</li>
 * <li>his jump phase is kept on the entity (Forge persistent data {@link #TAG}), so a save or an unloaded chunk does not
 * leave him to fall: read back he is hooked again, armed again, or opened at once (NpcJumpRules.resume).</li>
 * </ul>
 * Never loads a chunk; a jumper whose chunk is not ticking entities waits. Cleared when the server stops. Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID)
public final class NpcParachutes {
	private NpcParachutes() {}

	/** The jump phase on an NPC jumper's Forge persistent data: Phase, Dim, Cable, ExitY (armed). */
	public static final String TAG = "radaraddon_jump";

	private static final Map<UUID, StaticLineRef> HOOKED = new HashMap<>();
	private static final Map<UUID, StaticLineFall> ARMED = new HashMap<>();

	// ---- the API ------------------------------------------------------------------------------------------------------

	/**
	 * Hook {@code mob} onto {@code cable} (off any other first): a server-side, live, unridden jumper wearing the round pack,
	 * in the cable's level, the cable still there. False and nothing changed otherwise. A player: StaticLineHooks.hook.
	 */
	public static boolean hook(LivingEntity mob, StaticLineCableBlockEntity cable) {
		if (mob instanceof ServerPlayer p) {
			StaticLineHooks.hook(p, cable);
			return true;
		}
		if (mob instanceof Player || !(mob.level() instanceof ServerLevel level) || cable.getLevel() != level || cable.isRemoved()
				|| !mob.isAlive() || mob.isRemoved() || mob.isPassenger() || !ParachutePacks.worn(mob)
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		forget(level.getServer(), mob.getUUID());
		StaticLineRef ref = new StaticLineRef(level.dimension(), cable.getBlockPos(), level.getGameTime());
		HOOKED.put(mob.getUUID(), ref);
		cable.addHook(mob.getUUID(), mob.getId());
		save(mob, NpcJumpRules.PHASE_HOOKED, ref.dim, ref.cable, 0.0);
		return true;
	}

	/**
	 * PA-2 (user 11-17, plan A): hook {@code mob} at the jump door. CREW's carrier has just set him down on the sill,
	 * where the server cannot see the VS deck under him. Then CREW puts him one block out of the door, and tickHooked
	 * takes it from there: he leaves the aircraft (VS drag cleared, the aircraft's speed taken), arms once off the ship,
	 * and the static line opens the canopy.
	 * <p>
	 * Same conditions and effects as {@link #hook}, plus the deck he stood on: {@code sillLocal}, his feet on the sill in
	 * the cable's frame (ship-local when the cable is on a ship, world otherwise - tickHooked's frame). He counts as on
	 * the cable's ship this tick, and not airborne. Without that note his deck stays unknown, belowDeck is 0, the line
	 * never arms, and he comes off it 32 blocks down with no canopy.
	 * <p>
	 * False and nothing changed: whatever {@link #hook} refuses, a player (PC-6 keeps a player's own deck), or a
	 * sill point that is not finite.
	 */
	public static boolean hookAtDoor(LivingEntity mob, StaticLineCableBlockEntity cable, Vec3 sillLocal) {
		if (mob instanceof Player || sillLocal == null
				|| !Double.isFinite(sillLocal.x) || !Double.isFinite(sillLocal.y) || !Double.isFinite(sillLocal.z)
				|| !hook(mob, cable)) {
			return false;
		}
		StaticLineRef ref = HOOKED.get(mob.getUUID());
		ref.deck = sillLocal;
		ref.onShipAt = ((ServerLevel) mob.level()).getGameTime();
		ref.airborne = 0;
		return true;
	}

	/** Take {@code mob} off his cable (and his armed fall, and his saved phase). A player: StaticLineHooks.unhook. */
	public static void unhook(LivingEntity mob) {
		if (mob instanceof ServerPlayer p) {
			StaticLineHooks.unhook(p, null);
			return;
		}
		if (mob.level() instanceof ServerLevel level) {
			forget(level.getServer(), mob.getUUID());
			clearTag(mob);
		}
	}

	public static boolean hooked(LivingEntity mob) {
		return mob instanceof ServerPlayer p ? StaticLineHooks.of(p) != null : HOOKED.containsKey(mob.getUUID());
	}

	/** Out of the door with the pack armed, falling free. */
	public static boolean armed(LivingEntity mob) {
		return mob instanceof ServerPlayer p ? StaticLineHooks.armed(p) : ARMED.containsKey(mob.getUUID());
	}

	/**
	 * Open {@code mob}'s worn round pack now: worn, free to open (ParachuteItem.canDeploy), and seated under it - else
	 * nothing (the canopy taken back). The pack loses one use; an NPC has no cooldown. A player: ParachutePacks.pull.
	 */
	@Nullable
	public static ParachuteEntity pull(LivingEntity mob) {
		if (mob instanceof ServerPlayer p) {
			return ParachutePacks.pull(p, false);
		}
		if (mob instanceof Player || mob.level().isClientSide()) {
			return null;
		}
		ItemStack stack = mob.getItemBySlot(EquipmentSlot.CHEST);
		if (!(stack.getItem() instanceof ParachuteItem item) || item.kind() != ParachuteEntity.ROUND || !ParachuteItem.canDeploy(mob)) {
			return null;
		}
		ParachuteEntity chute = ParachuteEntity.deploy(mob.level(), mob, item.getColor(stack), ParachuteEntity.ROUND);
		if (mob.getVehicle() != chute) {
			// startRiding was refused (Fable PC-7 card r1 #4): no riderless canopy left behind
			chute.discard();
			return null;
		}
		stack.hurtAndBreak(1, mob, m -> m.broadcastBreakEvent(EquipmentSlot.CHEST));
		forget(mob.getServer(), mob.getUUID());          // off his cable too, if he was still hooked (Fable code r1 #4)
		clearTag(mob);
		return chute;
	}

	/**
	 * PC-7 (PL-021 R13): the drop run turns the jump lights round {@code cable} green ({@code go}: the ones
	 * StaticLineHooks.light finds now), or puts out exactly those it lit (loaded or not, Fable code r1 #2) - a second
	 * source or-ed with redstone (JumpLightAuto).
	 */
	public static void greenLight(ServerLevel level, BlockPos cable, boolean go) {
		JumpLightAuto.set(level, cable, go ? StaticLineHooks.lightsNear(level, cable) : java.util.List.of(), go);
	}

	/** Is NPC {@code id} hooked onto the cable at {@code pos} in {@code dim} (the cable keeps only hooks the server holds). */
	static boolean hookedTo(UUID id, ResourceKey<Level> dim, BlockPos pos) {
		StaticLineRef ref = HOOKED.get(id);
		return ref != null && ref.dim.equals(dim) && ref.cable.equals(pos);
	}

	/** The server stops: the tables, and the drop runs' lights (read again from redstone alone, Fable code r1 #1). */
	static void clear(@Nullable MinecraftServer server) {
		HOOKED.clear();
		ARMED.clear();
		JumpLightAuto.clear(server);
	}

	// ---- the ticks (the end of each level's tick, after its entities moved) -----------------------------------------

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level) || HOOKED.isEmpty() && ARMED.isEmpty()
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		for (UUID id : new ArrayList<>(HOOKED.keySet())) {
			StaticLineRef ref = HOOKED.get(id);
			if (ref == null || !ref.dim.equals(level.dimension())) {
				continue;
			}
			LivingEntity mob = living(level, id);
			if (mob == null) {
				forget(level.getServer(), id);              // gone without a leave event: drop him, his cable's hook too
				continue;
			}
			if (lineLostInAir(mob, ref, level)) {
				continue;                                   // armed: off the line, falling free
			}
			if (ticking(level, mob)) {
				deckAfterExit(mob, ref, level);
				tickHooked(mob, ref, level);
			}
		}
		for (UUID id : new ArrayList<>(ARMED.keySet())) {
			StaticLineFall f = ARMED.get(id);
			if (f == null || !f.dim.equals(level.dimension())) {
				continue;
			}
			LivingEntity mob = living(level, id);
			if (mob == null) {
				ARMED.remove(id);
				continue;
			}
			if (ticking(level, mob)) {
				tickFall(mob, f, level);
			}
		}
	}

	/** The NPC {@code id} alive in {@code level}, or null. */
	@Nullable
	private static LivingEntity living(ServerLevel level, UUID id) {
		return level.getEntity(id) instanceof LivingEntity l && !(l instanceof Player) && l.isAlive() && !l.isRemoved() ? l : null;
	}

	/** His chunk loaded and ticking entities (a frozen jumper waits: no airborne count, no fall). Never loads a chunk. */
	private static boolean ticking(ServerLevel level, LivingEntity mob) {
		BlockPos at = mob.blockPosition();
		return level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) != null && level.isPositionEntityTicking(at);
	}

	/**
	 * PA-2 dive (11-18), before tickHooked: once out of the aircraft, his deck's height in the cable's frame is raised so
	 * that tickHooked's belowDeck is NpcJumpRules.belowAfterExit - his fall in the world since he left counts too. An
	 * aircraft diving faster than he fell kept him over its sill in its own frame: the line never armed. Never lowers the
	 * deck; back on a deck (tickHooked clears exited) the exit height goes. Kept out of tickHooked (pinned by PA-2 P1).
	 */
	static void deckAfterExit(LivingEntity mob, StaticLineRef ref, ServerLevel level) {
		if (!ref.exited || mob.onGround()) {
			ref.exitY = Double.NaN;
			return;
		}
		if (Double.isNaN(ref.exitY)) {
			ref.exitY = mob.getY();
		}
		Object ship = ref.deck == null ? null : VsPhysics.shipAt(level, ref.cable);
		Vec3 feet = ship == null ? null : VsPhysics.pointToLocal(ship, mob.position(), false);
		if (feet == null) {
			return;                                      // no deck known, or not on a ship (one frame: nothing to add)
		}
		double inFrame = ref.deck.y - feet.y, below = NpcJumpRules.belowAfterExit(inFrame, ref.exitY, mob.getY());
		if (below > inFrame) {
			ref.deck = new Vec3(ref.deck.x, feet.y + below, ref.deck.z);
		}
	}

	/**
	 * PA-3 (CREW 11-18, TK-019 7c): his line lost in the air outside the aircraft - its cable gone (the aircraft deleted,
	 * the cable broken), the cable's ship gone, or the cable's chunk not there; the rule NpcJumpRules.armsOnLostLine. His
	 * pack is armed as at the door instead of him coming off the line with nothing to open (it opens after his free fall,
	 * StaticLineFall), as a jumper pulls his reserve. Otherwise (and frozen in an unticked chunk) nothing here: tickHooked
	 * lets him go or waits as before. Run before tickHooked, kept out of it (pinned by PA-2 P1). True: armed, off the line.
	 */
	static boolean lineLostInAir(LivingEntity mob, StaticLineRef ref, ServerLevel level) {
		if (mob.onGround() || mob.isPassenger() || !ticking(level, mob)) {
			return false;
		}
		boolean lost = level.getChunkSource().getChunkNow(ref.cable.getX() >> 4, ref.cable.getZ() >> 4) == null
				|| !(level.getBlockEntity(ref.cable) instanceof StaticLineCableBlockEntity)
				|| VsPhysics.shipAt(level, ref.cable) == null && VsPhysics.isShipyardBlock(level, ref.cable);
		if (!lost) {
			return false;
		}
		double below = ref.exited ? Double.POSITIVE_INFINITY : StaticLineHooks.groundBelow(level, mob.position(), NpcJumpRules.EXIT_CLEAR + 1.0);
		if (!NpcJumpRules.armsOnLostLine(true, mob.onGround(), mob.isPassenger(), ParachutePacks.worn(mob) && ParachuteItem.canDeploy(mob),
				ref.exited, below)) {
			return false;
		}
		double exitY = Double.isFinite(ref.exitY) ? Math.max(ref.exitY, mob.getY()) : mob.getY();
		forget(level.getServer(), mob.getUUID());
		armAgain(mob, level, exitY);
		save(mob, NpcJumpRules.PHASE_ARMED, level.dimension(), ref.cable, exitY);
		return true;
	}

	/** One tick of a hooked NPC, as StaticLineHooks.tick for a player; the decision NpcJumpRules.hooked. No messages. */
	static void tickHooked(LivingEntity mob, StaticLineRef ref, ServerLevel level) {
		// never load the cable's chunk: wait a little for it, then let go
		if (level.getChunkSource().getChunkNow(ref.cable.getX() >> 4, ref.cable.getZ() >> 4) == null) {
			if (++ref.unloaded > StaticLineHooks.UNLOADED_MAX) {
				unhook(mob);
			}
			return;
		}
		ref.unloaded = 0;
		if (!(level.getBlockEntity(ref.cable) instanceof StaticLineCableBlockEntity cable)) {
			unhook(mob);                               // the cable is gone
			return;
		}
		if (!cable.hasHook(mob.getUUID())) {
			cable.addHook(mob.getUUID(), mob.getId()); // reloaded without him (hooks are not saved): he is still ours
		}
		Object ship = VsPhysics.shipAt(level, ref.cable);
		if (ship == null && VsPhysics.isShipyardBlock(level, ref.cable)) {
			unhook(mob);                               // a shipyard block with no ship: no frame to measure in
			return;
		}
		Vec3 feet = ship == null ? mob.position() : VsPhysics.pointToLocal(ship, mob.position(), false);
		if (feet == null) {
			unhook(mob);
			return;
		}
		StaticLineHook hook = cable.hook(mob.getUUID());
		Vec3 pack = feet.add(0.0, StaticLineHooks.PACK_UP, 0.0), snap = cable.snapPoint(hook, pack);
		double dist = pack.distanceTo(snap);
		long now = level.getGameTime();
		boolean nowOnIt = ship != null && VsPhysics.shipId(VsPhysics.entityShip(mob)) == VsPhysics.shipId(ship);
		if (nowOnIt) {
			ref.onShipAt = now;
		}
		boolean onShip = ship != null && NpcJumpRules.onCableShip(nowOnIt, now - ref.onShipAt);
		if (ship != null && !ref.exited && !mob.onGround() && onShip
				&& NpcJumpRules.leftAircraft(mob.onGround(), onShip, StaticLineHooks.groundBelow(level, mob.position(), NpcJumpRules.EXIT_CLEAR + 1.0))) {
			// PA-0 S6 (CREW 11-17): out of the door - VS stops carrying him now, not when the line arms (he would hang
			// outside the door, or slide down the fuselage, until then); he takes the aircraft's speed with him
			leaveAircraft(mob, ship, now - ref.onShipAt);
			ref.exited = true;
		}
		if (mob.onGround()) {
			ref.deck = feet;
			ref.airborne = 0;
			ref.exited = false;                          // back on a deck: a later exit leaves the aircraft again (Fable code r3 N1)
		} else {
			ref.airborne++;
		}
		double belowDeck = NpcJumpRules.belowDeck(ref.deck != null, ref.deck == null ? 0.0 : ref.deck.y, feet.y, ref.resumedInAir);
		int act = NpcJumpRules.hooked(ParachutePacks.worn(mob), mob.isPassenger(), dist, mob.onGround(), ref.airborne, belowDeck,
				ParachuteItem.canDeploy(mob), onShip);
		if (act == NpcJumpRules.UNHOOK) {
			unhook(mob);
		} else if (act == NpcJumpRules.ARM) {
			// out of the door: the line comes off at the door and arms the pack; it opens after his free fall
			HOOKED.remove(mob.getUUID());
			Vec3 sill = ref.deck == null ? snap : ref.deck.add(0.0, 0.5, 0.0);
			cable.hookToTrail(mob.getUUID(), cable.along(snap), sill, now, false);
			ARMED.put(mob.getUUID(), new StaticLineFall(level.dimension(), mob.getY()));
			save(mob, NpcJumpRules.PHASE_ARMED, level.dimension(), ref.cable, mob.getY());
			if (ship != null && !ref.exited) {
				// PL-021 R15: not seen leaving it yet (a door with something under it) - VS stops carrying him now
				leaveAircraft(mob, ship, now - ref.onShipAt);
			}
		}
	}

	/**
	 * PL-021 R15: VS stops carrying {@code mob} with the aircraft; he takes its speed at the door with him if it was still
	 * carrying him (within EXIT_WINDOW of his last stand on it, Fable code r1 #7). Once a jump (StaticLineRef.exited).
	 */
	private static void leaveAircraft(LivingEntity mob, Object ship, long ticksOffShip) {
		VsPhysics.clearShipDrag(mob);
		if (NpcJumpRules.inheritsShipSpeed(ticksOffShip)) {
			Vec3 sv = VsPhysics.pointVelocity(ship, mob.position()), own = mob.getDeltaMovement();
			double[] v = NpcJumpRules.exitVelocity(own.x, own.y, own.z, sv.x, sv.y, sv.z);
			mob.setDeltaMovement(v[0], v[1], v[2]);
			mob.hurtMarked = true;
		}
	}

	/** One tick of an armed NPC, as StaticLineHooks.tickFall; the decision NpcJumpRules.falling. No countdown. */
	static void tickFall(LivingEntity mob, StaticLineFall f, ServerLevel level) {
		double y = mob.getY(), speed = Math.max(0.0, f.lastY - y), drop = f.exitY - y;
		f.lastY = y;
		boolean trooper = mob instanceof com.yourname.radaraddon.para.ParatrooperEntity;
        double ground = StaticLineHooks.groundBelow(level, mob.position(), NpcJumpRules.probeRange(trooper, speed));
		int act = NpcJumpRules.falling(f.dim.equals(level.dimension()), mob.isPassenger(), mob.onGround(), mob.isInWater() || mob.isInLava(),
				ParachutePacks.worn(mob), drop, ground, speed, ParachuteItem.canDeploy(mob), trooper);
		if (act == NpcJumpRules.DISARM) {
			ARMED.remove(mob.getUUID());
			clearTag(mob);
		} else if (act == NpcJumpRules.OPEN && level.getGameTime() >= f.nextPull) {
			ARMED.remove(mob.getUUID());
			if (pull(mob) == null) {
				// the seat refused (another mod): again in a few ticks (Fable code r1 #5, r2 R2)
				f.nextPull = level.getGameTime() + NpcJumpRules.PULL_RETRY;
				ARMED.put(mob.getUUID(), f);
			}
		}
	}

	// ---- leaving, dying, coming back (server levels only: these events fire on clients too, Fable #1) ---------------

	/** Unloaded, removed, another dimension: off the tables (his cable's hook too) - his saved phase stays for his return. */
	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent e) {
		if (!(e.getLevel() instanceof ServerLevel level) || e.getEntity() instanceof Player || !(e.getEntity() instanceof LivingEntity mob)) {
			return;
		}
		forget(level.getServer(), mob.getUUID());
	}

	@SubscribeEvent
	public static void onDeath(LivingDeathEvent e) {
		LivingEntity mob = e.getEntity();
		if (!(mob.level() instanceof ServerLevel level) || mob instanceof Player) {
			return;
		}
		forget(level.getServer(), mob.getUUID());
		clearTag(mob);
	}

	/**
	 * An NPC read back (a save, a reloaded chunk) with a saved phase: NpcJumpRules.resume - hooked again (on the ground,
	 * his cable there), armed again (in the air, from his saved exit), or opened at once (in the air, his hook lost; the
	 * next level tick opens it - he is not in the level yet), else the phase is dropped. Never loads a chunk.
	 */
	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent e) {
		if (!(e.getLevel() instanceof ServerLevel level) || e.getEntity() instanceof Player || !(e.getEntity() instanceof LivingEntity mob)
				|| !mob.getPersistentData().contains(TAG)) {
			return;
		}
		CompoundTag t = mob.getPersistentData().getCompound(TAG);
		BlockPos cable = BlockPos.of(t.getLong("Cable"));
		boolean sameDim = level.dimension().location().toString().equals(t.getString("Dim"));
		StaticLineCableBlockEntity be = sameDim && level.getChunkSource().getChunkNow(cable.getX() >> 4, cable.getZ() >> 4) != null
				&& level.getBlockEntity(cable) instanceof StaticLineCableBlockEntity c ? c : null;
		UUID id = mob.getUUID();
		boolean near = be != null && !mob.onGround() && withinLine(level, be, mob);
		switch (NpcJumpRules.resume(sameDim ? t.getInt("Phase") : 0, mob.isPassenger(), mob.onGround(), be != null, near)) {
			case NpcJumpRules.RESUME_HOOK -> {
				StaticLineRef ref = new StaticLineRef(level.dimension(), cable, level.getGameTime());
				ref.resumedInAir = !mob.onGround();
				HOOKED.put(id, ref);
				be.addHook(id, mob.getId());
			}
			case NpcJumpRules.RESUME_ARM -> armAgain(mob, level, t.getDouble("ExitY"));
			case NpcJumpRules.RESUME_OPEN -> armAgain(mob, level, mob.getY() + StaticLineMath.FREEFALL);
			default -> clearTag(mob);
		}
	}

	/** Is {@code mob} within the line's length of {@code cable}'s run (its frame, as tickHooked measures)? */
	private static boolean withinLine(ServerLevel level, StaticLineCableBlockEntity cable, LivingEntity mob) {
		Object ship = VsPhysics.shipAt(level, cable.getBlockPos());
		if (ship == null && VsPhysics.isShipyardBlock(level, cable.getBlockPos())) {
			return false;
		}
		Vec3 feet = ship == null ? mob.position() : VsPhysics.pointToLocal(ship, mob.position(), false);
		if (feet == null) {
			return false;
		}
		Vec3 pack = feet.add(0.0, StaticLineHooks.PACK_UP, 0.0);
		return pack.distanceTo(cable.snapPoint(cable.runFor(mob.getUUID()), pack)) <= StaticLineMath.LINE;
	}

	private static void armAgain(LivingEntity mob, ServerLevel level, double exitY) {
		StaticLineFall f = new StaticLineFall(level.dimension(), exitY);
		f.lastY = mob.getY();
		ARMED.put(mob.getUUID(), f);
	}

	@SubscribeEvent
	public static void onStopping(ServerStoppingEvent e) {
		clear(e.getServer());
	}

	// ---- bookkeeping --------------------------------------------------------------------------------------------------

	/** Off both tables; off his cable too if it is loaded (never loads it). The saved phase is not touched. */
	private static void forget(@Nullable MinecraftServer server, UUID id) {
		ARMED.remove(id);
		StaticLineRef ref = HOOKED.remove(id);
		if (ref == null || server == null) {
			return;
		}
		ServerLevel level = server.getLevel(ref.dim);
		if (level != null && level.isLoaded(ref.cable) && level.getBlockEntity(ref.cable) instanceof StaticLineCableBlockEntity cable) {
			cable.removeHook(id);
		}
	}

	private static void save(LivingEntity mob, int phase, ResourceKey<Level> dim, BlockPos cable, double exitY) {
		CompoundTag t = new CompoundTag();
		t.putInt("Phase", phase);
		t.putString("Dim", dim.location().toString());
		t.putLong("Cable", cable.asLong());
		if (phase == NpcJumpRules.PHASE_ARMED) {
			t.putDouble("ExitY", exitY);
		}
		mob.getPersistentData().put(TAG, t);
	}

	private static void clearTag(LivingEntity mob) {
		mob.getPersistentData().remove(TAG);
	}
}
