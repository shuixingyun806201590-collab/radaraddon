package com.yourname.radaraddon.limb;

import com.simibubi.create.content.contraptions.BlockMovementChecks;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.crane.rig.CranePartContraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.cannon.lance.LanceLayout;
import com.yourname.radaraddon.cannon.lance.LanceModuleBlock;
import com.yourname.radaraddon.cannon.lance.LanceModuleKind;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * LIMB-1 / LIMB-2, server: turns the limb in front of a limb base into part entities (the flat crane's
 * {@link CranePartEntity}, PL-013 / TK-013 - no VS ship, no VS joint) and puts it back. Same order as the crane assembler
 * (RIG-1): read the cells and lay the limb out ({@link LimbChain} over {@link LimbWorldCells}; any error: tell the
 * player, the world is untouched), every part captures its own blocks, only then every part removes them, one part
 * entity per moving segment owned by the base, at rest (its anchor block: {@link LimbKinematics#anchorCell}).
 * Top-level class.
 */
public final class LimbAssembler {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

	private LimbAssembler() {}

	static Component msg(String key, Object... args) {
		return Component.translatable("message.radaraddon.limb_base." + key, args);
	}

	/** World position of limb cell (k along, a right, b up) of the base at {@code base} facing {@code facing}. */
	static BlockPos at(BlockPos base, Direction facing, int k, int a, int b) {
		return base.relative(facing, k).relative(facing.getClockWise(), a).above(b);
	}

	/** Kind of a world cell ({@link LimbChain} codes) for a limb facing {@code facing}. */
	static int cell(ServerLevel level, BlockPos p, Direction facing) {
		if (!level.isLoaded(p)) {
			return LimbChain.END;
		}
		BlockState st = level.getBlockState(p);
		if (st.isAir() || st.getBlock() instanceof LimbBaseBlock || st.getDestroySpeed(level, p) < 0.0F
				|| !BlockMovementChecks.isMovementNecessary(st, level, p) || !BlockMovementChecks.isMovementAllowed(st, level, p)) {
			return LimbChain.END;
		}
		if (st.getBlock() instanceof LimbHingeBlock) {
			return LimbJointBlock.along(st, facing) ? LimbChain.JOINT : LimbChain.BAD_JOINT;
		}
		return LimbChain.BLOCK;
	}

	/** LIMB-8b: how far out of its hinge's cross-section a glued decoration may reach (cells). */
	static final int GLUE_SIDE = 4;

	/**
	 * LIMB-8b (user 11-18: decorations outside a joint's cross-section): blocks stuck on with Create's super glue (its own
	 * isGlued rule) go with the segment they are glued to - within the segment's own slices ({@code k0} = its hinge's ..
	 * {@code k1}) and {@link #GLUE_SIDE} cells of its cross-section; never a cell in {@code taken} (another segment, the
	 * fixed cells, the base), a joint or a block that cannot move (#cell). Added to {@code cells} and {@code taken}.
	 */
	static void glued(ServerLevel level, BlockPos base, Direction facing, List<BlockPos> cells, int[] hinge, int k1, Set<BlockPos> taken) {
		int k0 = hinge[0], a0 = hinge[1], b0 = hinge[2], n = hinge[3];
		Direction r = facing.getClockWise();
		Set<SuperGlueEntity> cache = new HashSet<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>(cells);
		while (!q.isEmpty() && cells.size() <= LimbChain.MAX_BLOCKS) {
			BlockPos p = q.poll();
			for (Direction d : Direction.values()) {
				BlockPos t = p.relative(d);
				if (taken.contains(t)) {
					continue;
				}
				int dx = t.getX() - base.getX(), dy = t.getY() - base.getY(), dz = t.getZ() - base.getZ();
				int k = dx * facing.getStepX() + dz * facing.getStepZ(), a = dx * r.getStepX() + dz * r.getStepZ();
				if (k < k0 || k > k1 || a < a0 - GLUE_SIDE || a >= a0 + n + GLUE_SIDE || dy < b0 - GLUE_SIDE || dy >= b0 + n + GLUE_SIDE
						|| cell(level, t, facing) != LimbChain.BLOCK || !SuperGlueEntity.isGlued(level, p, d, cache)) {
					continue;
				}
				taken.add(t);
				cells.add(t);
				q.add(t);
			}
		}
	}

	/** The super glue between blocks of {@code cells} (segment {@code seg}) not counted yet: into {@code found}. */
	static void glueOf(ServerLevel level, List<BlockPos> cells, int seg, LinkedHashMap<SuperGlueEntity, Integer> found) {
		Set<BlockPos> in = new HashSet<>(cells);
		Set<SuperGlueEntity> g = new HashSet<>();
		for (BlockPos p : cells) {
			for (Direction d : Direction.values()) {
				if (in.contains(p.relative(d))) {
					SuperGlueEntity.isGlued(level, p, d, g);
				}
			}
		}
		for (SuperGlueEntity e : g) {
			found.putIfAbsent(e, seg);
		}
	}

	/** The glue found as boxes relative to the base, {segment, box}; the glue entities leave the world (the base keeps them). */
	static List<double[]> takeGlue(BlockPos base, LinkedHashMap<SuperGlueEntity, Integer> found) {
		List<double[]> out = new ArrayList<>();
		for (Map.Entry<SuperGlueEntity, Integer> e : found.entrySet()) {
			AABB b = e.getKey().getBoundingBox().move(-base.getX(), -base.getY(), -base.getZ());
			out.add(new double[] {e.getValue(), b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ});
			e.getKey().discard();
		}
		return out;
	}

	/** Glue boxes {segment, box} (relative to the base) back into the world, those of segment {@code seg} only (-1: all). */
	static int putGlue(ServerLevel level, BlockPos base, List<double[]> glue, int seg) {
		int n = 0;
		for (double[] g : glue) {
			if (seg < 0 || (int) g[0] == seg) {
				level.addFreshEntity(new SuperGlueEntity(level, new AABB(g[1], g[2], g[3], g[4], g[5], g[6]).move(base.getX(), base.getY(), base.getZ())));
				n++;
			}
		}
		return n;
	}


    // Preview and capture must see the exact same cross-sections and glued decorations.
    private static Set<BlockPos> occupied(BlockPos base, Direction facing, LimbChain chain) {
		// LIMB-8b: every cell the chain holds (and the base, the fixed cells) is no segment's glued decoration
		Set<BlockPos> taken = new HashSet<>();
		taken.add(base);
		for (int k : chain.fixed) {
			taken.add(at(base, facing, k, 0, 0));
		}
		for (int[][] seg : chain.cells) {
			for (int[] c : seg) {
				taken.add(at(base, facing, c[0], c[1], c[2]));
			}
		}
        return taken;
    }

    private static List<BlockPos> section(ServerLevel level, BlockPos base, Direction facing,
                                          LimbChain chain, Set<BlockPos> taken, int j) {
			List<BlockPos> ps = new ArrayList<>();
			int k1 = Integer.MIN_VALUE;
			for (int[] c : chain.cells.get(j)) {
				ps.add(at(base, facing, c[0], c[1], c[2]));
				k1 = Math.max(k1, c[0]);
			}
			glued(level, base, facing, ps, chain.hinges[j], j + 1 < chain.hinges.length ? chain.hinges[j + 1][0] - 1 : k1, taken);
        return ps;
    }

    static boolean readyForS50(ServerLevel level, BlockPos base, Direction facing, int expected) {
        LimbChain chain=LimbChain.parse(new LimbWorldCells(level,base,facing));
        if (!chain.ok() || chain.hinges.length!=(expected==180 ? 15 : 3)) return false;
        Set<BlockPos> taken=occupied(base,facing,chain);
        int total=0;
        for (int j=0;j<chain.cells.size();j++)
            total+=section(level,base,facing,chain,taken,j).size();
        return total==expected;
    }

	/** The player's message for a chain that did not lay out. */
	static Component error(LimbChain chain, BlockPos base, Direction facing) {
		BlockPos at = base.relative(facing, chain.errorAt);
		return switch (chain.error) {
			case LimbChain.JOINT_AXIS -> msg("joint_axis", at.toShortString());
			case LimbChain.TOO_MANY_JOINTS -> msg("too_many_joints", LimbChain.MAX_JOINTS);
			case LimbChain.TOO_LONG -> msg("too_long", chain.errorAt - 1);
			case LimbChain.BROKEN_HINGE -> msg("broken_hinge", at.toShortString());
			case LimbChain.JOINT_OFF_LINE -> msg("joint_off_line", at.toShortString());
			case LimbChain.TOO_MANY_BLOCKS -> msg("too_many_blocks", LimbChain.MAX_BLOCKS);
			case LimbChain.SEGMENT_GAP -> msg("segment_gap", at.toShortString());
			default -> msg("no_joint", Component.translatable("radaraddon.direction." + facing.getName()));
		};
	}

    // Validate the actual captured cells while the originals are still in the level.
    private static boolean lanceModule(BlockState state) {
        return state.getBlock() instanceof LanceModuleBlock;
    }

    private static Component validateTip(ServerLevel level,BlockPos base,Direction facing,
                                         List<BlockPos> cells,BlockPos anchor,CranePartContraption part,
                                         boolean last) {
        List<BlockPos> modules=new ArrayList<>();
        for (BlockPos p:cells) if (lanceModule(level.getBlockState(p))) modules.add(p);
        if (modules.isEmpty()) return null;
        modules.sort(java.util.Comparator.comparingInt(p -> p.getX()*facing.getStepX()+p.getZ()*facing.getStepZ()));
        List<LanceModuleKind> kinds=new ArrayList<>();
        boolean contiguous=true, complete=true;
        for (int i=0;i<modules.size();i++) {
            BlockPos p=modules.get(i);
            var state=level.getBlockState(p);
            var info=part.getBlocks().get(p.subtract(anchor));
            complete &= info!=null && info.state().is(state.getBlock());
            contiguous &= p.equals(modules.get(0).relative(facing,i));
            kinds.add(((LanceModuleBlock)state.getBlock()).kind());
        }
        var layout=LanceLayout.of(kinds);
        LOG.info("[limb-lance] base={} last={} modules={} contiguous={} captured={} layout={} genericFirst={}",
                base.toShortString(),last,kinds,contiguous,complete,layout.reason,cell(level,modules.get(0),facing));
        if (!complete) return msg("capture_failed",anchor.toShortString());
        if (!last || !contiguous || !layout.valid) return msg("lance_invalid");
        return null;
    }

    private static int[] tip(ServerLevel level,BlockPos base,Direction facing,int[][] cells,int[] hinge) {
        for (int[] c:cells) {
            if (level.getBlockState(at(base,facing,c[0],c[1],c[2])).getBlock() instanceof LanceModuleBlock m
                    && m.kind()==LanceModuleKind.MUZZLE) return c.clone();
        }
        return LimbLeg.footCell(cells,hinge);
    }

	public static LimbAssembly assemble(ServerLevel level, BlockPos base, Direction facing) {
		LimbChain chain = LimbChain.parse(new LimbWorldCells(level, base, facing));
		if (!chain.ok()) {
			return LimbAssembly.failed(error(chain, base, facing));
		}
		int f2 = facing.get2DDataValue();
        Set<BlockPos> taken=occupied(base,facing,chain);
		LinkedHashMap<SuperGlueEntity, Integer> glue = new LinkedHashMap<>();
		int total = 0;
		// every part captures its own blocks first (nothing leaves the world if one cannot)
		List<CranePartContraption> cons = new ArrayList<>();
		List<BlockPos> anchors = new ArrayList<>();
		for (int j = 0; j < chain.cells.size(); j++) {
            List<BlockPos> ps=section(level,base,facing,chain,taken,j);
			total += ps.size();
			if (total > LimbChain.MAX_BLOCKS) {
				return LimbAssembly.failed(msg("too_many_blocks", LimbChain.MAX_BLOCKS));
			}
			glueOf(level, ps, j, glue);
			int[] a = LimbKinematics.anchorCell(f2, chain.hinges[j]);
			BlockPos anchor = base.offset(a[0], a[1], a[2]);
			CranePartContraption c = new CranePartContraption();
			if (!c.fillFromWorld(level, anchor, ps)) {
				return LimbAssembly.failed(msg("capture_failed", anchor.toShortString()));
			}
			Component issue=validateTip(level,base,facing,ps,anchor,c,j==chain.cells.size()-1);
            if (issue!=null) return LimbAssembly.failed(issue);
            cons.add(c);
			anchors.add(anchor);
		}
		// LIMB-10: a claw on the tip cell (read before the blocks leave the world): the limb is a tentacle
		int last = chain.cells.size() - 1;
		int[] foot = last < 0 ? null : tip(level,base,facing,chain.cells.get(last),chain.hinges[last]);
		boolean lance = foot != null && level.getBlockState(at(base,facing,foot[0],foot[1],foot[2])).getBlock()
                instanceof com.yourname.radaraddon.cannon.lance.LanceModuleBlock module
                && module.kind()==com.yourname.radaraddon.cannon.lance.LanceModuleKind.MUZZLE;
        boolean claw = lance || clawAt(level, base, facing, foot);
		for (CranePartContraption c : cons) {
			c.removeBlocksFromWorld(level, BlockPos.ZERO);
		}
		List<double[]> glueBoxes = takeGlue(base, glue);
		List<UUID> parts = new ArrayList<>();
		for (int j = 0; j < cons.size(); j++) {
			Vec3 anchor = Vec3.atLowerCornerOf(anchors.get(j));
			CranePartEntity e = CranePartEntity.create(level, cons.get(j), anchor);
			e.setOwner(base);
			e.markLimb();
			e.setPose(anchor, CraneRigMath.IDENTITY);
			level.addFreshEntity(e);
			parts.add(e.getUUID());
		}
		StringBuilder sizes = new StringBuilder();
		for (int[] h : chain.hinges) {
			sizes.append(sizes.length() == 0 ? "" : ",").append(h[0]).append('/').append(h[3]);
		}
		LOG.info("[limb] assembled at {} facing {}: {} hinges (slice/size {}), fixed cells {}", base.toShortString(), facing.getName(),
				parts.size(), sizes, chain.fixed.length);
		return new LimbAssembly(parts, chain.hinges, foot, msg(lance ? "assembled_lance" : claw ? "assembled_tentacle" : "assembled", parts.size()), glueBoxes, claw).withLance(lance);
	}

	/** LIMB-10: the block on the limb's tip cell {@code foot} ({k, a, b}) is a claw (LimbClawBlock). */
	static boolean clawAt(ServerLevel level, BlockPos base, Direction facing, @javax.annotation.Nullable int[] foot) {
		return foot != null && LimbClawBlock.is(level.getBlockState(at(base, facing, foot[0], foot[1], foot[2])));
	}

	/**
	 * LIMB-8: segment {@code hinge} (the next hinge's first slice {@code next}; -1: the last segment) read again from the
	 * world (LimbChain#segment) and made one part entity at rest, as #assemble makes each (capture, then remove, then the
	 * entity). The assembly's parts: that one; its foot: the last segment's.
	 */
	public static LimbAssembly assembleSegment(ServerLevel level, BlockPos base, Direction facing, int[] hinge, int next) {
		LimbChain chain = LimbChain.segment(new LimbWorldCells(level, base, facing), hinge, next);
		if (!chain.ok()) {
			return LimbAssembly.failed(error(chain, base, facing));
		}
		int f2 = facing.get2DDataValue();
		List<BlockPos> ps = new ArrayList<>();
		Set<BlockPos> taken = new HashSet<>();
		taken.add(base);
		int k1 = Integer.MIN_VALUE;
		for (int[] c : chain.cells.get(0)) {
			BlockPos p = at(base, facing, c[0], c[1], c[2]);
			ps.add(p);
			taken.add(p);
			k1 = Math.max(k1, c[0]);
		}
		for (int k = 1; k < hinge[0]; k++) {
			taken.add(at(base, facing, k, 0, 0));   // the line up to this hinge: the fixed cells (or other segments, gone meanwhile)
		}
		glued(level, base, facing, ps, hinge, next >= 0 ? next - 1 : k1, taken);
		if (ps.size() > LimbChain.MAX_BLOCKS) {
			return LimbAssembly.failed(msg("too_many_blocks", LimbChain.MAX_BLOCKS));
		}
		LinkedHashMap<SuperGlueEntity, Integer> glue = new LinkedHashMap<>();
		glueOf(level, ps, -1, glue);
		int[] a = LimbKinematics.anchorCell(f2, hinge);
		BlockPos anchor = base.offset(a[0], a[1], a[2]);
		CranePartContraption c = new CranePartContraption();
		if (!c.fillFromWorld(level, anchor, ps)) {
			return LimbAssembly.failed(msg("capture_failed", anchor.toShortString()));
		}
		Component issue=validateTip(level,base,facing,ps,anchor,c,next<0);
        if (issue!=null) return LimbAssembly.failed(issue);
        int[] foot = next < 0 ? tip(level,base,facing,chain.cells.get(0), hinge) : null;
		boolean lance = foot != null && level.getBlockState(at(base,facing,foot[0],foot[1],foot[2])).getBlock()
                instanceof com.yourname.radaraddon.cannon.lance.LanceModuleBlock module
                && module.kind()==com.yourname.radaraddon.cannon.lance.LanceModuleKind.MUZZLE;
        boolean claw = lance || clawAt(level, base, facing, foot);   // LIMB-10: read before the blocks leave the world
		c.removeBlocksFromWorld(level, BlockPos.ZERO);
		List<double[]> glueBoxes = takeGlue(base, glue);
		Vec3 av = Vec3.atLowerCornerOf(anchor);
		CranePartEntity e = CranePartEntity.create(level, c, av);
		e.setOwner(base);
		e.markLimb();
		e.setPose(av, CraneRigMath.IDENTITY);
		level.addFreshEntity(e);
		LOG.info("[limb] segment at {} of base {} put back on ({} blocks)", anchor.toShortString(), base.toShortString(), ps.size());
		return new LimbAssembly(List.of(e.getUUID()), chain.hinges, foot, msg(lance ? "assembled_lance" : "assembled", 1), glueBoxes, claw).withLance(lance);
	}

	/**
	 * Every part back at rest (deepest first). A part that cannot be found while the entities of the chunk it stands in
	 * ({@code pose}: the base's current pose, base-relative; null: at rest) or of its rest chunk are not loaded refuses the
	 * whole thing (no half limb; the base keeps those chunks loading, LimbPartChunks - try again) unless {@code force} (the
	 * base was broken: whatever is present goes back). Only a part missing with both chunks' entities loaded is gone and
	 * skipped (LB-2: the rest chunk alone was checked - always loaded on the hull - and a part out over an unloaded ship
	 * chunk was skipped as gone and its blocks lost for good).
	 */
	public static LimbAssembly disassemble(ServerLevel level, BlockPos base, Direction facing, List<UUID> parts, int[][] hinges,
			Map<UUID, CranePartEntity> bound, double[][] pose, boolean force) {
		return disassemble(level, base, facing, parts, hinges, bound, pose, null, force);
	}

	/** As above; segments {@code out} (LIMB-8: in the world already, being edited) are skipped. */
	public static LimbAssembly disassemble(ServerLevel level, BlockPos base, Direction facing, List<UUID> parts, int[][] hinges,
			Map<UUID, CranePartEntity> bound, double[][] pose, @javax.annotation.Nullable boolean[] out, boolean force) {
		int f2 = facing.get2DDataValue();
		double[][] rest = LimbKinematics.rest(f2, hinges);
		CranePartEntity[] present = new CranePartEntity[parts.size()];
		List<String> missing = new ArrayList<>();
		for (int i = 0; i < parts.size() && i < hinges.length; i++) {
			if (out != null && i < out.length && out[i]) {
				continue;
			}
			UUID id = parts.get(i);
			CranePartEntity e = bound.get(id);
			if (e == null || !e.isAlive()) {
				Entity found = level.getEntity(id);
				e = found instanceof CranePartEntity cp && cp.isAlive() && base.equals(cp.owner()) ? cp : null;
			}
			int[] a = LimbKinematics.anchorCell(f2, hinges[i]);
			BlockPos pivot = base.offset(a[0], a[1], a[2]);
			BlockPos now = pose != null && i < pose.length ? LimbPartChunks.anchor(base, pose[i]) : pivot;
			if (e != null) {
				present[i] = e;
			} else if (!LimbPartChunks.entitiesLoaded(level, now) || !LimbPartChunks.entitiesLoaded(level, pivot)) {
				missing.add(now.toShortString());
			} else {
				LOG.warn("[limb] part {} of base {} is gone (entities loaded at {} and rest {}): skipped", id, base.toShortString(),
						now.toShortString(), pivot.toShortString());
			}
		}
		if (!missing.isEmpty() && !force) {
			return LimbAssembly.failed(msg("parts_missing", String.join(", ", missing)));
		}
		for (int i = present.length - 1; i >= 0; i--) {
			CranePartEntity e = present[i];
			if (e == null) {
				continue;
			}
			e.snapPose(new Vec3(base.getX() + rest[i][0], base.getY() + rest[i][1], base.getZ() + rest[i][2]), CraneRigMath.IDENTITY);
			e.setOwner(null);
			e.disassemble();
		}
		LOG.info("[limb] put back at {}: {} parts{}", base.toShortString(), present.length, force ? " (base broken)" : "");
		return new LimbAssembly(List.of(), new int[0][], null, msg("disassembled"));
	}
}
