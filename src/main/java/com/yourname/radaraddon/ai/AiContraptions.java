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
 */
public final class AiContraptions {
	private AiContraptions() {}

	static final String DIR = "/data/radaraddon/ai_contraptions/";
	static final long CHECK = 200;
	static final double SAME_SPOT = .75;

	private static final Map<String, List<CompoundTag>> ROWS = new HashMap<>();
	private static final Map<Long, Long> NEXT = new HashMap<>();
	private static final Map<Long, Boolean> LOGGED = new HashMap<>();
	private static final Map<Long, String> NOTED = new HashMap<>();
	private static final Map<Long, Long> STRIP_NEXT = new HashMap<>();
	/** Entity types this class ever puts on a hull (every ai_contraptions file holds only these). */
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

	/**
	 * A TAOV AI hull whose current blueprint has no moving parts: take off any we put on it under an earlier blueprint (TAOV pools
	 * hulls and reuses the id; user 10-25 log: FV-80 flaps on noxes hulls 344 / 156). TAOV blueprints hold no entities, so such a
	 * contraption on an AI hull can only be ours. Checked every CHECK ticks per hull.
	 */
	public static void strip(Object level, long sid, String name) {
		if (!(level instanceof ServerLevel l) || sid <= 0 || name == null || name.isEmpty()) return;
		if (!rows("default-" + name + ".nbt").isEmpty()) return;
		long now = l.getGameTime();
		Long next = STRIP_NEXT.get(sid);
		if (next != null && now < next && next - now <= CHECK) return;
		if (STRIP_NEXT.size() > 256) STRIP_NEXT.clear();
		STRIP_NEXT.put(sid, now + CHECK);
		try {
			Object ship = VsPhysics.shipById(l, sid);
			AABB yardBox = ship == null ? null : VS2ReflectionHelper.getShipyardAABB(ship);
			if (yardBox == null) return;
			ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, l);
			if (yard == null) yard = l;
			int removed = 0;
			for (Entity e : yard.getEntities((Entity) null, yardBox.inflate(8))) {
				ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
				if (key == null) continue;
				String type = key.toString();
				for (String t : TYPES) {
					if (t.equals(type)) {
						e.discard();
						removed++;
						break;
					}
				}
			}
			if (removed > 0) RadarAddonMod.LOGGER.info("AI contraptions: {} moving part(s) taken off ship {} (now {})", removed, sid, name);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("AI contraptions on ship {} ({}) not stripped: {}", sid, name, t.toString());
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
		int added = 0, there = 0, refused = 0;
		for (CompoundTag row : rows) {
			Vec3 at = new Vec3(o.getX() + row.getDouble("x"), o.getY() + row.getDouble("y"), o.getZ() + row.getDouble("z"));
			CompoundTag tag = row.getCompound("entity").copy();
			String type = tag.getString("id");
			if (has(present, type, at)) {
				there++;
				continue;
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
			if (yard.addFreshEntity(e)) added++;
			else refused++;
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

	private static boolean has(List<Entity> present, String type, Vec3 at) {
		for (Entity e : present) {
			ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
			if (key != null && key.toString().equals(type) && e.position().distanceToSqr(at) < SAME_SPOT * SAME_SPOT) return true;
		}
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
