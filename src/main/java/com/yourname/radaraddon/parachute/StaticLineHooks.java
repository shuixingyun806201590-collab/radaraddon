package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PC-6: the server's hooked jumpers (UUID -> {@link StaticLineRef}) and their static lines, a tick at a time
 * (StaticLineEvents). Rules in StaticLineMath; the cable's world is its own frame (shipyard on a ship, VsPhysics
 * transforms), so a jumper is measured in it. Never loads a chunk: an unloaded cable is waited for a few seconds, then
 * let go. Cleared when the server stops; a jumper is unhooked on logout, death and a change of dimension. Top-level class.
 */
public final class StaticLineHooks {
	private StaticLineHooks() {}

	/** The pack hangs this far over the feet (the line's lower end). */
	public static final double PACK_UP = 1.4;
	/** Ticks a hooked jumper's cable may stay unloaded before he is let go. */
	public static final int UNLOADED_MAX = 100;
	/** The jump light search round a cable (blocks: along x / z, up / down). */
	public static final int LIGHT_XZ = 8, LIGHT_Y = 4;

	private static final Map<UUID, StaticLineRef> HOOKED = new HashMap<>();
	/** PC-6 r3: jumpers out of the door with the pack armed (opens after FREEFALL, or near the ground). */
	private static final Map<UUID, StaticLineFall> ARMED = new HashMap<>();

	@Nullable
	public static StaticLineRef of(ServerPlayer p) {
		return HOOKED.get(p.getUUID());
	}

	/**
	 * Is {@code p} hooked onto the cable run {@code pos} is part of (the block he hooked or any along his run): a second
	 * right click anywhere on it unhooks (Fable code r1 #3).
	 */
	public static boolean onSameCable(ServerPlayer p, net.minecraft.world.level.Level level, BlockPos pos) {
		StaticLineRef ref = HOOKED.get(p.getUUID());
		if (ref == null || !ref.dim.equals(level.dimension())) {
			return false;
		}
		if (ref.cable.equals(pos)) {
			return true;
		}
		if (!level.isLoaded(ref.cable) || !(level.getBlockEntity(ref.cable) instanceof StaticLineCableBlockEntity cable)) {
			return false;
		}
		StaticLineHook h = cable.hook(p.getUUID());
		if (h == null || ref.cable.getY() != pos.getY()) {
			return false;
		}
		boolean alongX = cable.axis() == net.minecraft.core.Direction.Axis.X;
		int a = alongX ? pos.getX() : pos.getZ(), across = alongX ? pos.getZ() : pos.getX(), across0 = alongX ? ref.cable.getZ() : ref.cable.getX();
		return across == across0 && a >= h.lo && a <= h.hi;
	}

	/** Is {@code id} hooked onto the cable at {@code pos} in {@code dim} (a cable drops hooks the server no longer holds). */
	public static boolean hookedTo(java.util.UUID id, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, BlockPos pos) {
		StaticLineRef ref = HOOKED.get(id);
		return ref != null && ref.dim.equals(dim) && ref.cable.equals(pos) || NpcParachutes.hookedTo(id, dim, pos);
	}

	/** Hook {@code p} onto {@code cable} (off any other cable first). */
	public static void hook(ServerPlayer p, StaticLineCableBlockEntity cable) {
		unhook(p, null);
		ServerLevel level = p.serverLevel();
		StaticLineRef ref = new StaticLineRef(level.dimension(), cable.getBlockPos(), level.getGameTime());
		HOOKED.put(p.getUUID(), ref);
		cable.addHook(p.getUUID());
	}

