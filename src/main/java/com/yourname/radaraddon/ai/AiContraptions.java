package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Moving parts of a TAOV AI blueprint, put back on spawned hulls (user 10-25: "原机的动态结构没有保存下来", the FV-80's control
 * surfaces). TAOV saves blocks only; an assembled ControlCraft flap is an entity. tools/ai/vmod_contraptions.py pulls the flap
 * contraption entities out of the aircraft's VMod schematic into data/radaraddon/ai_contraptions/&lt;namespace&gt;-&lt;name&gt;.nbt, placed in the
 * TAOV blueprint frame (origin = the ai_schematic block). When AiFarKeep sees a TAOV AI manager of that blueprint, a hull missing
 * them gets each one spawned at ai_schematic + its offset, anchored there; the flap entity finds its controller block through its
 * ControllerRelative as after any chunk load. Checked every CHECK ticks per hull. Top-level class, no lambdas.
 * <p>
 * User 11-08 (spark FbogwVWBFr): one jh17 hull carried 2442 flap contraptions, 36 more a minute (6 rows every 200 ticks), and
 * Create's ContraptionCollider on them (each against all the others) took the server from 36 to 110 ms a tick. The old
 * "already on" test wanted a flap within SAME_SPOT of its row's spot, which a placed flap evidently is not, so every check added
 * the whole set again. Now a hull counts as having a row's flap when it carries as many contraptions of that type as the
 * blueprint has rows of it, wherever they sit; surplus copies of OUR types beyond that count (only on hulls whose blueprint has
 * such rows) are discarded, nearest-to-a-row kept; and no hull gets more than BUDGET_SETS sets in a server session.
 */
public final class AiContraptions {
	private AiContraptions() {}

	static final String DIR = "/data/radaraddon/ai_contraptions/";
	static final long CHECK = 200;
	static final double SAME_SPOT = .75;
	/** Whole sets of moving parts one hull may be given per server session (a lost set is put back once more, never a stream). */
	static final int BUDGET_SETS = 2;

	private static final Map<String, List<CompoundTag>> ROWS = new HashMap<>();
	private static final Map<Long, Long> NEXT = new HashMap<>();
	private static final Map<Long, Boolean> LOGGED = new HashMap<>();
	private static final Map<Long, String> NOTED = new HashMap<>();
	private static final Map<Long, Integer> SPAWNED = new HashMap<>();
	/** Entity types this class puts on a hull (every ai_contraptions file holds only these): only these are ever de-duplicated. */
	static final String[] TYPES = {"vscontrolcraft:flap_contraption"};

	/** AiFarKeep.keepFromManager: a TAOV AI manager of blueprint `name` (default namespace) is alive on hull `sid`. */
	public static void ensure(Object level, long sid, String name) {
		if (!(level instanceof ServerLevel l) || sid <= 0 || name == null || name.isEmpty()) return;
		List<CompoundTag> rows = rows("default-" + name + ".nbt");
		if (rows.isEmpty()) return;
		long now = l.getGameTime();
		Long next = NEXT.get(sid);
		if (next != null && now < next && next - now <= CHECK) return; // (a world switch can move game time back)
		if (NEXT.size() > 256) NEXT.clear();
		NEXT.put(sid, now + CHECK);
		try {
			restore(l, sid, name, rows);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("AI contraptions for {} on ship {} not restored: {}", name, sid, t.toString());
		}
	}

