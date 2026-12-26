package com.yourname.radaraddon.limb;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * LIMB-14 (user 11-19 「而且这个还老穿模 没有任何碰撞箱 为什么做不到物理或者说非预制动画效果？」): a tentacle's segments no
 * longer go through solid blocks - the world's, and its own hull's on a ship. Each tick, after its joints stepped (both
 * sides alike, chunks already loaded only), every segment's blocks are tried (LIMB-14: at their centre and 0.3 of a block
 * out along each of their own axes; LIMB-14c: at their centre). A segment newly inside a solid block's collision shape first takes back one hinge - the nearest
 * to it that clears it, from itself toward the base - so it slides along the block while the other joints keep after
 * their targets; only when no single hinge clears it do all the hinges from the base up to it go back to where they were.
 * A segment already inside one a tick ago is held only if it goes deeper (more of its points inside; it may leave).
 * (Real client V, first try: holding every hinge up to the segment froze a tentacle reaching into a box on the ground 6.3
 * blocks short, the IK pushing on.)
 * LIMB-14c (user 11-19 「这穿墙是无法解决了吗」, the screenshot: a brace far out on grass, the last segments half in the
 * ground): every task is held now - strikes, braces, hangs and grips too (they were let through, and a long arm pressing a
 * brace 2 blocks into the ground dragged its segments under) - and an arm held back long is no longer let through. The
 * claw's segment is tried as well; its claw block at its centre only (the blades touch what they grip, press on or
 * strike: up to half a block in - a brace's full push needs 0.3). The IK steers the segments round the blocks on its way
 * ({@link #solidFor}, {@link #restCells}: LimbTentacleIK#solve), so a hold is the exception, not the way round.
 * The hold looks at each block's centre only ({@link #INSET}); the IK keeps the faces clear.
 * Top-level class.
 */
public final class LimbTentacleClearance {
	/**
	 * LIMB-14c: a segment's block is held back only when its centre would go (further) into a solid block - more than half of
	 * it in: the hold is the backstop against a plain clip. Grazes and shallow contacts are the IK's to keep clear (its points
	 * {@link #INSET_IK} out along each axis). (Real client Q: tried 0.3 out along the axes, an arm lying on the grass had one
	 * more point touch at every step it took, every hinge was put back each tick and it lay there for good.)
	 */
	public static final double INSET = 0.0;
	/** LIMB-14c: the IK's points lie this far out along each axis from a block's centre (it keeps the faces ~0.1 off). */
	public static final double INSET_IK = 0.4;
	private static final double[][] OFF_IK = offsets(INSET_IK), CENTRE = {{0, 0, 0}};

	private static final double[][] PAD = offsets(0.32), TOOL_PAD = toolOffsets();
    private static double[][] toolOffsets() {
        double[][] samples=java.util.Arrays.copyOf(offsets(.49),15);
        for(int i=0;i<8;i++) samples[7+i]=new double[]{(i&1)==0?.45:-.45,(i&2)==0?.45:-.45,(i&4)==0?.45:-.45};
        return samples;
    }
    private static double limit(double depth) { return depth==0 ? 0 : depth+DEEPER; }
	private static double[][] offsets(double d) {
		return new double[][] {{0, 0, 0}, {d, 0, 0}, {-d, 0, 0}, {0, d, 0}, {0, -d, 0}, {0, 0, d}, {0, 0, -d}};
	}

	/** Server: joints put back last tick, by base (tests / traces). */
	private static final java.util.Map<Long, Integer> HELD = new java.util.concurrent.ConcurrentHashMap<>();

	private LimbTentacleClearance() {}

	/** Server: what the last hit was, by base: segment, where, which block, world or hull (tests / traces). */
	private static final java.util.Map<Long, String> WHAT = new java.util.concurrent.ConcurrentHashMap<>();

	/** Server: the tentacle at {@code base}'s last hit (tests / traces; "" none). */
	public static String lastHit(BlockPos base) {
		return WHAT.getOrDefault(base.asLong(), "");
	}

	/** Server: the tentacle at {@code base} was not tried this tick (parts out, or not driven by the core). */
	static void idle(BlockPos base) {
		HELD.remove(base.asLong());
	}

	/** Server: how many joints of the tentacle at {@code base} were put back on its last tick (tests / traces). */
	public static int heldLast(BlockPos base) {
		return HELD.getOrDefault(base.asLong(), 0);
	}

	/**
	 * After the servo stepped this tick: the joints that drove a segment newly into a solid block put back (servo value
	 * and target; the follower {@code smooth} pinned there). Returns how many joints were put back.
	 */
	static int keep(Level level, BlockPos base, int facing2d, int[][] hinges, CraneRigServo s, List<CranePartEntity> parts, @Nullable LimbJointFollower smooth, @Nullable LimbSweep sweep, @Nullable int[] toolCell) {
		int n = s.size();
		double[] old = new double[n];
		boolean moved = false;
		for (int i = 0; i < n; i++) {
			old[i] = s.value(i, 0.0F);
			moved |= Math.abs(s.value(i) - old[i]) > 1.0e-9;
		}
		if ((!moved && sweep==null) || parts.isEmpty()) {
			if (!level.isClientSide()) {
				HELD.remove(base.asLong());
			}
			return 0;
		}
		List<List<double[]>> cells = cells(parts, PAD, facing2d, hinges);
		Object ship = VsPhysics.shipAt(level, base);
		double[][] before = LimbKinematics.solve(facing2d, hinges, old);
		int m = Math.min(cells.size(), before.length);   // LIMB-14c: the claw's segment too (its claw block at the centre)
		// LIMB-14c: how deep each segment's block centres are in solid blocks (blocks, summed); one may move as long as that
		// does not grow (real client Q: counted as points in, an arm whose joint the hull's fall had pressed into the grass got
		// one more point in with every way out it tried, and lay there)
		LimbTentacleDepth dp = new LimbTentacleDepth(solidFor(level, ship, base, sweep));
		double[] was = new double[m];
		java.util.Map<Long, Integer> stuckMap = level.isClientSide() ? STUCK_CLIENT : STUCK_SERVER;
		boolean freeIn = stuckMap.getOrDefault(base.asLong(), 0) >= UNSTICK_AFTER;
		for (int k = 0; k < m; k++) {
			was[k] = dp.of(before[k], cells.get(k));
			if (freeIn && was[k] > 0.0) {
				was[k] += 0.03; // never grant an unlimited pass through a wall
			}
		}
		int held = 0;
		for (int round = 0; round < 2 * m; round++) {
			double[][] pose = LimbKinematics.solve(facing2d, hinges, s.values());
			int k = -1;
			for (int q = 0; q < m && q < pose.length; q++) {
				if (dp.of(pose[q], cells.get(q)) > limit(was[q])) {
					k = q;
					break;
				}
			}
			if (k < 0) {
				break;
			}
			if (!level.isClientSide() && (sweep==null || round==0 && (!HELD.containsKey(base.asLong()) || level.getGameTime()%20==0))) {
				WHAT.put(base.asLong(), "segment " + k + "/" + m + ": " + why(level, ship, base, pose[k], cells.get(k)));
			}
			// one hinge back - the nearest to segment k that clears it (it slides along the block, the rest keep moving)
			int fix = -1, slid = 0;
			for (int h = Math.min(k, n / 2 - 1); h >= 0 && fix < 0; h--) {
				int a = 2 * h, b = Math.min(n - 1, 2 * h + 1);
				int moved2 = (Math.abs(s.value(a) - old[a]) < 1.0e-9 ? 0 : 1) + (b != a && Math.abs(s.value(b) - old[b]) >= 1.0e-9 ? 1 : 0);
				if (moved2 == 0) {
					continue;
				}
				double va = s.value(a), vb = s.value(b);
				s.revert(a, old[a]);
				s.revert(b, old[b]);
				double[][] tried = LimbKinematics.solve(facing2d, hinges, s.values());
				boolean clear = true;
				for (int q = h; q <= k && q < tried.length && clear; q++) {
					clear = dp.of(tried[q], cells.get(q)) <= limit(was[q]);
				}
				if (clear) {
					fix = h;
					slid = moved2;   // counted here: they are back already, pin() below finds them unmoved
				} else {
					s.revert(a, va);
					s.revert(b, vb);
				}
			}
			// no single hinge clears it: segment k is turned by hinges 0..k (pitch 2h, yaw 2h + 1) - all of those back
			// (real client L: the slide's hinge went uncounted - held read 0, so neither the detour nor the let-through came and
			// the arm stood still for good)
			held += fix >= 0 ? slid + pin(s, smooth, n, old, 2 * fix, Math.min(n, 2 * fix + 2)) : pin(s, smooth, n, old, 0, Math.min(n, 2 * k + 2));
		}
		// A large joint step can cross a thin wall with both endpoint poses clear.
		double travel=0;
		for (int j=0;j<n;j++) travel+=Math.abs(s.value(j)-old[j]);
		int slices=Math.min(6,(int)Math.ceil(travel/5));
        if (sweep!=null && m>0) {
            double radius=LimbKinematics.offset(hinges[m-1])+hinges[m-1][0]+1;
            double extension=0;
            for(double[] v:cells.get(m-1)) extension=Math.max(extension,Math.sqrt(v[0]*v[0]+v[1]*v[1]+v[2]*v[2]));
            radius+=extension;
            double distance=sweep.travel(radius);
            for(int i=0;i<n;i++) distance+=Math.toRadians(Math.abs(s.value(i)-old[i]))*Math.max(1,radius-hinges[i/2][0]);
            slices=LimbSweep.steps(distance);
        }
		double[] rest=null;
        if (toolCell!=null && hinges.length>1) {
            rest=LimbTentacleIK.gripRest(facing2d,toolCell);
            double[] axis=LimbKinematics.forward(facing2d);
            double extra=LimbKinematics.offset(hinges[hinges.length-1])
                    +com.yourname.radaraddon.cannon.lance.LanceLayout.MUZZLE_EXIT_FROM_CENTER-LimbTentacleIK.GRIP_AHEAD;
            rest[0]+=extra*axis[0]; rest[2]+=extra*axis[2];
        }
        boolean wasFolded=rest!=null && LimbToolPose.foldedAt(facing2d,hinges,old,rest);
        if (slices>1) {
			double[] mid=new double[n];
			outer: for (int j=1;j<slices;j++) {
				if (sweep!=null) sweep.alpha=(double)j/slices;
                for (int i=0;i<n;i++) mid[i]=old[i]+(s.value(i)-old[i])*j/slices;
				if (rest!=null && !wasFolded && LimbToolPose.foldedAt(facing2d,hinges,mid,rest)) {
                    held+=pin(s,smooth,n,old,0,n);
                    break;
                }
                double[][] pose=LimbKinematics.solve(facing2d,hinges,mid);
				for (int q=0;q<m;q++) if (dp.of(pose[q],cells.get(q))>limit(was[q])) {
					held+=pin(s,smooth,n,old,0,n);
					break outer;
				}
			}
		}
		if (sweep!=null) sweep.alpha=1;
        if (rest!=null && LimbToolPose.foldedAt(facing2d,hinges,s.values(),rest)) {
            if (!wasFolded) held+=pin(s,smooth,n,old,0,n);
            held=Math.max(1,held);
        }
        if (anyNew(s, facing2d, hinges, dp, cells, was, m)) {
			held += pin(s, smooth, n, old, 0, n);   // still into a block after every round: the whole step back
		}
		// LIMB-14c: every joint put back tick after tick - counted (a segment in already is let work its way out after UNSTICK_AFTER)
		if (sweep!=null) {
            double[][] actual=LimbKinematics.solve(facing2d,hinges,s.values());
            if (!level.isClientSide() && m>0 && LimbToolTrace.ON && (level.getGameTime()+base.hashCode())%10==0) {
                double gap=4;
                double[] p=actual[m-1], rotation={p[3],p[4],p[5],p[6]};
                var cache=BOXES.get().at(level);
                double[] frame=sweep.current;
                if (frame!=null) for(double[] cell:cells.get(m-1)) {
                    double[] r=com.yourname.radaraddon.crane.rig.CraneRigMath.rotate(rotation,cell[0],cell[1],cell[2]);
                    double x=p[0]+.5+r[0],y=p[1]+.5+r[1],z=p[2]+.5+r[2];
                    double wx=frame[0]+frame[3]*x+frame[4]*y+frame[5]*z;
                    double wy=frame[1]+frame[6]*x+frame[7]*y+frame[8]*z;
                    double wz=frame[2]+frame[9]*x+frame[10]*y+frame[11]*z;
                    for(double d=0;d<gap;d+=.125) if (inBox(level,cache,wx,wy-d,wz)) {gap=d; break;}
                }
                com.mojang.logging.LogUtils.getLogger().info("[limb-clearance] t={} base={} gapUpTo4={} steps={} pins={}",
                        level.getGameTime(),base,frame==null?-1:gap,slices,held);
            }
            for(int q=0;q<m;q++) if (was[q]>0 && dp.of(actual[q],cells.get(q))>0) {
                held=Math.max(1,held);
                break;
            }
        }
        if (held >= n) {
			stuckMap.merge(base.asLong(), 1, (a, b) -> Math.min(a + b, 1 << 20));
		} else {
			stuckMap.remove(base.asLong());
		}
		if (!level.isClientSide()) {
			if (held > 0) {
				HELD.put(base.asLong(), held);
			} else {
				HELD.remove(base.asLong());
			}
		}
		return held;
	}

	/** Joints {@code from}..{@code to - 1} back to {@code old} (servo; the follower pinned there); how many had moved. */
	private static int pin(CraneRigServo s, @Nullable LimbJointFollower smooth, int n, double[] old, int from, int to) {
		int c = 0;
		for (int i = from; i < to; i++) {
			if (Math.abs(s.value(i) - old[i]) > 1.0e-9) {
				s.revert(i, old[i]);
				c++;
			}
			if (smooth != null && smooth.ready(n)) {
				smooth.pin(i, s.value(i));
			}
		}
		return c;
	}

	/** Any tried segment deeper in blocks in the servo's pose now. */
	private static boolean anyNew(CraneRigServo s, int facing2d, int[][] hinges, LimbTentacleDepth dp, List<List<double[]>> cells, double[] was, int m) {
		double[][] pose = LimbKinematics.solve(facing2d, hinges, s.values());
		for (int q = 0; q < m && q < pose.length; q++) {
			if (dp.of(pose[q], cells.get(q)) > limit(was[q])) {
				return true;
			}
		}
		return false;
	}

	/** LIMB-14c: a segment held back when its blocks' depth in solid blocks grows more than this in a tick (blocks). */
	public static final double DEEPER = 0.02;
	/**
	 * LIMB-14c: every joint put back this many ticks in a row - a segment already in a block (the hull fell or tipped onto
	 * the arm: VS does not push the parts) is no longer held, so the arm works its way out instead of lying there for good
	 * (real client Q: the hull, dropped and tipped, lay on its own claw - all 20 joints put back each tick). A segment still
	 * outside stays held.
	 */
	public static final int UNSTICK_AFTER = 40;
	private static final java.util.Map<Long, Integer> STUCK_SERVER = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Map<Long, Integer> STUCK_CLIENT = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * Each part's points tried, as offsets from the part's pivot cell: every block's centre and {@code off} out along its
	 * axes; a claw block's centre only (LIMB-14c).
	 */
	private static List<List<double[]>> cells(List<CranePartEntity> parts, double[][] off, int facing, int[][] hinges) {
		List<List<double[]>> out = new ArrayList<>(parts.size());
		for (CranePartEntity e : parts) {
			List<double[]> list = new ArrayList<>();
			Contraption c = e == null ? null : e.getContraption();
			if (c != null) {
				for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> b : c.getBlocks().entrySet()) {
					double[][] d = b.getValue().state().getBlock() instanceof LimbClawBlock ? CENTRE :
                        off==PAD && b.getValue().state().getBlock() instanceof com.yourname.radaraddon.cannon.lance.LanceModuleBlock ? TOOL_PAD : off;
					for (double[] o : d) {
						list.add(new double[] {b.getKey().getX() + o[0], b.getKey().getY() + o[1], b.getKey().getZ() + o[2]});
					}
				}
			}
			int j=out.size();
			if (j+1<hinges.length) {
				double slide=LimbKinematics.offset(hinges[j+1])-LimbKinematics.offset(hinges[j]);
				if (slide>0) {
					int[] start=LimbKinematics.anchorCell(facing,hinges[j]), end=LimbKinematics.anchorCell(facing,hinges[j+1]);
					double[] dir=LimbKinematics.forward(facing);
					int steps=(int)Math.ceil(slide*2);
					for (int i=0;i<steps;i++) {
						double along=slide*(i+0.5)/steps-0.5-(hinges[j+1][3]-1)/2;
						for (double[] delta:off) list.add(new double[]{end[0]-start[0]+dir[0]*along+delta[0],
								end[1]-start[1]+delta[1],end[2]-start[2]+dir[2]*along+delta[2]});
					}
				}
			}
			out.add(list);
		}
		return out;
	}

	/**
	 * LIMB-14c: whether a block centre of the tentacle at {@code base} (joint angles {@code values}) is in a solid block - the
	 * own hull or the world (real client Q: the hull let go of the heavier ship it hung on fell onto its own arm, and the
	 * stand-by pose then drove the arm on into the ground).
	 */
	public static boolean buried(Level level, @Nullable Object ship, BlockPos base, int facing2d, int[][] hinges, double[] values, List<CranePartEntity> parts) {
		if (parts.isEmpty() || hinges.length == 0) {
			return false;
		}
		List<List<double[]>> cells = cells(parts, CENTRE, facing2d, hinges);
		double[][] pose = LimbKinematics.solve(facing2d, hinges, values);
		LimbTentacleDepth dp = new LimbTentacleDepth(solidFor(level, ship, base));
		for (int k = 0; k < Math.min(cells.size(), pose.length); k++) {
			if (dp.of(pose[k], cells.get(k)) > BURIED) {
				return true;
			}
		}
		return false;
	}

	/**
	 * LIMB-14c: deeper than this (blocks, a part's block centres summed) a part counts as buried - any depth (real client Q:
	 * five centres 0.003 into the grass were left there).
	 */
	public static final double BURIED = 0.0;

	/**
	 * LIMB-14c: the IK's sample points of each part (LimbTentacleIK#solve), rest frame relative to the base block's corner:
	 * every block's centre and {@link #INSET_IK} out along its axes, a claw block's centre. Null without parts.
	 */
	@Nullable
	public static double[][][] restCells(int facing2d, int[][] hinges, List<CranePartEntity> parts) {
		if (parts.isEmpty() || hinges.length == 0) {
			return null;
		}
		List<List<double[]>> cells = cells(parts, OFF_IK, facing2d, hinges);
		double[][][] out = new double[Math.min(cells.size(), hinges.length)][][];
		for (int k = 0; k < out.length; k++) {
			// a part's block at contraption cell c rests at its anchor cell + 0.5 + c (LimbKinematics#solve / #carry)
			int[] a = LimbKinematics.anchorCell(facing2d, hinges[k]);
			List<double[]> l = cells.get(k);
			out[k] = new double[l.size()][];
			for (int i = 0; i < l.size(); i++) {
				double[] c = l.get(i);
				double extension=LimbKinematics.offset(hinges[k]);
				double[] f=extension==0?null:LimbKinematics.forward(facing2d);
				out[k][i] = new double[] {a[0] + 0.5 + c[0]+(f==null?0:f[0]*extension), a[1] + 0.5 + c[1], a[2] + 0.5 + c[2]+(f==null?0:f[2]*extension)};
			}
		}
		return out;
	}

	/**
	 * LIMB-14c: the solid round the tentacle at {@code base} for its IK this tick - the own hull (or the world, off a ship)
	 * and, on a ship, the world under it - with the way out of a block (its collision box's nearest face that is open, in the
	 * limb's frame). Block shapes read once a call.
	 */
	private static final ThreadLocal<LimbTerrainCache> BOXES=ThreadLocal.withInitial(LimbTerrainCache::new);

    static it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<AABB[]> shapeCache(Level level) {
        return BOXES.get().at(level);
    }

    public static LimbTentacleSolid solidFor(Level level, @Nullable Object ship, BlockPos base) {
        return solidFor(level,ship,base,null);
    }

    private static LimbTentacleSolid solidFor(Level level, @Nullable Object ship, BlockPos base, @Nullable LimbSweep sweep) {
        var own=BOXES.get().at(level);
        var world=own;
        // the ship's frame read once (four points; pointToWorld itself inverts the transform a call): shipyard -> world as
		// o + M * (p - base), world directions back by M's inverse
		double[] m = ship == null ? null : frame(ship, base);
		if (sweep!=null) sweep.begin(level.getGameTime(),m);
        Vec3 origin = m==null ? Vec3.atCenterOf(base) : new Vec3(m[0],m[1],m[2]);
		var nearby = LimbSpace.near(level,origin,65,ship);
		return (x, y, z) -> {
			double px = base.getX() + x, py = base.getY() + y, pz = base.getZ() + z;
			double[] o = out(level, own, px, py, pz);
			if (o != null) return o;
			if (m==null) return foreign(level,nearby,world,px,py,pz);
			double wx = m[0] + m[3] * x + m[4] * y + m[5] * z, wy = m[1] + m[6] * x + m[7] * y + m[8] * z, wz = m[2] + m[9] * x + m[10] * y + m[11] * z;
			if (sweep!=null && sweep.alpha!=1) {
                wx=sweep.world(0,x,y,z,wx);
                wy=sweep.world(1,x,y,z,wy);
                wz=sweep.world(2,x,y,z,wz);
            }
            double[] ow = out(level, world, wx, wy, wz);
			if (ow == null) ow=foreign(level,nearby,world,wx,wy,wz);
			if (ow == null) return null;
			double dx = m[12] * ow[0] + m[13] * ow[1] + m[14] * ow[2], dy = m[15] * ow[0] + m[16] * ow[1] + m[17] * ow[2],
					dz = m[18] * ow[0] + m[19] * ow[1] + m[20] * ow[2];
			double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
			return l < 1.0e-9 ? null : new double[] {dx / l, dy / l, dz / l, ow[3]};
		};
	}

	/**
	 * Ship {@code ship}'s frame at {@code base}: {ox, oy, oz (base's world point), M row by row (shipyard step -> world),
	 * M's inverse row by row}; null when unreadable.
	 */
	@Nullable
	private static double[] foreign(Level level,List<LimbSpace> spaces,it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<AABB[]> cache,double x,double y,double z) {
		for (var space:spaces) {
			if (!space.bounds.contains(x,y,z)) continue;
			Vec3 p=space.local(x,y,z);
			double[] hit=out(level,cache,p.x,p.y,p.z);
			if (hit==null) continue;
			Vec3 n=VsPhysics.directionToWorld(space.ship,new Vec3(hit[0],hit[1],hit[2]),false);
			if (n!=null) return new double[]{n.x,n.y,n.z,hit[3]};
		}
		return null;
	}

	static double[] frame(Object ship, BlockPos base) {
		Vec3 o = VsPhysics.pointToWorld(ship, new Vec3(base.getX(), base.getY(), base.getZ()), false);
		Vec3 ex = VsPhysics.pointToWorld(ship, new Vec3(base.getX() + 1, base.getY(), base.getZ()), false);
		Vec3 ey = VsPhysics.pointToWorld(ship, new Vec3(base.getX(), base.getY() + 1, base.getZ()), false);
		Vec3 ez = VsPhysics.pointToWorld(ship, new Vec3(base.getX(), base.getY(), base.getZ() + 1), false);
		if (o == null || ex == null || ey == null || ez == null) {
			return null;
		}
		double a = ex.x - o.x, b = ey.x - o.x, c = ez.x - o.x, d = ex.y - o.y, e = ey.y - o.y, f = ez.y - o.y, g = ex.z - o.z, h = ey.z - o.z, k = ez.z - o.z;
		double det = a * (e * k - f * h) - b * (d * k - f * g) + c * (d * h - e * g);
		if (!(Math.abs(det) > 1.0e-12)) {
			return null;
		}
		return new double[] {o.x, o.y, o.z, a, b, c, d, e, f, g, h, k, (e * k - f * h) / det, (c * h - b * k) / det, (b * f - c * e) / det,
				(f * g - d * k) / det, (a * k - c * g) / det, (c * d - a * f) / det, (d * h - e * g) / det, (b * g - a * h) / det, (a * e - b * d) / det};
	}

	/** The way out of the collision box holding point (x, y, z): {nx, ny, nz, depth} to its nearest open face; null: free. */
	@Nullable
	private static double[] out(Level level, it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<AABB[]> cache, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		double lx = x - pos.getX(), ly = y - pos.getY(), lz = z - pos.getZ();
		AABB in = null;
		for (AABB b : boxes(level, cache, pos)) {
			if (b.contains(lx, ly, lz)) {
				in = b;
				break;
			}
		}
		if (in == null) {
			return null;
		}
		double[][] faces = {{1, 0, 0, in.maxX - lx}, {-1, 0, 0, lx - in.minX}, {0, 1, 0, in.maxY - ly}, {0, -1, 0, ly - in.minY}, {0, 0, 1, in.maxZ - lz},
				{0, 0, -1, lz - in.minZ}};
		java.util.Arrays.sort(faces, java.util.Comparator.comparingDouble(f -> f[3]));
		for (double[] f : faces) {
			double s = f[3] + 0.02;
			if (!inBox(level, cache, x + f[0] * s, y + f[1] * s, z + f[2] * s)) {
				return new double[] {f[0], f[1], f[2], f[3]};
			}
		}
		return new double[] {0, 1, 0, in.maxY - ly + 1.0};   // buried: up
	}

	private static boolean inBox(Level level, it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<AABB[]> cache, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		double lx = x - pos.getX(), ly = y - pos.getY(), lz = z - pos.getZ();
		for (AABB b : boxes(level, cache, pos)) {
			if (b.contains(lx, ly, lz)) {
				return true;
			}
		}
		return false;
	}

	private static final AABB[] NONE = new AABB[0];
	private static final AABB[] CUBE = {new AABB(0,0,0,1,1,1)};

	/** The block's collision boxes (block-local), loaded chunks only; cached by position. */
	static AABB[] boxes(Level level, it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<AABB[]> cache, BlockPos pos) {
		long key = pos.asLong();
		AABB[] b = cache.get(key);
		if (b != null) {
			return b;
		}
		b = NONE;
		if (!level.isOutsideBuildHeight(pos)) {
			LevelChunk ch = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
			BlockState st = ch == null ? null : ch.getBlockState(pos);
			if (st != null && !st.isAir()) {
				VoxelShape sh = st.getCollisionShape(level, pos);
				b = sh == net.minecraft.world.phys.shapes.Shapes.block() ? CUBE : sh.isEmpty() ? NONE : sh.toAabbs().toArray(new AABB[0]);
			}
		}
		if (cache.size()<8192) cache.put(key, b);
		return b;
	}

	/** Traces: the first block segment pose {@code p} is in, and whether the world's or the hull's. */
	private static String why(Level level, @Nullable Object ship, BlockPos base, double[] p, List<double[]> cells) {
		double[] q = {p[3], p[4], p[5], p[6]};
		double ax = base.getX() + p[0] + 0.5, ay = base.getY() + p[1] + 0.5, az = base.getZ() + p[2] + 0.5;
		for (double[] c : cells) {
			{
				double[] r = CraneRigMath.rotate(q, c[0], c[1], c[2]);
				double x = ax + r[0], y = ay + r[1], z = az + r[2];
				if (solid(level, x, y, z)) {
					return "hull/own " + level.getBlockState(BlockPos.containing(x, y, z)).getBlock() + " at " + BlockPos.containing(x, y, z).toShortString();
				}
				Vec3 w = ship == null ? null : VsPhysics.pointToWorld(ship, new Vec3(x, y, z), false);
				if (w != null && solid(level, w.x, w.y, w.z)) {
					return "world " + level.getBlockState(BlockPos.containing(w)).getBlock() + " at " + BlockPos.containing(w).toShortString();
				}
			}
		}
		return "?";
	}

	/** A loaded chunk's block at the point has a collision shape holding it. */
	public static boolean solid(Level level, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		if (level.isOutsideBuildHeight(pos)) {
			return false;
		}
		LevelChunk ch = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (ch == null) {
			return false;
		}
		BlockState st = ch.getBlockState(pos);
		if (st.isAir()) {
			return false;
		}
		VoxelShape sh = st.getCollisionShape(level, pos);
		if (sh.isEmpty()) {
			return false;
		}
		double lx = x - pos.getX(), ly = y - pos.getY(), lz = z - pos.getZ();
		for (AABB b : sh.toAabbs()) {
			if (b.contains(lx, ly, lz)) {
				return true;
			}
		}
		return false;
	}
}