	/** Unhook {@code p} (and tell him {@code key}, if any): off the server's list and off the cable's, if it is loaded. */
	public static void unhook(ServerPlayer p, @Nullable String key) {
		StaticLineRef ref = HOOKED.remove(p.getUUID());
		if (ref == null) {
			return;
		}
		ServerLevel level = p.server.getLevel(ref.dim);
		if (level != null && level.isLoaded(ref.cable) && level.getBlockEntity(ref.cable) instanceof StaticLineCableBlockEntity cable) {
			cable.removeHook(p.getUUID());
		}
		if (key != null) {
			p.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.YELLOW), true);
		}
	}

	public static void clear() {
		HOOKED.clear();
		ARMED.clear();
		LIGHTS.clear();
	}

	/** PC-6 r3: forget an armed fall (logout, death, a change of dimension). */
	public static void disarm(ServerPlayer p) {
		ARMED.remove(p.getUUID());
	}

	public static boolean armed(ServerPlayer p) {
		return ARMED.containsKey(p.getUUID());
	}

	/** One tick of a hooked jumper (server, the end of his tick). */
	public static void tick(ServerPlayer p) {
		StaticLineRef ref = HOOKED.get(p.getUUID());
		if (ref == null) {
			return;
		}
		ServerLevel level = p.serverLevel();
		if (!level.dimension().equals(ref.dim)) {
			unhook(p, null);
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		// never load the cable's chunk: wait a little for it, then let go (Fable r1 #10)
		if (level.getChunkSource().getChunkNow(ref.cable.getX() >> 4, ref.cable.getZ() >> 4) == null) {
			if (++ref.unloaded > UNLOADED_MAX) {
				unhook(p, null);
			}
			return;
		}
		ref.unloaded = 0;
		if (!(level.getBlockEntity(ref.cable) instanceof StaticLineCableBlockEntity cable) || !cable.hasHook(p.getUUID())) {
			HOOKED.remove(p.getUUID());               // the cable is gone, or was reloaded without him
			return;
		}
		if (!ParachutePacks.worn(p)) {
			unhook(p, "radaraddon.static_line.unhooked");
			return;
		}
		if (p.isPassenger()) {
			unhook(p, null);                         // pulled by hand, or sat down
			return;
		}
		Object ship = VsPhysics.shipAt(level, ref.cable);
		if (ship == null && VsPhysics.isShipyardBlock(level, ref.cable)) {
			unhook(p, null);                         // a shipyard block with no ship: no frame to measure in
			return;
		}
		Vec3 feet = ship == null ? p.position() : VsPhysics.pointToLocal(ship, p.position(), false);
		if (feet == null) {
			unhook(p, null);
			return;
		}
		StaticLineHook hook = cable.hook(p.getUUID());
		Vec3 pack = feet.add(0.0, PACK_UP, 0.0), snap = cable.snapPoint(hook, pack);
		double dist = pack.distanceTo(snap);
		boolean onCableShip = ship != null && VsPhysics.shipId(VsPhysics.entityShip(p)) == VsPhysics.shipId(ship);
		if (p.onGround()) {
			ref.deck = feet;
			ref.airborne = 0;
			ref.exitY = Double.NaN;
		} else {
			ref.airborne++;
			if (Double.isNaN(ref.exitY) && groundBelow(level, p.position(), NpcJumpRules.EXIT_CLEAR + 1.0) > NpcJumpRules.EXIT_CLEAR) {
				ref.exitY = p.getY();                    // PC-6 dive (user 11-18): his first tick out of the aircraft, nothing under him
			}
		}
		if (StaticLineMath.unhooks(dist, p.onGround(), onCableShip)) {
			unhook(p, "radaraddon.static_line.unhooked");
			return;
		}
		// PC-6 dive (user 11-18, as PC-7's NPCs): out of the aircraft his fall in the world counts too - one diving faster than
		// he falls kept him over its sill in its own frame, and the line never armed (NpcJumpRules.belowAfterExit)
		double belowDeck = NpcJumpRules.belowAfterExit(ref.deck == null ? 0.0 : ref.deck.y - feet.y, ref.exitY, p.getY());
		if (StaticLineMath.opens(dist, ref.airborne, belowDeck, ParachuteItem.canDeploy(p), onCableShip)) {
			// out of the door: the line comes off at the door and arms the pack (PC-6 r3: it opens after a free fall)
			HOOKED.remove(p.getUUID());
			Vec3 sill = ref.deck == null ? snap : ref.deck.add(0.0, 0.5, 0.0);
			cable.hookToTrail(p.getUUID(), cable.along(snap), sill, level.getGameTime(), false);
			ARMED.put(p.getUUID(), new StaticLineFall(level.dimension(), p.getY()));
			p.displayClientMessage(Component.translatable("radaraddon.static_line.exit", (int) StaticLineMath.FREEFALL)
					.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
			return;
		}
		commands(p, ref, level);
	}

	/**
	 * PC-6 r3: one tick of an armed fall (server, the end of his tick): opened by hand, landed, in water or the pack off -
	 * disarmed; FREEFALL fallen since the door, or the ground within StaticLineMath.safeHeight of his fall speed - the
	 * pack opens itself; else the countdown on the action bar. The ground is looked for straight down his own column (a
	 * loaded chunk: he is in it), ships' decks too.
	 */
	public static void tickFall(ServerPlayer p) {
		StaticLineFall f = ARMED.get(p.getUUID());
		if (f == null) {
			return;
		}
		ServerLevel level = p.serverLevel();
		if (!level.dimension().equals(f.dim) || p.isPassenger() || p.onGround() || p.isInWater() || p.isInLava() || !ParachutePacks.worn(p)) {
			ARMED.remove(p.getUUID());
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		double y = p.getY(), speed = Math.max(0.0, f.lastY - y), drop = f.exitY - y;
		f.lastY = y;
		double ground = groundBelow(level, p.position(), StaticLineMath.safeHeight(speed) + 4.0);
		if (StaticLineMath.opensFree(drop, ground, speed, ParachuteItem.canDeploy(p))) {
			ARMED.remove(p.getUUID());
			if (ParachutePacks.pull(p, true) != null) {
				p.displayClientMessage(Component.translatable("radaraddon.static_line.auto_open").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), true);
			}
			return;
		}
		long now = level.getGameTime();
		if (now - f.lastShown >= StaticLineMath.COUNT_STEP) {
			f.lastShown = now;
			int left = Math.max(0, (int) Math.ceil(StaticLineMath.FREEFALL - drop));
			p.displayClientMessage(Component.translatable("radaraddon.static_line.freefall", left).withStyle(ChatFormatting.GOLD), true);
		}
	}

	/** Blocks down from {@code feet} to the first ground or deck within {@code range} (+inf: none). */
	static double groundBelow(ServerLevel level, Vec3 feet, double range) {
		WorldShipRayHit hit = WorldShipRayClip.clip(level, feet, feet.add(0.0, -range, 0.0), -1L);
		return hit == null || hit.miss() ? Double.POSITIVE_INFINITY : feet.y - hit.location().y;
	}

	/** The jumpmaster's commands on the action bar (StaticLineMath.command), the jump lights near the cable read every tick. */
	private static void commands(ServerPlayer p, StaticLineRef ref, ServerLevel level) {
		long now = level.getGameTime();
		if (now - ref.lightScan >= StaticLineMath.LIGHT_RESCAN) {
			ref.lights = findLights(level, ref.cable);
			ref.lightScan = now;
		}
		int light = readLights(level, ref.lights);
		int cmd = StaticLineMath.command(now - ref.hookedAt, light);
		if (cmd == StaticLineMath.NONE || cmd == ref.lastCmd && now - ref.lastCmdAt < StaticLineMath.CMD_STEP) {
			return;
		}
		ref.lastCmd = cmd;
		ref.lastCmdAt = now;
		ChatFormatting style = cmd == StaticLineMath.GO ? ChatFormatting.GREEN : cmd == StaticLineMath.RED ? ChatFormatting.RED : ChatFormatting.GOLD;
		p.displayClientMessage(Component.translatable("radaraddon.static_line.cmd." + cmd).withStyle(style, ChatFormatting.BOLD), true);
	}

	/** What a set of jump lights shows: green if any is, else red if any is there, else none; loaded blocks only. */
	static int readLights(ServerLevel level, List<BlockPos> lights) {
		int light = StaticLineMath.LIGHT_NONE;
		for (BlockPos lp : lights) {
			if (!level.isLoaded(lp)) {
				continue;
			}
			BlockState s = level.getBlockState(lp);
			if (s.getBlock() instanceof JumpLightBlock) {
				light = StaticLineMath.lightWith(light, s.getValue(JumpLightBlock.GO));
				if (light == StaticLineMath.LIGHT_GREEN) {
					return light;
				}
			}
		}
		return light;
	}

	/** PC-7: the jump lights found round cables for {@link #light} / {@link #lightsNear}, by level and cable block. */
	private static final Map<String, StaticLineLights> LIGHTS = new HashMap<>();

	/**
	 * PC-7 (PL-021): what the jump lights round the cable at {@code cable} show now - StaticLineMath.LIGHT_GREEN, _RED or
	 * _NONE (no light, the cable's chunk not loaded, not a live level). Their places are looked for every LIGHT_RESCAN
	 * ticks, their states read on every call; loaded blocks only, never a chunk loaded.
	 */
	public static int light(ServerLevel level, BlockPos cable) {
		List<BlockPos> lights = lightsNear(level, cable);
		return lights.isEmpty() ? StaticLineMath.LIGHT_NONE : readLights(level, lights);
	}

	/** PC-7: the jump lights round the cable at {@code cable} (cached as {@link #light} says); empty if it cannot look. */
	static List<BlockPos> lightsNear(ServerLevel level, BlockPos cable) {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || level.getChunkSource().getChunkNow(cable.getX() >> 4, cable.getZ() >> 4) == null) {
			return List.of();
		}
		long now = level.getGameTime();
		if (LIGHTS.size() > 64) {
			// cables nobody has asked about for a while
			LIGHTS.values().removeIf(c -> now - c.asked > 4L * StaticLineMath.LIGHT_RESCAN);
		}
		StaticLineLights c = LIGHTS.computeIfAbsent(level.dimension().location() + "@" + cable.asLong(), k -> new StaticLineLights());
		c.asked = now;
		if (now - c.scanned >= StaticLineMath.LIGHT_RESCAN) {
			c.lights = findLights(level, cable);
			c.scanned = now;
		}
		return c.lights;
	}

	/** The jump lights round a cable (same frame), loaded blocks only. */
	static List<BlockPos> findLights(ServerLevel level, BlockPos c) {
		List<BlockPos> out = new ArrayList<>();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -LIGHT_XZ; dx <= LIGHT_XZ; dx++) {
			for (int dz = -LIGHT_XZ; dz <= LIGHT_XZ; dz++) {
				m.set(c.getX() + dx, c.getY(), c.getZ() + dz);
				if (!level.isLoaded(m)) {
					continue;
				}
				for (int dy = -LIGHT_Y; dy <= LIGHT_Y; dy++) {
					m.setY(c.getY() + dy);
					if (level.getBlockState(m).getBlock() instanceof JumpLightBlock) {
						out.add(m.immutable());
						JumpLightBlock.refresh(level, m.immutable()); // PC-7: a light left green by no one is put right (Fable code r1 #1)
					}
				}
			}
		}
		return out;
	}
}
