package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * PL-023 §10.1 (user 11-18: "崩飞 但是玩家可以像履带一样接回去"; "残骸不能接到别的车"): a turret that lost its ring to fire.
 * It stays the same part entity, without an owner (so nothing poses it and nothing puts it back), marked in its own
 * saved data ({@code TurretWreck}): what kind, the ring position and ship it belonged to, its glue boxes, and while it
 * flies its velocity.
 * <ul>
 *   <li>{@link #JAM} - no ammunition: it stays where it was, as it was turned. A new ring at the old place takes it
 *       over with one click, turned as it is.</li>
 *   <li>{@link #BLOWN} - the ammunition went off: it leaves the ship (its pose goes from the shipyard to the world),
 *       is thrown up, tumbles, falls and stays where it lands. A ring at the old place (the same ship, the same cell)
 *       puts it back with a wrench held on it, as a thrown track is put back.</li>
 * </ul>
 * Only the ring at the wreck's own ship and cell may take it: a wreck is never fitted to another vehicle. The flight is
 * stepped here on the server tick (the part has no mover of its own) and sent to clients every tick while it lasts.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TurretWrecks {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	public static final String NBT = "TurretWreck";
	public static final int JAM = 1, BLOWN = 2;
	/** How far (blocks, in the world) a ring looks for its blown-off turret. */
	public static final double REACH = 16.0;
	static final double GRAVITY = 0.05, DRAG = 0.99, THROW_UP = 0.85, THROW_SIDE = 0.18, SPIN_DEG = 9.0;
	static final int MAX_FLIGHT_TICKS = 400;
	private static final List<WeakReference<CranePartEntity>> FLYING = new ArrayList<>();
	/** TURRET-P5: turrets jammed on a ship that still carry weight to put back (said every server tick); cleared when the server stops. */
	private static final List<WeakReference<CranePartEntity>> JAMMED = new ArrayList<>();

	private TurretWrecks() {}

	@Nullable
	public static CompoundTag marker(@Nullable CranePartEntity part) {
		if (part == null) {
			return null;
		}
		CompoundTag d = part.getPersistentData();
		return d.contains(NBT, Tag.TAG_COMPOUND) ? d.getCompound(NBT) : null;
	}

	public static boolean flying(@Nullable CranePartEntity part) {
		CompoundTag t = marker(part);
		return t != null && t.getBoolean("Fly");
	}

	private static CompoundTag mark(CranePartEntity part, int kind, BlockPos ring, long shipId, double yaw, List<AABB> glue) {
		CompoundTag t = new CompoundTag();
		t.putInt("Kind", kind);
		t.putLong("Ring", ring.asLong());
		t.putLong("Ship", shipId);
		t.putDouble("Yaw", yaw);
		ListTag g = new ListTag();
		for (AABB b : glue) {
			CompoundTag c = new CompoundTag();
			c.putDouble("x0", b.minX);
			c.putDouble("y0", b.minY);
			c.putDouble("z0", b.minZ);
			c.putDouble("x1", b.maxX);
			c.putDouble("y1", b.maxY);
			c.putDouble("z1", b.maxZ);
			g.add(c);
		}
		t.put("Glue", g);
		part.getPersistentData().put(NBT, t);
		part.setWreck(true);
		return t;
	}

	public static List<AABB> glue(CranePartEntity part) {
		List<AABB> out = new ArrayList<>();
		CompoundTag t = marker(part);
		ListTag g = t == null ? new ListTag() : t.getList("Glue", Tag.TAG_COMPOUND);
		for (int i = 0; i < g.size(); i++) {
			CompoundTag c = g.getCompound(i);
			out.add(new AABB(c.getDouble("x0"), c.getDouble("y0"), c.getDouble("z0"), c.getDouble("x1"), c.getDouble("y1"), c.getDouble("z1")));
		}
		return out;
	}

	public static double yaw(CranePartEntity part) {
		CompoundTag t = marker(part);
		return t == null ? 0.0 : t.getDouble("Yaw");
	}

	/** P5: {mass, rel x, y, z, blocks} a jammed wreck carries for its ship; all 0 when none. */
	public static double[] ballast(CranePartEntity part) {
		CompoundTag t = marker(part);
		if (t == null || !(t.getDouble("BMass") > 0.0)) {
			return new double[5];
		}
		return new double[] {t.getDouble("BMass"), t.getDouble("BRelX"), t.getDouble("BRelY"), t.getDouble("BRelZ"), t.getInt("BBlocks")};
	}

	/** P5: a jammed wreck's weight said on its ship for this tick (by the blocks it still has); false: it carries none or its ship is not here. */
	private static boolean sayJammed(CranePartEntity part) {
		CompoundTag t = marker(part);
		if (t == null || t.getInt("Kind") != JAM || !(t.getDouble("BMass") > 0.0) || !(part.level() instanceof ServerLevel level)) {
			return false;
		}
		BlockPos ring = BlockPos.of(t.getLong("Ring"));
		if (!level.isLoaded(ring) || VsPhysics.shipId(VsPhysics.shipAt(level, ring)) != t.getLong("Ship")) {
			return false;
		}
		int now = TurretBallastLoad.blocks(part, TurretAssembler.pivot(ring), List.of());
		return TurretBallastLoad.say(level, ring, ring.asLong(), t.getDouble("BMass"), new double[] {t.getDouble("BRelX"), t.getDouble("BRelY"), t.getDouble("BRelZ")},
				now, t.getInt("BBlocks"), t.getDouble("Yaw"));
	}

	/** P5: the weight a wreck carried for its ship is taken back now (it leaves the ship, is taken apart, or goes back as blocks). */
	private static void dropLoad(CranePartEntity part) {
		CompoundTag t = marker(part);
		if (t == null || !t.contains("Ring") || !(part.level() instanceof ServerLevel level)) {
			return;
		}
		BlockPos ring = BlockPos.of(t.getLong("Ring"));
		TurretBallastLoad.drop(level, ring, ring.asLong());
		t.remove("BMass");
		synchronized (JAMMED) {
			JAMMED.removeIf(r -> r.get() == null || r.get() == part);
		}
	}

	public static void clear(CranePartEntity part) {
		synchronized (JAMMED) {
			JAMMED.removeIf(r -> r.get() == null || r.get() == part);
		}
		part.getPersistentData().remove(NBT);
		part.setWreck(false);
	}

	/**
	 * No ammunition: the turret stays where it is, as it is turned, without an owner. P5: it goes on weighing on its ship -
	 * {@code mass} kg whose centre was built at {@code rel} from the pivot, {@code blocks} blocks at activation - under the
	 * ring's key, said here at once and then every server tick (the guns are back in the shipyard: not in this).
	 */
	public static void jam(ServerLevel level, BlockPos ring, CranePartEntity part, double yaw, List<AABB> glue, double mass, double[] rel, int blocks) {
		CompoundTag t = mark(part, JAM, ring, VsPhysics.shipId(VsPhysics.shipAt(level, ring)), yaw, glue);
		if (mass > 0.0 && rel != null && rel.length >= 3 && blocks > 0) {
			t.putDouble("BMass", mass);
			t.putDouble("BRelX", rel[0]);
			t.putDouble("BRelY", rel[1]);
			t.putDouble("BRelZ", rel[2]);
			t.putInt("BBlocks", blocks);
			synchronized (JAMMED) {
				JAMMED.add(new WeakReference<>(part));
			}
			sayJammed(part);
		}
		part.setOwner(null);
		LOG.info("[turret] ring {} destroyed by fire, no ammunition in the turret: jammed where it stands (part {})", ring.toShortString(), part.getUUID());
	}

	/**
	 * The ammunition went off: the turret leaves its ship (pose from the shipyard into the world) and is thrown.
	 * {@code seed} picks the direction it is thrown sideways and the axis it tumbles about.
	 */
	public static void blowOff(ServerLevel level, BlockPos ring, CranePartEntity part, double yaw, List<AABB> glue, long seed) {
		Object ship = VsPhysics.shipAt(level, ring);
		CompoundTag t = mark(part, BLOWN, ring, VsPhysics.shipId(ship), yaw, glue);
		TurretBallastLoad.drop(level, ring, ring.asLong());   // P5: it leaves the ship - no weight of it stays behind
		part.setOwner(null);
		Vec3 anchor = part.position();
		double[] q = part.rotation();
		if (ship != null) {
			// the part's pivot centre and its rotation, from the shipyard into the world
			Vec3 centre = VsPhysics.pointToWorld(ship, anchor.add(0.5, 0.5, 0.5), false);
			org.joml.Quaterniond sq = VsPhysics.rotation(ship);
			if (centre != null && sq != null) {
				anchor = centre.subtract(0.5, 0.5, 0.5);
				q = CraneRigMath.normalize(CraneRigMath.mul(new double[] {sq.w, sq.x, sq.y, sq.z}, q));
			}
		}
		java.util.Random r = new java.util.Random(seed);
		double dir = r.nextDouble() * Math.PI * 2.0;
		t.putBoolean("Fly", true);
		t.putDouble("Vx", Math.cos(dir) * THROW_SIDE);
		t.putDouble("Vy", THROW_UP);
		t.putDouble("Vz", Math.sin(dir) * THROW_SIDE);
		t.putDouble("Ax", Math.cos(dir + 1.3));
		t.putDouble("Az", Math.sin(dir + 1.3));
		t.putInt("Age", 0);
		part.snapPose(anchor, q);
		synchronized (FLYING) {
			FLYING.add(new WeakReference<>(part));
		}
		LOG.info("[turret] turret of ring {} blown off (part {}), thrown from {}", ring.toShortString(), part.getUUID(), anchor);
	}

	/** The wreck of kind {@code kind} that belongs to the ring at {@code ring} (same ship, same cell), within reach; null: none. */
	@Nullable
	public static CranePartEntity find(ServerLevel level, BlockPos ring, int kind) {
		Object ship = VsPhysics.shipAt(level, ring);
		long shipId = VsPhysics.shipId(ship);
		Vec3 here = Vec3.atCenterOf(ring);
		Vec3 world = ship == null ? here : VsPhysics.pointToWorld(ship, here, false);
		List<CranePartEntity> near = new ArrayList<>(level.getEntitiesOfClass(CranePartEntity.class, new AABB(here, here).inflate(REACH)));
		if (world != null && ship != null) {
			near.addAll(level.getEntitiesOfClass(CranePartEntity.class, new AABB(world, world).inflate(REACH)));
		}
		for (CranePartEntity p : near) {
			CompoundTag t = marker(p);
			if (p.isAlive() && t != null && t.getInt("Kind") == kind && t.getLong("Ring") == ring.asLong() && t.getLong("Ship") == shipId) {
				return p;
			}
		}
		return null;
	}

	// ---- review M9: no wreck is ever lost -----------------------------------------------------------------------------------

	/**
	 * A click on a part whose synced wreck flag is set. Client: true for a wrench in the main hand (the click is sent; the
	 * marker itself lives on the server). Server: a wreck (jammed or blown off, at rest) is taken apart one step per click - a held use
	 * repeats every 4 ticks, {@link TurretCookoff#REATTACH_CLICKS} steps, progress kept as for putting it back - and at
	 * the last step drops as items: every block by its own loot table, what its storages hold, its glue is gone. This is
	 * the way out for every wreck its ring cannot take back (the ship was stored and has a new id, the wreck lies out of
	 * reach, the ring's place is gone). False: not a wrench, or not a wreck - Create's own click.
	 */
	public static boolean wrenchOnWreck(CranePartEntity part, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
		if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || !com.simibubi.create.AllItems.WRENCH.isIn(player.getItemInHand(hand))) {
			return false;
		}
		if (!(part.level() instanceof ServerLevel level)) {
			return true;   // the caller saw the synced wreck flag; the server decides the rest
		}
		CompoundTag t = marker(part);
		if (t == null || !part.isAlive()) {
			return false;
		}
		if (t.getBoolean("Fly")) {
			player.displayClientMessage(TurretAssembler.msg("wreck_flying"), true);
			return true;
		}
		int step = TurretCookoff.reattachStep(t.getInt("Scrap"), t.getLong("ScrapAt"), level.getGameTime());
		t.putInt("Scrap", step);
		t.putLong("ScrapAt", level.getGameTime());
		if (step < TurretCookoff.REATTACH_CLICKS) {
			player.displayClientMessage(TurretAssembler.msg("scrapping", step * 100 / TurretCookoff.REATTACH_CLICKS), true);
			return true;
		}
		int n = scrap(level, part, player.position());
		player.displayClientMessage(TurretAssembler.msg("scrapped", n), true);
		return true;
	}

	/** The wreck as items at {@code at}; the entity is gone. Returns how many blocks it was. */
	public static int scrap(ServerLevel level, CranePartEntity part, Vec3 at) {
		com.simibubi.create.content.contraptions.Contraption c = part.getContraption();
		int n = 0;
		if (c != null) {
			for (BlockPos cell : new ArrayList<>(TurretStorageDrops.storages(part).keySet())) {
				TurretStorageDrops.spill(level, part, cell, at);
			}
			BlockPos where = BlockPos.containing(at);
			for (net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo info : c.getBlocks().values()) {
				if (info.state().isAir()) {
					continue;
				}
				n++;
				for (net.minecraft.world.item.ItemStack drop : net.minecraft.world.level.block.Block.getDrops(info.state(), level, where, null)) {
					net.minecraft.world.Containers.dropItemStack(level, at.x, at.y, at.z, drop);
				}
			}
		}
		LOG.info("[turret] wreck (part {}) taken apart into items at {}: {} blocks", part.getUUID(), at, n);
		dropLoad(part);   // P5: in this call, not when the word runs out
		clear(part);
		part.discard();
		return n;
	}

	/**
	 * Before a ship is captured (stored, copied): every wreck still in that ship's shipyard - a turret jammed where it
	 * stood - goes back as blocks, as built, at its ring's place, so it is stored as part of the hull and not as an
	 * entity that could never be taken back (the ship gets a new id). A wreck that was blown off lies in the world, not
	 * on the ship: it stays there and can be taken apart with a wrench. Returns how many were put back.
	 */
	public static int settleForCapture(@Nullable ServerLevel yardLevel, @Nullable Object ship, @Nullable AABB yardAabb) {
		if (yardLevel == null || ship == null || yardAabb == null) {
			return 0;
		}
		long shipId = VsPhysics.shipId(ship);
		int n = 0;
		for (CranePartEntity p : yardLevel.getEntitiesOfClass(CranePartEntity.class, yardAabb.inflate(16.0))) {
			CompoundTag t = marker(p);
			if (t == null || !p.isAlive() || t.getBoolean("Fly") || t.getLong("Ship") != shipId || t.getInt("Kind") != JAM) {
				continue;
			}
			try {
				BlockPos ring = BlockPos.of(t.getLong("Ring"));
				List<AABB> g = glue(p);
				dropLoad(p);   // P5: its blocks are about to be mass in the shipyard again - never both
				clear(p);
				TurretAssembler.disassemble(yardLevel, ring, p, g, List.of(), true);
				n++;
			} catch (RuntimeException e) {
				LOG.error("[turret] putting a jammed turret back before its ship is captured failed (part {})", p.getUUID(), e);
			}
		}
		if (n > 0) {
			LOG.info("[turret] {} jammed turret(s) put back as blocks before the ship {} is captured", n, shipId);
		}
		return n;
	}

	// ---- the flight -------------------------------------------------------------------------------------------------------

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		List<CranePartEntity> jammed = new ArrayList<>();
		synchronized (JAMMED) {
			for (Iterator<WeakReference<CranePartEntity>> it = JAMMED.iterator(); it.hasNext();) {
				CranePartEntity p = it.next().get();
				if (p == null || !p.isAlive() || marker(p) == null) {
					it.remove();
				} else {
					jammed.add(p);
				}
			}
		}
		for (CranePartEntity p : jammed) {
			try {
				sayJammed(p);
			} catch (RuntimeException e) {
				LOG.warn("[turret] a jammed turret's weight could not be said this tick (part {})", p.getUUID(), e);
			}
		}
		List<CranePartEntity> now = new ArrayList<>();
		synchronized (FLYING) {
			for (Iterator<WeakReference<CranePartEntity>> it = FLYING.iterator(); it.hasNext();) {
				CranePartEntity p = it.next().get();
				if (p == null || !p.isAlive() || !flying(p)) {
					it.remove();
				} else {
					now.add(p);
				}
			}
		}
		for (CranePartEntity p : now) {
			try {
				step(p);
			} catch (RuntimeException e) {
				LOG.warn("[turret] a blown-off turret's flight failed; it stays where it is", e);
				marker(p).putBoolean("Fly", false);
			}
		}
	}

	private static void step(CranePartEntity p) {
		if (!(p.level() instanceof ServerLevel level)) {
			return;
		}
		CompoundTag t = p.getPersistentData().getCompound(NBT);
		Vec3 v = new Vec3(t.getDouble("Vx"), t.getDouble("Vy"), t.getDouble("Vz"));
		Vec3 at = p.position(), next = at.add(v);
		int age = t.getInt("Age") + 1;
		BlockPos cell = BlockPos.containing(next.x + 0.5, next.y + 0.5, next.z + 0.5);
		boolean stop = age > MAX_FLIGHT_TICKS || !level.isLoaded(cell) || next.y < level.getMinBuildHeight();
		if (!stop && v.y < 0.0) {
			BlockState s = level.getBlockState(cell);
			stop = !s.isAir() && !s.getCollisionShape(level, cell).isEmpty();
		}
		if (stop) {
			// it stays where it was a tick ago (not inside what stopped it), as it is turned
			t.putBoolean("Fly", false);
			p.snapPose(at, p.rotation());
			level.getChunkSource().broadcast(p, new ClientboundTeleportEntityPacket(p));
			LOG.info("[turret] blown-off turret (part {}) came to rest at {} after {} ticks", p.getUUID(), at, age);
			return;
		}
		double[] q = CraneRigMath.normalize(CraneRigMath.mul(CraneRigMath.axisAngle(t.getDouble("Ax"), 0.0, t.getDouble("Az"), SPIN_DEG), p.rotation()));
		t.putDouble("Vx", v.x * DRAG);
		t.putDouble("Vy", v.y - GRAVITY);
		t.putDouble("Vz", v.z * DRAG);
		t.putInt("Age", age);
		p.beforePose();
		p.setPose(next, q);
		// the part entity is tracked once a second (it normally never moves by itself): told every tick while it flies
		level.getChunkSource().broadcast(p, new ClientboundTeleportEntityPacket(p));
	}

	/** A wreck that was still flying when the world was saved goes on falling when it comes back. */
	@SubscribeEvent
	public static void onEntityJoin(EntityJoinLevelEvent event) {
		if (!event.getLevel().isClientSide() && event.getEntity() instanceof CranePartEntity p && marker(p) != null) {
			p.setWreck(true);   // the synced flag is not saved; the marker is
			if (flying(p)) {
				synchronized (FLYING) {
					FLYING.add(new WeakReference<>(p));
				}
			}
			if (ballast(p)[0] > 0.0) {
				// P5: a turret jammed on its ship carries weight for it again after a reload
				synchronized (JAMMED) {
					JAMMED.removeIf(r -> r.get() == null || r.get() == p);
					JAMMED.add(new WeakReference<>(p));
				}
			}
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		synchronized (FLYING) {
			FLYING.clear();
		}
		synchronized (JAMMED) {
			JAMMED.clear();
		}
	}
}
