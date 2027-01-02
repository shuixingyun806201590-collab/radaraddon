package com.yourname.radaraddon.crane;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelCargoOps;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestControl;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crane hook sling ropes onto VS craft (LIFT-1, user 11-03: "玩家能从挂钩右键后拉一个有微物理的绳子然后点目标VS实体上
 * 勾上"). Server side:
 * <ul>
 *   <li>right click the hook (in its structure): pull a rope / put it back; sneak + right click: let every rope go
 *       (no ropes: C2 grab / release of blocks, as before);</li>
 *   <li>holding a rope, right click a block of a VS ship: the rope is hooked there (that ship's shipyard point), at the
 *       current distance (at most {@link #MAX_ROPE});</li>
 *   <li>a held rope is dropped when the player logs out, changes level or walks off ({@link #HOLD_RANGE}).</li>
 * </ul>
 * Ropes live on the hook level's controller (saved with it); the primary turret's client packet carries them and the
 * holders for drawing. This stage draws and keeps them; the pull on the craft is LIFT-2. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CraneRopeOps {

	public static final int MAX_LEGS = 4;
	/** Longest sling (blocks, hook to the point it is hooked onto) and how far a held rope reaches before it drops. */
	public static final double MAX_ROPE = 24.0, HOLD_RANGE = 32.0;
	/** Where the ropes leave the hook, hook frame: the hook's bowl, 6 px below its centre. */
	public static final double HOOK_EYE_DOWN = 6.0 / 16.0;

	private static final Map<UUID, CraneRopeHold> HELD = new ConcurrentHashMap<>();

	private CraneRopeOps() {}

	/** Right click on a crane hook block that belongs to {@code hookLevel} (CraneHookInteraction, server). */
	public static void clickHook(ServerPlayer p, AbstractContraptionEntity hookLevel, BlockPos local) {
		if (hookLevel instanceof com.yourname.radaraddon.crane.rig.CranePartEntity part) {
			// RIG-5: a flat crane's hook part (never the C2 grab below)
			clickRigHook(p, part);
			return;
		}
		OrdinanceTelNestControl ctrl = OrdinanceTelNestOps.controlOf(hookLevel);
		OrdinanceTelBlockEntity tel = OrdinanceTelNestOps.primaryOf(OrdinanceTelNestOps.rootOf(hookLevel));
		if (ctrl == null || !ctrl.hoist() || tel == null) {
			// a hook block that is not a hook level (cargo, a loose structure): the C2 grab / release
			OrdinanceTelCargoOps.toggle(hookLevel, local, p);
			return;
		}
		if (p.isShiftKeyDown()) {
			boolean softRel = com.yourname.radaraddon.turret.TurretSoftLift.releaseHook(hookLevel.getUUID());
			if (!ctrl.ropes().isEmpty() || softRel) {
				ctrl.ropes().clear();
				say(p, "released");
				tel.sendData();
			} else {
				OrdinanceTelCargoOps.toggle(hookLevel, local, p);
			}
			return;
		}
		CraneRopeHold held = HELD.get(p.getUUID());
		if (held != null && held.hookId.equals(hookLevel.getUUID())) {
			HELD.remove(p.getUUID());
			say(p, "back");
			tel.sendData();
			return;
		}
		if (ctrl.ropes().size() + holders(hookLevel.getUUID()) >= MAX_LEGS) {
			say(p, "full");
			return;
		}
		HELD.put(p.getUUID(), new CraneRopeHold(tel.getBlockPos(), hookLevel.getUUID()));
		say(p, "take");
		tel.sendData();
	}

	/** Seat (M): let every rope of the turret go; false when there were none (then the seat does C2 grab / release). */
	public static boolean releaseAll(@Nullable AbstractContraptionEntity root, ServerPlayer p) {
		boolean any = false;
		for (AbstractContraptionEntity hook : OrdinanceTelNestOps.hookLevels(root)) {
			if (com.yourname.radaraddon.turret.TurretSoftLift.releaseHook(hook.getUUID())) {
				any = true;
			}
			OrdinanceTelNestControl ctrl = OrdinanceTelNestOps.controlOf(hook);
			if (ctrl != null && !ctrl.ropes().isEmpty()) {
				ctrl.ropes().clear();
				any = true;
			}
		}
		if (any) {
			say(p, "released");
			OrdinanceTelBlockEntity tel = OrdinanceTelNestOps.primaryOf(root);
			if (tel != null) {
				tel.sendData();
			}
		}
		return any;
	}

	/** Holding a rope, the player right clicks a block: hook it there if it is a VS craft (server; client just swallows). */
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		Player player = event.getEntity();
		if (event.getLevel().isClientSide() || !(player instanceof ServerPlayer sp)) {
			return;
		}
		CraneRopeHold held = HELD.get(sp.getUUID());
		if (held == null) {
			return;
		}
		// the click is the rope's: no block use / placement
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		Level level = event.getLevel();
		try {
			attach(sp, level, held, event.getPos(), event.getHitVec().getLocation());
		} catch (Throwable t) {
			OrdinanceTelNestOps.warnLift(t);
		}
	}

	/** Holding a crane rope, right-click a soft-physics turret or docked turret ring contraption to lift/detach it. */
	public static void syncHook(ServerLevel level, BlockPos pos) {
		if (!level.isLoaded(pos)) return;
		var owner = level.getBlockEntity(pos);
		if (owner instanceof com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity base) base.ropesChanged("turret attach");
		else if (owner instanceof OrdinanceTelBlockEntity tel) tel.sendData();
	}

	public static boolean tryAttachTurret(ServerPlayer p, com.yourname.radaraddon.crane.rig.CranePartEntity part, BlockPos localPos) {
		CraneRopeHold held = HELD.get(p.getUUID());
		if (held == null || !(p.level() instanceof ServerLevel sl)) {
			return false;
		}
		Entity hook = sl.getEntity(held.hookId);
		Vec3 hookW = hook == null ? null : hookWorld(sl, held.telPos, hook);
		if (hookW == null) {
			HELD.remove(p.getUUID());
			syncHook(sl, held.telPos);
			say(p, "dropped");
			return true;
		}
		com.yourname.radaraddon.crane.rig.CranePartEntity targetPart = part;
		if (!com.yourname.radaraddon.turret.TurretSoftLift.isSoftLift(part)) {
			BlockPos own = part.owner();
			if (own != null && sl.isLoaded(own)
					&& sl.getBlockEntity(own) instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring
					&& ring.active() && (ring.part() == part || ring.groups().stream().anyMatch(g -> g.child() == part))) {
				targetPart = ring.detachToSoftLift(sl);
				if (targetPart == null) {
					return true;
				}
			} else {
				return false;
			}
		}
		double d = hookW.distanceTo(targetPart.position().add(com.yourname.radaraddon.turret.TurretSoftLift.slingOffset(com.yourname.radaraddon.turret.TurretSoftLift.marker(targetPart))));
		if (d > MAX_ROPE) {
			say(p, "too_far");
			return true;
		}
		double len = Math.max(1.2, Math.min(MAX_ROPE, d));
		com.yourname.radaraddon.turret.TurretSoftLift.attachHook(targetPart, held.telPos, held.hookId, len);
		HELD.remove(p.getUUID());
		syncHook(sl, held.telPos);
		p.displayClientMessage(Component.literal("吊钩钢缆已挂接软物理炮塔（绳长 " + String.format(java.util.Locale.ROOT, "%.1f", len) + "m）"), true);
		return true;
	}

	private static boolean tryAttachGroundTurret(ServerPlayer p, Level level, CraneRopeHold held, BlockPos clicked) {
		if (!(level instanceof ServerLevel sl)) return false;
		BlockPos rotorPos = com.yourname.radaraddon.turret.TurretRotorBlock.resolveMaster(sl, clicked);
		if (rotorPos == null) return false;
		if (!(sl.getBlockState(rotorPos).getBlock() instanceof com.yourname.radaraddon.turret.TurretRotorBlock rb)) return false;
		Entity hook = sl.getEntity(held.hookId);
		Vec3 hookW = hook == null ? null : hookWorld(sl, held.telPos, hook);
		if (hookW == null) return false;
		var lifted = com.yourname.radaraddon.turret.TurretSoftLift.liftFromWorld(sl, rotorPos, rb.ringSize(), rb.facingOf(sl.getBlockState(rotorPos)), null, 0.0, List.of());
		if (lifted == null) return false;
		double len = Math.max(1.2, Math.min(MAX_ROPE, hookW.distanceTo(lifted.position().add(com.yourname.radaraddon.turret.TurretSoftLift.slingOffset(com.yourname.radaraddon.turret.TurretSoftLift.marker(lifted))))));
		com.yourname.radaraddon.turret.TurretSoftLift.attachHook(lifted, held.telPos, held.hookId, len);
		HELD.remove(p.getUUID());
		syncHook(sl, held.telPos);
		p.displayClientMessage(Component.literal("吊钩钢缆已起吊预制炮塔（绳长 " + String.format(java.util.Locale.ROOT, "%.1f", len) + "m）"), true);
		return true;
	}

	private static void attach(ServerPlayer p, Level level, CraneRopeHold held, BlockPos clicked, Vec3 hit) {
		if (tryAttachGroundTurret(p, level, held, clicked)) {
			return;
		}
		if (level.getBlockEntity(held.telPos) instanceof com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity base) {
			attachRig(p, level, held, base, clicked, hit);
			return;
		}
		OrdinanceTelBlockEntity tel = level.getBlockEntity(held.telPos) instanceof OrdinanceTelBlockEntity t ? t : null;
		Entity hook = level instanceof ServerLevel sl ? sl.getEntity(held.hookId) : null;
		OrdinanceTelNestControl ctrl = OrdinanceTelNestOps.controlOf(hook);
		if (tel == null || hook == null || ctrl == null || !ctrl.hoist()) {
			HELD.remove(p.getUUID());
			if (level instanceof ServerLevel server) syncHook(server, held.telPos);
			say(p, "dropped");
			return;
		}
		Object target = VsPhysics.shipAt(level, clicked);
		if (target == null) {
			say(p, "not_ship");
			return;
		}
		Object crane = VsPhysics.shipAt(level, held.telPos);
		long targetId = VsPhysics.shipId(target);
		if (crane != null && VsPhysics.shipId(crane) == targetId) {
			say(p, "own_ship");
			return;
		}
		Vec3 hookW = hookWorld(level, held.telPos, hook);
		Vec3 attachW = VsPhysics.pointToWorld(target, hit, false);
		if (hookW == null || attachW == null) {
			return;
		}
		double d = hookW.distanceTo(attachW);
		if (d > MAX_ROPE) {
			say(p, "too_far");
			return;
		}
		if (ctrl.ropes().size() >= MAX_LEGS) {
			HELD.remove(p.getUUID());
			say(p, "full");
			tel.sendData();
			return;
		}
		ctrl.ropes().add(new CraneRopeLeg(hit, Math.max(0.5, d), targetId));
		HELD.remove(p.getUUID());
		p.displayClientMessage(Component.translatable("message.radaraddon.crane_rope.attached", VsPhysics.shipName(target),
				String.format("%.1f", Math.max(0.5, d))), true);
		tel.sendData();
	}

	/** Server, every tick of a primary turret: drop held ropes whose player left or walked off. */
	public static void tick(OrdinanceTelBlockEntity tel) {
		Level level = tel.getLevel();
		if (level == null || level.isClientSide() || level.getGameTime() % 10L != 0L || HELD.isEmpty()) {
			return;
		}
		boolean changed = false;
		for (Map.Entry<UUID, CraneRopeHold> e : HELD.entrySet()) {
			CraneRopeHold h = e.getValue();
			if (!h.telPos.equals(tel.getBlockPos())) {
				continue;
			}
			Player p = level.getPlayerByUUID(e.getKey());
			Entity hook = level instanceof ServerLevel sl ? sl.getEntity(h.hookId) : null;
			Vec3 hookW = hook == null ? null : hookWorld(level, h.telPos, hook);
			if (p == null || hookW == null || p.position().distanceTo(hookW) > HOLD_RANGE) {
				HELD.remove(e.getKey());
				if (p instanceof ServerPlayer sp) {
					say(sp, "dropped");
				}
				changed = true;
			}
		}
		if (changed) {
			tel.sendData();
		}
	}

	// ---- RIG-5: the flat crane (crane base, hook = a CranePartEntity on a HOIST row) ------------------------------------

	/** Right click on a flat crane's hook part: as clickHook, ropes kept on the crane base; no C2 grab. */
	static void clickRigHook(ServerPlayer p, com.yourname.radaraddon.crane.rig.CranePartEntity part) {
		Level level = p.level();
		BlockPos owner = part.owner();
		com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity base = owner != null && level.isLoaded(owner)
				&& level.getBlockEntity(owner) instanceof com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity b && b.assembled() ? b : null;
		int row = base == null ? -1 : base.rowOf(part.getUUID());
		if (row < 0 || base.parts().get(row).kind != com.yourname.radaraddon.crane.rig.CraneRigLayout.HOIST) {
			say(p, "not_rig_hook");
			return;
		}
		List<CraneRopeLeg> ropes = base.ropes(row);
		if (p.isShiftKeyDown()) {
			boolean softRel = com.yourname.radaraddon.turret.TurretSoftLift.releaseHook(part.getUUID());
			if (!ropes.isEmpty() || softRel) {
				base.releaseRopes(row);
				say(p, "released");
				base.ropesChanged("rope release");
			} else {
				say(p, "rig_no_grab");
			}
			return;
		}
		CraneRopeHold held = HELD.get(p.getUUID());
		if (held != null && held.hookId.equals(part.getUUID())) {
			HELD.remove(p.getUUID());
			say(p, "back");
			base.ropesChanged("rope back");
			return;
		}
		if (ropes.size() + holders(part.getUUID()) >= MAX_LEGS) {
			say(p, "full");
			return;
		}
		HELD.put(p.getUUID(), new CraneRopeHold(base.getBlockPos(), part.getUUID()));
		say(p, "take");
		base.ropesChanged("rope take");
	}

	/** Holding a flat crane's rope, the player clicked {@code clicked}: hook it there (same checks as attach). */
	private static void attachRig(ServerPlayer p, Level level, CraneRopeHold held,
			com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity base, BlockPos clicked, Vec3 hit) {
		Entity hook = level instanceof ServerLevel sl ? sl.getEntity(held.hookId) : null;
		int row = base.rowOf(held.hookId);
		if (hook == null || row < 0 || !base.assembled()) {
			HELD.remove(p.getUUID());
			if (level instanceof ServerLevel server) syncHook(server, held.telPos);
			say(p, "dropped");
			return;
		}
		Object target = VsPhysics.shipAt(level, clicked);
		if (target == null) {
			say(p, "not_ship");
			return;
		}
		Object crane = VsPhysics.shipAt(level, held.telPos);
		long targetId = VsPhysics.shipId(target);
		if (crane != null && VsPhysics.shipId(crane) == targetId) {
			say(p, "own_ship");
			return;
		}
		Vec3 hookW = hookWorld(level, held.telPos, hook);
		Vec3 attachW = VsPhysics.pointToWorld(target, hit, false);
		if (hookW == null || attachW == null) {
			return;
		}
		double d = hookW.distanceTo(attachW);
		if (d > MAX_ROPE) {
			say(p, "too_far");
			return;
		}
		List<CraneRopeLeg> ropes = base.ropes(row);
		if (ropes.size() >= MAX_LEGS) {
			HELD.remove(p.getUUID());
			say(p, "full");
			base.ropesChanged("rope full");
			return;
		}
		ropes.add(new CraneRopeLeg(hit, Math.max(0.5, d), targetId));
		HELD.remove(p.getUUID());
		p.displayClientMessage(Component.translatable("message.radaraddon.crane_rope.attached", VsPhysics.shipName(target),
				String.format("%.1f", Math.max(0.5, d))), true);
		base.ropesChanged("rope attached to craft " + targetId + " length " + String.format(java.util.Locale.ROOT, "%.2f", Math.max(0.5, d)));
	}

	/**
	 * Server, every 10 ticks of a crane base: drop held ropes of this crane's hooks (by the hook part's owner, not by
	 * position) whose player left or walked off; {@code onChange} when any was dropped.
	 */
	public static void tickHeld(Level level, com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity base, Runnable onChange) {
		if (level == null || level.isClientSide() || HELD.isEmpty() || !(level instanceof ServerLevel sl)) {
			return;
		}
		boolean changed = false;
		for (Map.Entry<UUID, CraneRopeHold> e : HELD.entrySet()) {
			CraneRopeHold h = e.getValue();
			Entity hook = sl.getEntity(h.hookId);
			if (!(hook instanceof com.yourname.radaraddon.crane.rig.CranePartEntity part)
					|| !base.getBlockPos().equals(part.owner())) {
				continue;
			}
			Player p = level.getPlayerByUUID(e.getKey());
			Vec3 hookW = hookWorld(level, base.getBlockPos(), hook);
			if (p == null || hookW == null || p.position().distanceTo(hookW) > HOLD_RANGE) {
				HELD.remove(e.getKey());
				if (p instanceof ServerPlayer sp) {
					say(sp, "dropped");
				}
				changed = true;
			}
		}
		if (changed) {
			onChange.run();
		}
	}

	/** Client packet entries {Hook, Legs, Holders} for the given hooks (same format as the turret's TelHookRopes). */
	public static ListTag writeSync(List<UUID> hooks, List<List<CraneRopeLeg>> legsPerHook) {
		ListTag out = new ListTag();
		for (int i = 0; i < hooks.size(); i++) {
			UUID hook = hooks.get(i);
			ListTag holders = new ListTag();
			for (Map.Entry<UUID, CraneRopeHold> e : HELD.entrySet()) {
				if (e.getValue().hookId.equals(hook)) {
					CompoundTag h = new CompoundTag();
					h.putUUID("P", e.getKey());
					holders.add(h);
				}
			}
			List<CraneRopeLeg> legs = legsPerHook.get(i);
			ListTag slings = com.yourname.radaraddon.turret.TurretSoftLift.slings(hook);
			if (legs.isEmpty() && holders.isEmpty() && slings.isEmpty()) {
				continue;
			}
			CompoundTag t = new CompoundTag();
			t.putUUID("Hook", hook);
			t.put("Legs", CraneRopeLeg.saveAll(legs));
			t.put("Holders", holders);
			t.put("Slings", slings);
			out.add(t);
		}
		return out;
	}

	@SubscribeEvent
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		HELD.remove(event.getEntity().getUUID());
	}

	@SubscribeEvent
	public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		HELD.remove(event.getEntity().getUUID());
	}

	/**
	 * World point where the ropes leave a hook level (its bowl). The hook level's own frame is the turret's: world for
	 * a turret on the ground, the crane ship's shipyard for one on a ship (converted with that ship's transform).
	 */
	@Nullable
	public static Vec3 hookWorld(Level level, BlockPos telPos, Entity hookLevel) {
		if (!(hookLevel instanceof AbstractContraptionEntity n)) {
			return null;
		}
		Vec3 p = n.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, -HOOK_EYE_DOWN, 0.0), 1.0F);
		Object crane = VsPhysics.shipAt(level, telPos);
		return crane == null ? p : VsPhysics.pointToWorld(crane, p, false);
	}

	private static int holders(UUID hookId) {
		int k = 0;
		for (CraneRopeHold h : HELD.values()) {
			if (h.hookId.equals(hookId)) {
				k++;
			}
		}
		return k;
	}

	/** Turret client packet (TelHookRopes): per hook with ropes or holders - its id, ropes, the players holding one. */
	public static ListTag writeSync(OrdinanceTelBlockEntity tel) {
		ListTag out = new ListTag();
		for (AbstractContraptionEntity hook : OrdinanceTelNestOps.hookLevels(tel.getMovedContraption())) {
			OrdinanceTelNestControl ctrl = OrdinanceTelNestOps.controlOf(hook);
			ListTag holders = new ListTag();
			for (Map.Entry<UUID, CraneRopeHold> e : HELD.entrySet()) {
				if (e.getValue().hookId.equals(hook.getUUID())) {
					CompoundTag h = new CompoundTag();
					h.putUUID("P", e.getKey());
					holders.add(h);
				}
			}
			List<CraneRopeLeg> legs = ctrl == null ? List.of() : ctrl.ropes();
			ListTag slings = com.yourname.radaraddon.turret.TurretSoftLift.slings(hook.getUUID());
			if (legs.isEmpty() && holders.isEmpty() && slings.isEmpty()) {
				continue;
			}
			CompoundTag t = new CompoundTag();
			t.putUUID("Hook", hook.getUUID());
			t.put("Legs", CraneRopeLeg.saveAll(legs));
			t.put("Holders", holders);
			t.put("Slings", slings);
			out.add(t);
		}
		return out;
	}

	private static void say(ServerPlayer p, String key) {
		p.displayClientMessage(Component.translatable("message.radaraddon.crane_rope." + key), true);
	}
}