	private static void restore(ServerLevel l, long sid, String name, List<CompoundTag> rows) {
		Object ship = VsPhysics.shipById(l, sid);
		AABB yardBox = ship == null ? null : VS2ReflectionHelper.getShipyardAABB(ship);
		if (yardBox == null) {
			note(sid, name, "no shipyard box yet");
			return;
		}
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, l);
		if (yard == null) yard = l;
		AiSchematicFinder finder = new AiSchematicFinder(yard, sid);
		ExistingBlockEntities.forEachBox(yard, (int) Math.floor(yardBox.minX) - 1, (int) Math.floor(yardBox.minY) - 1, (int) Math.floor(yardBox.minZ) - 1,
				(int) Math.ceil(yardBox.maxX) + 1, (int) Math.ceil(yardBox.maxY) + 1, (int) Math.ceil(yardBox.maxZ) + 1, finder);
		if (finder.origin == null) {
			note(sid, name, "no taov_core:ai_schematic block on the hull");
			return;
		}
		BlockPos o = finder.origin;
		List<Entity> present = yard.getEntities((Entity) null, yardBox.inflate(8));
		int dropped = dropSurplus(present, rows, o);
		if (dropped > 0) RadarAddonMod.LOGGER.warn("AI contraptions: {} surplus moving part(s) taken off ship {} ({} expected)", dropped, sid, rows.size());
		int spawned = SPAWNED.getOrDefault(sid, 0);
		int added = 0, there = 0, refused = 0;
		Map<String, Integer> onHull = countTypes(present);
		for (CompoundTag row : rows) {
			Vec3 at = new Vec3(o.getX() + row.getDouble("x"), o.getY() + row.getDouble("y"), o.getZ() + row.getDouble("z"));
			CompoundTag tag = row.getCompound("entity").copy();
			String type = tag.getString("id");
			int left = onHull.getOrDefault(type, 0);
			if (left > 0) {   // one of this type already on the hull answers for this row, wherever it sits
				onHull.put(type, left - 1);
				there++;
				continue;
			}
			if (spawned >= BUDGET_SETS * rows.size()) {
				note(sid, name, "spawn budget used up (" + spawned + " parts this session); not adding more");
				break;
			}
			tag.remove("UUID");
			tag.remove("Passengers");
			ListTag pos = new ListTag();
			pos.add(DoubleTag.valueOf(at.x));
			pos.add(DoubleTag.valueOf(at.y));
			pos.add(DoubleTag.valueOf(at.z));
			tag.put("Pos", pos);
			ListTag motion = new ListTag();
			for (int i = 0; i < 3; i++) motion.add(DoubleTag.valueOf(0));
			tag.put("Motion", motion);
			if (tag.contains("Contraption", Tag.TAG_COMPOUND)) {
				// A bearing-type contraption sits at its anchor + 0.5: the anchor is the entity's block here, not the VMod save's.
				CompoundTag anchor = new CompoundTag();
				anchor.putInt("X", (int) Math.floor(at.x));
				anchor.putInt("Y", (int) Math.floor(at.y));
				anchor.putInt("Z", (int) Math.floor(at.z));
				tag.getCompound("Contraption").put("Anchor", anchor);
			}
			Entity e = EntityType.loadEntityRecursive(tag, yard, AiContraptionPlace.INSTANCE);
			if (e == null) {
				refused++;
				continue;
			}
			e.moveTo(at.x, at.y, at.z, e.getYRot(), e.getXRot());
			if (yard.addFreshEntity(e)) {
				added++;
				spawned++;
			} else refused++;
		}
		if (added > 0) {
			if (SPAWNED.size() > 256) SPAWNED.clear();
			SPAWNED.put(sid, spawned);
		}
		if (added == 0) note(sid, name, there + " of " + rows.size() + " already on, " + refused + " refused by the game");
		if (added > 0 && LOGGED.put(sid, Boolean.TRUE) == null) {
			if (LOGGED.size() > 256) LOGGED.clear();
			RadarAddonMod.LOGGER.info("AI contraptions: {} moving part(s) of {} put back on ship {}", added, name, sid);
		}
	}

	/** Once per hull: why nothing was put back (user 10-25 log had no line either way). */
	private static void note(long sid, String name, String why) {
		if (NOTED.size() > 256) NOTED.clear();
		if (!why.equals(NOTED.put(sid, why))) RadarAddonMod.LOGGER.info("AI contraptions of {} on ship {}: {}", name, sid, why);
	}

	private static String typeOf(Entity e) {
		ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
		return key == null ? "" : key.toString();
	}

	/** Entities on the hull by type id. */
	static Map<String, Integer> countTypes(List<Entity> present) {
		Map<String, Integer> out = new HashMap<>();
		for (Entity e : present) {
			String t = typeOf(e);
			Integer n = out.get(t);
			out.put(t, n == null ? 1 : n + 1);
		}
		return out;
	}

	/**
	 * Copies beyond the blueprint's count of a type we put on hulls (vscontrolcraft:flap_contraption): for each row the nearest
	 * not yet kept is kept, the rest are discarded. Discarding a contraption entity takes only that copy (each holds its own
	 * blocks; the flap block stays). Returns how many were discarded.
	 */
	static int dropSurplus(List<Entity> present, List<CompoundTag> rows, BlockPos o) {
		Map<String, List<Entity>> byType = new HashMap<>();
		for (Entity e : present) {
			String t = typeOf(e);
			if (!ours(t)) continue;
			List<Entity> list = byType.get(t);
			if (list == null) byType.put(t, list = new ArrayList<>());
			list.add(e);
		}
		int dropped = 0;
		for (Map.Entry<String, List<Entity>> en : byType.entrySet()) {
			List<Entity> copies = en.getValue();
			List<Vec3> spots = new ArrayList<>();
			for (CompoundTag row : rows)
				if (en.getKey().equals(row.getCompound("entity").getString("id")))
					spots.add(new Vec3(o.getX() + row.getDouble("x"), o.getY() + row.getDouble("y"), o.getZ() + row.getDouble("z")));
			if (spots.isEmpty() || copies.size() <= spots.size()) continue;
			boolean[] keep = new boolean[copies.size()];
			for (Vec3 at : spots) {
				int best = -1;
				double bd = Double.MAX_VALUE;
				for (int i = 0; i < copies.size(); i++) {
					if (keep[i]) continue;
					double d = copies.get(i).position().distanceToSqr(at);
					if (d < bd) { bd = d; best = i; }
				}
				if (best >= 0) keep[best] = true;
			}
			for (int i = 0; i < copies.size(); i++) {
				if (keep[i]) continue;
				copies.get(i).discard();
				dropped++;
			}
		}
		if (dropped > 0) {
			List<Entity> alive = new ArrayList<>(present.size());
			for (Entity e : present) if (!e.isRemoved()) alive.add(e);
			present.clear();
			present.addAll(alive);
		}
		return dropped;
	}

	private static boolean ours(String type) {
		for (String t : TYPES) if (t.equals(type)) return true;
		return false;
	}

	/** The rows of one blueprint, read once from the jar (empty when the blueprint has no moving parts). */
	static List<CompoundTag> rows(String file) {
		List<CompoundTag> cached = ROWS.get(file);
		if (cached != null) return cached;
		List<CompoundTag> out = new ArrayList<>();
		try (InputStream in = AiContraptions.class.getResourceAsStream(DIR + file)) {
			if (in != null) {
				CompoundTag root = NbtIo.readCompressed(in);
				ListTag list = root.getList("entities", Tag.TAG_COMPOUND);
				for (int i = 0; i < list.size(); i++) out.add(list.getCompound(i));
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("AI contraptions {}: {}", file, t.toString());
		}
		ROWS.put(file, out);
		return out;
	}
}
