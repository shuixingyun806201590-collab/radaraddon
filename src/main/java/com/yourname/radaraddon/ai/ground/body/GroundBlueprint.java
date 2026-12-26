package com.yourname.radaraddon.ai.ground.body;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * GV-3 L9: one generated AI tank blueprint ({@code data/radaraddon/ground_blueprints/<name>.nbt}, vanilla structure
 * format written by tools/ai/ground_blueprint.py) plus its {@code gv} meta: turret / core / gun-mount cells, the super
 * glue boxes that make the turret one Create structure, and the hull-clearance elevation table. Nose = south (+z).
 * Unknown block ids (e.g. {@code ground_ai_core} before GV-1 is merged) read as air. Top-level class.
 */
public final class GroundBlueprint {
	static final String DIR = "/data/radaraddon/ground_blueprints/";
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

	public final String name;
	public final List<BlockPos> positions;
	public final List<BlockState> states;
	/** BE data per block (null = none), e.g. the CBC cannon blocks' Connections. */
	public final List<CompoundTag> data;
	public final BlockPos size;
	public final BlockPos tel;
	public final BlockPos mount;
	public final BlockPos core;
	/** Inclusive block boxes {x0, y0, z0, x1, y1, z1}. */
	public final List<int[]> glue;
	public final double[] depression;
	public final int profileStep;
	public final double elevMin, elevMax;
	/** GV-15: {@code gv.kind} — "cbc" (default: the CBC turret on an ordinance_tel / TAOV mount) or "rcws" (the IFV: heavy RCWS at {@code tel}). */
	public final String kind;
	/** GV-16: {@code gv.comAll} height (m over the ground under the tracks / tyres; 0 = not in the meta): where TAOV puts the ship's centre. */
	public final double comHeight;

	private GroundBlueprint(String name, List<BlockPos> positions, List<BlockState> states, List<CompoundTag> data,
			BlockPos size, BlockPos tel, BlockPos mount, BlockPos core, List<int[]> glue, double[] depression,
			int profileStep, double elevMin, double elevMax, String kind, double comHeight) {
		this.name = name;
		this.comHeight = comHeight;
		this.kind = kind == null || kind.isEmpty() ? "cbc" : kind;
		this.positions = Collections.unmodifiableList(positions);
		this.states = Collections.unmodifiableList(states);
		this.data = Collections.unmodifiableList(data);
		this.size = size;
		this.tel = tel;
		this.mount = mount;
		this.core = core;
		this.glue = Collections.unmodifiableList(glue);
		this.depression = depression;
		this.profileStep = profileStep;
		this.elevMin = elevMin;
		this.elevMax = elevMax;
	}

	/** Reads a bundled blueprint; null (logged) when missing or malformed. */
	@Nullable
	public static GroundBlueprint load(ServerLevel level, String name) {
		try (InputStream in = GroundBlueprint.class.getResourceAsStream(DIR + name + ".nbt")) {
			if (in == null) {
				LOG.warn("[GV-3] blueprint {} missing from the jar", name);
				return null;
			}
			return parse(level, name, NbtIo.readCompressed(in));
		} catch (Exception e) {
			LOG.warn("[GV-3] blueprint {} unreadable", name, e);
			return null;
		}
	}

	@Nullable
	static GroundBlueprint parse(ServerLevel level, String name, CompoundTag root) {
		CompoundTag gv = root.getCompound("gv");
		if (gv.isEmpty() || gv.getInt("version") != 1) {
			LOG.warn("[GV-3] blueprint {} has no gv meta v1", name);
			return null;
		}
		ListTag palette = root.getList("palette", Tag.TAG_COMPOUND);
		List<BlockState> pal = new ArrayList<>();
		for (int i = 0; i < palette.size(); i++) {
			pal.add(NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), palette.getCompound(i)));
		}
		ListTag blocks = root.getList("blocks", Tag.TAG_COMPOUND);
		List<BlockPos> pos = new ArrayList<>();
		List<BlockState> st = new ArrayList<>();
		List<CompoundTag> nbt = new ArrayList<>();
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompound(i);
			int idx = b.getInt("state");
			if (idx < 0 || idx >= pal.size()) {
				continue;
			}
			BlockState s = pal.get(idx);
			if (s.isAir()) {
				LOG.warn("[GV-3] blueprint {}: block {} not registered, left out", name,
						palette.getCompound(idx).getString("Name"));
				continue;
			}
			pos.add(ints(b.getList("pos", Tag.TAG_INT)));
			st.add(s);
			nbt.add(b.contains("nbt", Tag.TAG_COMPOUND) ? b.getCompound("nbt") : null);
		}
		ListTag g = gv.getList("glue", Tag.TAG_LIST);
		List<int[]> glue = new ArrayList<>();
		for (int i = 0; i < g.size(); i++) {
			ListTag box = (ListTag) g.get(i);
			if (box.size() == 6) {
				glue.add(new int[] {box.getInt(0), box.getInt(1), box.getInt(2), box.getInt(3), box.getInt(4), box.getInt(5)});
			}
		}
		ListTag dep = gv.getList("depression", Tag.TAG_FLOAT);
		double[] depression = new double[dep.size()];
		for (int i = 0; i < dep.size(); i++) {
			depression[i] = dep.getFloat(i);
		}
		ListTag com = gv.getList("comAll", Tag.TAG_FLOAT);
		return new GroundBlueprint(name, pos, st, nbt, ints(root.getList("size", Tag.TAG_INT)),
				ints(gv.getList("tel", Tag.TAG_INT)), ints(gv.getList("mount", Tag.TAG_INT)), ints(gv.getList("core", Tag.TAG_INT)),
				glue, depression, Math.max(1, gv.getInt("profileStep")), gv.getFloat("elevMin"), gv.getFloat("elevMax"), gv.getString("kind"),
				com.size() == 3 ? com.getFloat(1) : 0.0);
	}

	/** GV-15: the IFV blueprint — a heavy RCWS at {@code tel}, no CBC turret to glue or assemble. */
	public boolean rcws() {
		return "rcws".equals(kind);
	}

	public boolean stalker() { return "s50".equals(name) && "stalker".equals(kind); }

	public boolean unarmed() { return "unarmed".equals(kind); }

	/** Imported Guards tanks use the original hull orientation even after their guns are enabled. */
	public boolean guardTank() { return "n1000".equals(name) || "n54".equals(name) || "n90m".equals(name) || "z90m".equals(name); }

	/** Imported hulls retain their original core-facing block orientation. */
	public double localHeading() {
		if (unarmed() || guardTank() || stalker()) {
			int i = positions.indexOf(core);
			if (i >= 0 && states.get(i).hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING))
				return states.get(i).getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING).toYRot();
		}
		return 0.0;
	}

	private static BlockPos ints(ListTag l) {
		return l.size() == 3 ? new BlockPos(l.getInt(0), l.getInt(1), l.getInt(2)) : BlockPos.ZERO;
	}
}
