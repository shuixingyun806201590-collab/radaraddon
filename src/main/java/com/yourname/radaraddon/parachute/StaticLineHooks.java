package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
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
		return ref != null && ref.dim.equals(dim) && ref.cable.equals(pos);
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
		} else {
			ref.airborne++;
		}
		if (StaticLineMath.unhooks(dist, p.onGround(), onCableShip)) {
			unhook(p, "radaraddon.static_line.unhooked");
			return;
		}
		double belowDeck = ref.deck == null ? 0.0 : ref.deck.y - feet.y;
		if (StaticLineMath.opens(dist, ref.airborne, belowDeck, ParachuteItem.canDeploy(p), onCableShip)) {
			if (ParachutePacks.pull(p, true) != null) {
				HOOKED.remove(p.getUUID());
				Vec3 sill = ref.deck == null ? snap : ref.deck.add(0.0, 0.5, 0.0);
				cable.hookToTrail(p.getUUID(), cable.along(snap), sill, level.getGameTime());
			}
			return;
		}
		commands(p, ref, level);
	}

	/** The jumpmaster's commands on the action bar (StaticLineMath.command), the jump lights near the cable read every tick. */
	private static void commands(ServerPlayer p, StaticLineRef ref, ServerLevel level) {
		long now = level.getGameTime();
		if (now - ref.lightScan >= StaticLineMath.LIGHT_RESCAN) {
			ref.lights = findLights(level, ref.cable);
			ref.lightScan = now;
		}
		int light = StaticLineMath.LIGHT_NONE;
		for (BlockPos lp : ref.lights) {
			if (!level.isLoaded(lp)) {
				continue;
			}
			BlockState s = level.getBlockState(lp);
			if (s.getBlock() instanceof JumpLightBlock) {
				if (s.getValue(JumpLightBlock.GO)) {
					light = StaticLineMath.LIGHT_GREEN;
					break;
				}
				light = StaticLineMath.LIGHT_RED;
			}
		}
		int cmd = StaticLineMath.command(now - ref.hookedAt, light);
		if (cmd == StaticLineMath.NONE || cmd == ref.lastCmd && now - ref.lastCmdAt < StaticLineMath.CMD_STEP) {
			return;
		}
		ref.lastCmd = cmd;
		ref.lastCmdAt = now;
		ChatFormatting style = cmd == StaticLineMath.GO ? ChatFormatting.GREEN : cmd == StaticLineMath.RED ? ChatFormatting.RED : ChatFormatting.GOLD;
		p.displayClientMessage(Component.translatable("radaraddon.static_line.cmd." + cmd).withStyle(style, ChatFormatting.BOLD), true);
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
					}
				}
			}
		}
		return out;
	}
}
