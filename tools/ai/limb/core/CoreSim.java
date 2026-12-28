package com.yourname.radaraddon.limb.core;

import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.limb.LimbKinematics;

/**
 * LIMB-7a offline bench: a rigid walker body (60 Hz) under gravity, the hull controller's forces at the planted feet
 * (CoreHull, the body as it is now) and its own bottom on the ground; the planner (CorePlanner) at 20 Hz on the body
 * 0..lagjit physics steps old at random (R1's lagjit). Terrain: the old bench's (tools/ai/test_limb_walk.py WalkSim).
 * Prints one "R" line of metrics for tools/ai/test_limb_core.py.
 */
public class CoreSim {
	static final double DT = 1.0 / 60.0, G = 9.81;
	static String terrain = "flat";
	static int W = 5, D = 8;

	// User's S50, after the four 76-cell legs and 180-cell tail have been removed.
	// Greedy boxes in original shipyard axes. Treat the 756 surviving blocks as equal-mass cubes.
	static final double[][] S50_HULL = {
		{-12,-4,-4,-8,-2,0}, {-23,-4,-3,-21,-1,4}, {-25,-4,-2,-23,2,3}, {-21,-4,-2,-20,3,3},
		{-12,-4,1,-8,-2,5}, {-18,-3,-4,-12,0,4}, {-21,-3,-3,-18,2,-2}, {-20,-3,-2,-18,3,4},
		{-26,-3,-1,-25,1,2}, {-12,-3,0,-9,-2,1}, {-21,-3,3,-20,2,4}, {-18,-3,4,-13,3,5},
		{-17,-2,-5,-14,1,-4}, {-19,-2,-4,-18,2,-3}, {-12,-2,-3,-8,0,-2}, {-26,-2,-2,-25,1,-1},
		{-10,-2,-2,-8,0,0}, {-10,-2,0,-9,0,4}, {-9,-2,1,-8,0,4}, {-26,-2,2,-25,1,3},
		{-12,-2,3,-10,3,4}, {-19,-2,4,-18,2,5}, {-13,-2,4,-12,2,5}, {-17,-2,5,-14,1,6},
		{-23,-1,-2,-21,2,3}, {-12,-1,-2,-10,0,3}, {-18,0,-4,-12,2,-1}, {-12,0,-3,-9,3,-1},
		{-18,0,-1,-17,3,4}, {-17,0,2,-9,3,3}, {-17,0,3,-12,3,4}, {-10,0,3,-9,3,4},
		{-17,1,-5,-16,2,-4}, {-15,1,-5,-14,2,-4}, {-17,1,5,-16,2,6}, {-15,1,5,-14,2,6},
		{-18,2,-4,-13,3,-1}, {-20,2,-3,-18,3,-2}, {-13,2,-3,-12,3,-1}, {-22,2,-2,-21,3,3},
		{-18,3,-2,-10,4,-1}, {-18,3,-1,-17,4,3}, {-17,3,2,-10,4,3}
	};

	static double[][] s50Surface() {
		int[][][] count = new int[19][9][12];
		for (double[] box : S50_HULL)
			for (int x = (int)box[0]; x < box[3]; x++)
				for (int y = (int)box[1]; y < box[4]; y++)
					for (int z = (int)box[2]; z < box[5]; z++)
						for (int k = 0; k < 8; k++)
							count[x + 26 + (k & 1)][y + 4 + ((k >> 1) & 1)][z + 5 + (k >> 2)]++;
		var out = new java.util.ArrayList<double[]>();
		for (int x=0; x<19; x++) for (int y=0; y<9; y++) for (int z=0; z<12; z++)
			if (count[x][y][z]>0 && count[x][y][z]<8) out.add(new double[]{x-26,y-4,z-5});
		return out.toArray(new double[0][]);
	}

	static double[][] boxSurface() {
		var out = new java.util.ArrayList<double[]>();
		for (int x=0; x<=W; x++) for (int y=0; y<=2; y++) for (int z=0; z<=D; z++)
			if (x==0 || x==W || y==0 || y==2 || z==0 || z==D) out.add(new double[]{x,y,z});
		return out.toArray(new double[0][]);
	}

	static double groundAt(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		int u = -bz - 12;
		switch (terrain) {
			case "village": {
				if (u<0 || u>=32) return 0;
				int row=u%16;
				if (row==3) return 1.5; // fence across the street
				if (row>=6 && row<=9) return (row==6 || row==9) ? 0.5 : 1;
				if (row==12 && bx<2) return 2; // end of a low wall
				return row==14 ? -1 : 0;
			}
			case "diagonal": return Math.max(-6,Math.min(6,Math.floorDiv(bx-2,3))) + Math.floor(2*Math.sin(u*0.16));
			case "reversebank": return -Math.max(-6,Math.min(6,Math.floorDiv(bx-2,3)));
			case "bank": return Math.max(-6,Math.min(6,Math.floorDiv(bx-2,3)));
			case "descent": return -Math.max(0,Math.min(9,(u+2)/3));
			case "gap": return u==1 ? -8 : 0;
			case "hill": {
				if (u < 0) return 0;
				if (u < 18) return u / 3 + 1;
				if (u < 30) return 6;
				if (u < 48) return 6 - (u - 30) / 3;
				return 0;
			}
			case "steep": {
				if (u < 0) return 0;
				if (u < 10) return u / 2 + 1;
				if (u < 22) return 5;
				if (u < 32) return 5 - (u - 22) / 2;
				return 0;
			}
			case "logs": {
				if (u < 0) return 0;
				if (u < 36) return u % 9 == 4 ? 1 : 0;
				return 0;
			}
			case "forest": {
				if (u < 0) return 0;
				int lift = u >= 16 && u < 34 ? 1 : 0;
				if (u % 11 == 6) return lift + 1;
				long h = ((long) bx * 73856093L) ^ ((long) bz * 19349663L) ^ 0x2545F4914F6CDD1DL;
				h ^= (h >>> 13); h *= 0x9E3779B97F4A7C15L; h ^= (h >>> 29);
				if ((bx < -3 || bx > 8) && Math.floorMod(h, 5) == 0) return lift + 6;
				return lift + (Math.floorMod(h, 10) < 3 ? 1 : 0);
			}
			case "stalkerLip": return bz <= -10 ? 3 : 0;
			case "s50Step": return bx < -40 ? 1 : 0;
			case "s50Lip": return bx < -40 ? 3 : 0;
			case "s50Roof": return bx < -63 ? 20 : 0;
			case "s50Drop": return bx < -63 ? -18 : 0;
			case "wall": {
				return bz <= -20 ? 10 : 0;
			}
			case "wall20": {
				return bz <= -20 ? 20 : 0;
			}
			case "cave": {
				return bz <= -20 ? 30 : 0;
			}
			case "rough": {
				if (u < 0) return 0;
				long h = ((long) (bx >> 1) * 73856093L) ^ ((long) (bz >> 1) * 19349663L) ^ 0x5DEECE66DL;
				h ^= (h >>> 13); h *= 0x9E3779B97F4A7C15L; h ^= (h >>> 29);
				int r = (int) Math.floorMod(h, 10);
				return r < 5 ? 0 : r < 8 ? 1 : 2;
			}
			default: return 0;
		}
	}

	static final boolean HULL_UP = System.getenv("CORE_HULLUP") != null;

	/** LIMB-9: solid cells (the column below its top, and the cave's overhang slab - not anyone's ground from below). */
	static boolean solidAt(int x, int y, int z) {
		if ("cave".equals(terrain) && z > -20 && z <= 10 && y >= 16 && y < 18) {
			return true;
		}
		if ("s50WallGrip".equals(terrain)) return z < -16 || y < 0;
        if ("s50CeilingGrip".equals(terrain)) return y >= 56 || y < 0;
        return y < groundAt(x + 0.5, z + 0.5);
	}

	/** Course length (blocks north of the start) of each terrain: progress past it counts as through. */
	static double courseEnd() {
		return switch (terrain) {
			case "village" -> 44;
			case "hill" -> 12 + 48 + 4;
			case "steep" -> 12 + 32 + 4;
			case "logs" -> 12 + 36 + 4;
			case "forest" -> 12 + 40;
			case "rough" -> 12 + 40;
			default -> 0;
		};
	}

	public static void main(String[] a) {
		String layout = "four";
		double secs = 20, speed = 0, stopAt = Double.NaN, turn = 0, turnAt = Double.POSITIVE_INFINITY, kickV = 0, kickAt = Double.NaN;
		double dropAt = Double.NaN, dropH = 0;
		double jumpAt = Double.NaN, loseAt = Double.NaN, mass = 40000, spin = 0;
		int lagJit = 0, loseLeg = -1;
		long seed = 1;
		boolean legs3 = false;
		for (String s : a) {
			if (s.startsWith("layout=")) layout = s.substring(7);
			else if (s.startsWith("terrain=")) terrain = s.substring(8);
			else if (s.startsWith("drop=")) { String[] dp = s.substring(5).split("@"); dropH = Double.parseDouble(dp[0]); dropAt = Double.parseDouble(dp[1]); }
			else if (s.startsWith("secs=")) secs = Double.parseDouble(s.substring(5));
			else if (s.startsWith("speed=")) speed = Double.parseDouble(s.substring(6));
			else if (s.startsWith("stop=")) stopAt = Double.parseDouble(s.substring(5));
			else if (s.startsWith("turn=")) { String[] p = s.substring(5).split("@"); turn = Double.parseDouble(p[0]); turnAt = Double.parseDouble(p[1]); }
			else if (s.startsWith("spin=")) spin = Double.parseDouble(s.substring(5));
			else if (s.startsWith("kick=")) { String[] p = s.substring(5).split("@"); kickV = Double.parseDouble(p[0]); kickAt = Double.parseDouble(p[1]); }
			else if (s.startsWith("jump@")) jumpAt = Double.parseDouble(s.substring(5));
			else if (s.startsWith("lose=")) { String[] p = s.substring(5).split("@"); loseLeg = Integer.parseInt(p[0]); loseAt = Double.parseDouble(p[1]); }
			else if (s.startsWith("lagjit=")) lagJit = Integer.parseInt(s.substring(7));
			else if (s.startsWith("seed=")) seed = Long.parseLong(s.substring(5));
			else if (s.startsWith("mass=")) mass = Double.parseDouble(s.substring(5));
			else if (s.equals("legs3")) legs3 = true;
		}
		java.util.Random rnd = new java.util.Random(seed);
		// ---- the walker -------------------------------------------------------------------------------------------
		double[][] bases;
		int[] f2;
		int[][] hinges = legs3 ? new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}} : new int[][] {{1, 0, 0, 1}, {4, 0, 0, 1}};
		int[] footCell = {7, 0, 0};
		boolean swivel = false;
		double[] dir = {0, 0, -1};
		float[] mounts = null;
		boolean s50 = layout.equals("s50");
		double sample = s50 && Boolean.getBoolean("coarse") ? .35 : .12;
		switch (layout) {
			case "s50" -> {
				bases = new double[][] {{-22,-3,-3}, {-22,-3,3}, {-11,-3,-4}, {-11,-3,4}};
				f2 = new int[] {2,0,2,0};
				mounts = new float[] {-45,45,45,-45};
				dir = LimbKinematics.forward(Boolean.getBoolean("s50North") ? 2 : 1);
				if (Boolean.getBoolean("missingBase")) bases = java.util.Arrays.copyOf(bases, 3);
			}
			case "stalker" -> {
				W = D = 3;
				bases = new double[][] {{0,1,0}, {2,1,0}, {0,1,2}, {2,1,2}};
				f2 = new int[] {2,2,2,2};
				mounts = new float[] {-45,45,-135,135};
				if (Boolean.getBoolean("missingBase")) bases = java.util.Arrays.copyOf(bases, 3);
				if (Boolean.getBoolean("shortLegs")) {
					hinges = new int[][] {{1,0,0,1}, {2,0,0,1}, {3,0,0,1}};
					footCell = new int[] {4,0,0};
				}
			}
			case "hexside" -> {
				W = 5; D = 12;
				bases = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, 5.5}, {W, 1, 5.5}, {-1, 1, D - 2}, {W, 1, D - 2}};
				f2 = new int[] {1, 3, 1, 3, 1, 3};
				hinges = new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
				swivel = true;
			}
			case "oct" -> {
				// eight legs out of the hull's sides (a buildable octopod: no leg runs through another's base)
				W = 5; D = 16;
				bases = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, 5.5}, {W, 1, 5.5}, {-1, 1, 9.5}, {W, 1, 9.5}, {-1, 1, D - 2}, {W, 1, D - 2}};
				f2 = new int[] {1, 3, 1, 3, 1, 3, 1, 3};
				hinges = new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
				swivel = true;
			}
			default -> {
				W = 5; D = 8;
				bases = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {W, 1, D - 2}};
				f2 = new int[] {2, 2, 0, 0};
			}
		}
		if (layout.equals("longside")) {
			f2 = new int[] {1,3,1,3};
			hinges = new int[][] {{1,0,0,1},{4,0,0,1},{7,0,0,1}};
			footCell = new int[] {10,0,0};
		}
		int n = bases.length;
		CoreLeg[] legs = new CoreLeg[n];
		for (int i = 0; i < n; i++) {
			if (s50) {
				int side = i==0 || i==3 ? -1 : 0;
				hinges = new int[][] {{1,side,-1,2,0}, {4,side,-1,2,0}, {7,side,-1,2,0}};
				footCell = new int[] {13,side,-1};
			}
			legs[i] = new CoreLeg(bases[i], f2[i], mounts == null ? hinges : LimbKinematics.mounted(hinges, mounts[i]), footCell, swivel);
		}
		double[][] boxes = s50 ? S50_HULL : new double[n + 1][];
		if (!s50) boxes[0] = new double[] {0, 0, 0, W, 2, D};
		for (int i = 0; !s50 && i < n; i++) {
			boxes[i + 1] = new double[] {bases[i][0], bases[i][1], bases[i][2], bases[i][0] + 1, bases[i][1] + 1, bases[i][2] + 1};
		}
		double[] comB = {W / 2.0, 1.0, D / 2.0};
		if (s50) comB = new double[]{-16.57010582, -.48412698, .49470899};
		CorePlanner plan = new CorePlanner(legs, comB, boxes, s50 && !Boolean.getBoolean("oldSocket") ? dir : null);
		double initialStride = plan.strideMax;
		plan.stalkerGait = mounts != null && !Boolean.getBoolean("singleStep");
		if (!s50 || Boolean.getBoolean("oldSocket")) plan.setDirection(comB, dir);
		if (s50) System.out.printf(java.util.Locale.ROOT,
				"S50 initialStride %.4f stride %.4f speed %.4f h0 %.3f groups %s%n",initialStride,
				plan.strideMax,plan.vMax,plan.h0,java.util.Arrays.toString(plan.group));
		if (s50 && Boolean.getBoolean("s50Inspect")) {
			for (CoreLeg l : legs) {
				var p = l.solve(l.neutral());
				System.out.printf(java.util.Locale.ROOT, "leg %s miss %.3f clip",
						java.util.Arrays.deepToString(p.points), p.miss);
				for (double skip=.9; skip<2.6; skip+=.25)
					System.out.printf(java.util.Locale.ROOT," %.3f", CoreClip.hull(p.points,l.radius,boxes,l.hip,skip));
				System.out.println();
				for (double[] box : boxes) if (CoreClip.hull(p.points,l.radius,new double[][]{box},l.hip,.9) > CorePlanner.CLIP_OK)
					System.out.println("intersects " + java.util.Arrays.toString(box));
			}
		}
		if (s50 && System.getProperty("gait") != null) {
			try {
				var src = GaitProfile.decode(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(System.getProperty("gait"))));
				plan.profile = GaitProfile.capture(plan);
				plan.profile.importFrom(src);
				System.out.println("loaded " + src.size() + " phase " + java.util.Arrays.toString(plan.profile.phase)
						+ " style " + java.util.Arrays.toString(plan.profile.style));
			} catch (java.io.IOException ex) {
				throw new AssertionError(ex);
			}
		}
		CoreHull hull = new CoreHull(n);
		CoreGround ground = new CoreGround() {
			public double top(int x, int z) {
				return groundAt(x + 0.5, z + 0.5);
			}

			public boolean solid(int x, int y, int z) {
				return solidAt(x, y, z);
			}
		};
		// body inertia (box W x 2 x D)
		double ix = mass / 12.0 * (4 + D * D), iy = mass / 12.0 * (W * W + D * D), iz = mass / 12.0 * (W * W + 4);
		double[][] bodyPoints = s50 ? s50Surface() : boxSurface();
		if (s50) {
			ix = mass * 9.83569889; iy = mass * 27.80061273; iz = mass * 25.22102370;
		}
		CoreState s = new CoreState();
		s.mass = mass;
		System.arraycopy(comB, 0, s.comB, 0, 3);
		s.p[0] = comB[0];
		s.p[1] = s50 && Boolean.getBoolean("grounded") ? comB[1]+4.02 : plan.h0;
		if (s50 && System.getProperty("spawnY") != null) {
			// Original uniform COM was -.813 before detaching 484 limb blocks.
			double delay = Integer.getInteger("spawnDelay", 0) / 20.0;
			s.p[1] = Double.parseDouble(System.getProperty("spawnY")) + .813 + comB[1] - G*delay*delay*.5;
			s.v[1] = -G*delay;
		}
		s.p[2] = comB[2];
		s.setInertia(ix, iy, iz);
		boolean wallGrip = "s50WallGrip".equals(terrain);
        boolean grip = wallGrip || "s50CeilingGrip".equals(terrain);
        if (grip) {
            // Restore the pose once. The regular force solver must carry it for the rest of the run.
            s.p[1] = wallGrip ? 26 : 56 - plan.h0;
            s.p[2] = wallGrip ? -16 + plan.h0 : 8.5;
            s.q = wallGrip ? new double[]{Math.sqrt(.5),Math.sqrt(.5),0,0} : new double[]{0,1,0,0};
            if (!plan.restoreGrip(s,ground)) throw new AssertionError("missing surface contact");
        } else plan.plantAll(s, ground);
		// ---- run --------------------------------------------------------------------------------------------------
		CoreState[] hist = new CoreState[8];
		for (int k = 0; k < hist.length; k++) hist[k] = s.copy();
		CoreCommand cmd = new CoreCommand();
		cmd.manual=mounts != null || Boolean.getBoolean("manual");
		double strafe=Double.parseDouble(System.getProperty("strafe","0"));
		cmd.dir = Boolean.getBoolean("side") ? new double[] {1,0,0} : dir;
		double[][] forces = new double[n][3];
		CoreTargets tg = plan.tick(0.0, s, cmd, ground, hull);
		double standY = s.p[1];
		double[] start = s.p.clone();
		double startYaw = plan.heading(s);
		boolean nanSeen = false;
		double wMaxY = Double.NEGATIVE_INFINITY, wRelTilt = 0, wCeil = 0;
		int wFell = 0;
		boolean wFalling = false;
		double tiltMax = 0, tiltWalk = 0, beltSecs = 0, volHull = 0, volLegs = 0, volGround = 0, missMax = 0, loadMax = 0, rise = 0;
		double stopTime = Double.NaN, vSum = 0, vN = 0, yawDrift = 0, settleT = Double.NaN, landTilt = 0, landT = Double.NaN;
		double tiltAfterLose = 0, yawStart = Double.NaN, spun = 0, lastYaw = startYaw, spinT = Double.NaN;
		double accT = Double.NaN, turned1 = Double.NaN, yawAtTurn = Double.NaN;
		boolean jumpSent=false;
		boolean lost = false, lyingEnd = false, restored = false;
		double resumeAt = Double.NaN;
		double leap = s50 ? Double.parseDouble(System.getProperty("leap", "0")) : 0;
		double pitchDeg = s50 ? Double.parseDouble(System.getProperty("pitchDeg", "0")) : 0;
		S50Flight flight = null;
		double landedAt = Double.NaN, recoveredAt=Double.NaN, peakForce = 0, chargeDepth=0, impactDepth=0;
		double powered=0, descent=0, takeoffSpeed=0, contactSpeed=0;
		double repairAt = Double.parseDouble(System.getProperty("repairAt", "Infinity"));
		int steps = (int) Math.round(secs / DT);
		for (int step = 0; step <= steps; step++) {
			double t = step * DT;
			// ---- server tick ------------------------------------------------------------------------------------------
			if (step % 3 == 0) {
				cmd.brake = Boolean.getBoolean("brake") && t>=stopAt;
				cmd.speed = t >= 1.0 && (Double.isNaN(stopAt) || t < stopAt) ? speed : 0.0;
				cmd.dash=Boolean.getBoolean("dash") && t>=1 && t<1.65;
				cmd.side=t>=1 && (Double.isNaN(stopAt)||t<stopAt) && (!Boolean.getBoolean("dash")||cmd.dash)?strafe:0;
				cmd.turn = t >= turnAt && (Double.isNaN(stopAt) || t < stopAt) ? turn : spin != 0 && t >= 1.0 ? spin : 0.0;
				cmd.jump = Double.isFinite(jumpAt) && t >= jumpAt && !jumpSent;
				jumpSent |= cmd.jump;
				if (loseLeg >= 0 && !lost && t >= loseAt) {
					plan.lose(loseLeg, s);
					lost = true;
				}
				if (lost && !restored && t >= repairAt) {
					plan.restore(loseLeg, s, ground);
					restored = true;
				}
				int lag = lagJit > 0 ? rnd.nextInt(lagJit + 1) : 0;
				CoreState seen = hist[Math.min(hist.length - 1, lag)];
				if (mounts != null) {
					cmd.pitchDeg=pitchDeg;
					cmd.low = Boolean.getBoolean("low") || pitchDeg<0;
					if (Double.isNaN(resumeAt) && plan.recoverTripod(seen, ground, hull)) resumeAt = t + 1;
					if (hull.lastUsed < 2 || t < resumeAt || plan.lying()) {
						cmd.speed = cmd.side = cmd.turn = 0;
						cmd.brake = true;
					}
				}
				if (leap > 0) {
					if (t>=landedAt+.75 && !Double.isFinite(recoveredAt) && plan.jump==CorePlanner.JUMP_NONE
							&& hull.lastUsed>=2 && seen.tilt()<12 && Math.abs(seen.v[1])<1) recoveredAt=t;
					cmd.low = cmd.compress = !Boolean.getBoolean("noCharge") && (t >= 1.4 && t < 2 || t < landedAt+.25);
					cmd.chargeX=cmd.compress ? -1 : 0;
					if (t>=.6) cmd.pitchDeg=0;
					else cmd.low |= pitchDeg<0;
					if (t >= 1.4 && t <= 2) chargeDepth=Math.max(chargeDepth,plan.h0-s.p[1]);
					if (t >= 2 && flight == null) {
						double x=start[0]-leap+9, floor=groundAt(x,start[2]);
						flight=S50Flight.start(t, seen.p[1], plan.h0, leap, x, floor+plan.h0, start[2]);
					}
					if (t < landedAt + .75) impactDepth=Math.max(impactDepth,flight.y()-s.p[1]);
					if (flight != null && !flight.glide() && t > flight.start()+.5 && seen.v[1] <= 0)
						flight = flight.descend(flight.x(), flight.y(), flight.z());
					cmd.flight = Double.isFinite(landedAt) ? null : flight;
				}
				tg = plan.tick(t, seen, cmd, ground, hull);
				if (flight != null && !Double.isFinite(landedAt) && tg.mode == CoreTargets.LAND) landedAt = t;
				if (System.getenv("CORE_LEG") != null) {
					int li = Integer.parseInt(System.getenv("CORE_LEG"));
					if (plan.poses[li] != null && t >= Double.parseDouble(System.getenv().getOrDefault("CORE_LEG_T", "0"))) System.out.printf(java.util.Locale.ROOT, "L t %.2f mode %d foot %s yaw %.1f miss %.2f hipB %s neutral %s%n", t, plan.mode[li],
							java.util.Arrays.toString(java.util.Arrays.stream(plan.poses[li].foot).map(x -> Math.round(x * 100) / 100.0).toArray()), plan.poses[li].yaw, plan.poses[li].miss,
							java.util.Arrays.toString(legs[li].hip), java.util.Arrays.toString(java.util.Arrays.stream(legs[li].neutral()).map(x -> Math.round(x * 100) / 100.0).toArray()));
				}
				// clipping volume of every leg (bench check)
				double[][][] wps = new double[n][][];
				for (int i = 0; i < n; i++) {
					CorePose p = plan.poses[i];
					if (p == null) continue;
					missMax = plan.mode[i] == CoreTargets.FOOT_PLANTED ? Math.max(missMax, p.miss) : missMax;
					final int own = i;
					double vh0 = volHull;
					volHull = Math.max(volHull, CoreClip.volume(p.points, legs[i].radius, sample, (x, y, z) -> {
						double skip = plan.socketRadius(legs[own]);
						if (Math.pow(x - legs[own].hip[0], 2) + Math.pow(y - legs[own].hip[1], 2) + Math.pow(z - legs[own].hip[2], 2) < skip*skip) return false;
						for (double[] b : boxes) if (x > b[0] && x < b[3] && y > b[1] && y < b[4] && z > b[2] && z < b[5]) return true;
						return false;
					}));
					if (System.getenv("CORE_CLIP") != null && volHull > vh0 + 1e-4) System.out.printf(java.util.Locale.ROOT, "C hull t %.2f leg %d mode %d vol %.4f yaw %.1f pitch %s%n", t, i, plan.mode[i], volHull, p.yaw, java.util.Arrays.toString(p.pitch));
					wps[i] = new double[p.points.length][];
					for (int k = 0; k < p.points.length; k++) wps[i][k] = s.toWorld(p.points[k]);
					final double[] footW = wps[i][wps[i].length - 1];
					final double fr = legs[i].footR + 0.05;
					double vg0 = volGround, vgi = CoreClip.volume(wps[i], legs[i].radius, sample, (x, y, z) -> {
						if (Math.pow(x - footW[0], 2) + Math.pow(y - footW[1], 2) + Math.pow(z - footW[2], 2) < fr * fr) return false;
						// Volume on fractional-height obstacles must use the actual surface, not ceil(top).
						if ("village".equals(terrain)) return y-1.0e-6 < groundAt(x,z);
						return solidAt((int) Math.floor(x), (int) Math.floor(y - 1.0e-6), (int) Math.floor(z));
					});
					volGround = Math.max(volGround, vgi);
					if (System.getenv("CORE_CLIP") != null && vgi > 0.02) System.out.printf(java.util.Locale.ROOT, "C gnd t %.2f leg %d mode %d vol %.4f foot %s%n", t, i, plan.mode[i], vgi,
							java.util.Arrays.toString(java.util.Arrays.stream(p.foot).map(x -> Math.round(x * 100) / 100.0).toArray()));
				}
				for (int i = 0; i < n; i++) {
					for (int j = i + 1; j < n; j++) {
						if (plan.poses[i] == null || plan.poses[j] == null) continue;
						final double[][] pj = plan.poses[j].points;
						final double rj = legs[j].radius;
						double vl0 = volLegs;
						final int ii = i, jj = j;
						volLegs = Math.max(volLegs, CoreClip.volume(plan.poses[i].points, legs[i].radius, sample, (x, y, z) -> {
							for (int k = 0; k + 1 < pj.length; k++) {
								if (CoreClip.segDist(new double[] {x, y, z}, new double[] {x, y, z}, pj[k], pj[k + 1]) < rj) return true;
							}
							return false;
						}));
						if (System.getenv("CORE_CLIP") != null && volLegs > vl0 + 1e-4) System.out.printf(java.util.Locale.ROOT, "C legs t %.2f legs %d(%d) %d(%d) vol %.4f foot %s %s%n", t, ii, plan.mode[ii], jj, plan.mode[jj], volLegs,
								java.util.Arrays.toString(plan.poses[ii].foot), java.util.Arrays.toString(plan.poses[jj].foot));
					}
				}
			}
			// ---- physics step -------------------------------------------------------------------------------------
			if (Double.isFinite(kickAt) && Math.abs(t - kickAt) < DT / 2) {
				double[] rw = s.dirToWorld(new double[] {-dir[2], 0, dir[0]});
				s.v[0] += rw[0] * kickV;
				s.v[2] += rw[2] * kickV;
			}
			if (Double.isFinite(dropAt) && Math.abs(t - dropAt) < DT / 2) {
				// U15 bench: lifted dropH blocks, turned over about the walk's axis, let go (a fall off a ceiling)
				s.p[1] += dropH;
				s.q = CraneRigMath.normalize(CraneRigMath.mul(new double[] {0.0, 0.0, 0.0, 1.0}, s.q));
				for (int c = 0; c < 3; c++) { s.v[c] = 0; s.w[c] = 0; }
			}
			hull.step(t, s, tg, forces);
			if (System.getenv("CORE_NAN") != null && !nanSeen) {
				boolean bad = !Double.isFinite(tg.hD) || tg.upT != null && !Double.isFinite(tg.upT[0] + tg.upT[1] + tg.upT[2]) || !Double.isFinite(tg.vT[0] + tg.vT[1] + tg.vT[2]);
				for (int i = 0; i < n; i++) bad |= !Double.isFinite(forces[i][0] + forces[i][1] + forces[i][2]);
				bad |= !Double.isFinite(s.p[0] + s.p[1] + s.p[2] + s.v[0] + s.w[0] + s.q[0]);
				if (bad) {
					nanSeen = true;
					System.out.printf(java.util.Locale.ROOT, "NAN t %.3f p %s v %s w %s q %s upT %s hN %s hD %.3f vT %s%n", t, java.util.Arrays.toString(s.p), java.util.Arrays.toString(s.v), java.util.Arrays.toString(s.w), java.util.Arrays.toString(s.q), java.util.Arrays.toString(tg.upT), java.util.Arrays.toString(tg.hN), tg.hD, java.util.Arrays.toString(tg.vT));
					for (int i = 0; i < n; i++) System.out.printf(java.util.Locale.ROOT, "NAN leg %d mode %d f %s anchor %s normal %s%n", i, plan.mode[i], java.util.Arrays.toString(forces[i]), java.util.Arrays.toString(plan.anchor[i]), tg.normal == null ? "-" : java.util.Arrays.toString(tg.normal[i]));
				}
			}
			double[] F = {hull.glideX, hull.launchForce - mass * G, hull.glideZ}, tau = {0, 0, 0};
			peakForce = Math.max(peakForce, Math.hypot(Math.hypot(hull.glideX,hull.glideZ),hull.launchForce)/(mass*G));
			if (tg.flight!=null && Boolean.getBoolean("verifyLeap")) {
				if (hull.lastUsed>0 && contactSpeed==0) contactSpeed=-s.v[1];
				if (hull.launchForce>0 && t-flight.start()<.3) {
					powered+=DT;
					takeoffSpeed=Math.hypot(s.v[0],s.v[2]);
				}
				if (s.v[1]<-.5 && s.p[1]-flight.y()>5 && t-flight.start()>.3) {
					descent+=DT;
					double g=1-hull.launchForce/(mass*G);
					if (g<2 || g>2.2) throw new AssertionError("Descent "+g+"g");
				}
			}
			for (int i = 0; i < n; i++) {
				double[] at = hull.lastAt[i];
				if (at == null || forces[i][1] == 0 && forces[i][0] == 0 && forces[i][2] == 0) continue;
				double[] r = {at[0] - s.p[0], at[1] - s.p[1], at[2] - s.p[2]};
				F[0] += forces[i][0]; F[1] += forces[i][1]; F[2] += forces[i][2];
				tau[0] += r[1] * forces[i][2] - r[2] * forces[i][1];
				tau[1] += r[2] * forces[i][0] - r[0] * forces[i][2];
				tau[2] += r[0] * forces[i][1] - r[1] * forces[i][0];
				loadMax = Math.max(loadMax, forces[i][1] / (mass * G / n));
			}
			// the hull's own surface against solid cells (LIMB-9: walls and ceilings too): every point of a 1-block grid on the
			// hull box inside a solid cell is pushed out along the face of that cell it is least deep behind (no deeper than 0.5:
			// a point switching faces deep in a block put energy in); the stiffness shared by the points touching (a hull lying on
			// its side touches with dozens: each at the full stiffness made the explicit step diverge)
			boolean touching = false;
			int pts = 0;
			java.util.List<double[]> cps = new java.util.ArrayList<>();
			for (double[] point : bodyPoints) {
				if (HULL_UP && point[1] != (s50 ? -4 : 0)) continue;
				double[] w = s.toWorld(point);
				int cx = (int) Math.floor(w[0]), cy = (int) Math.floor(w[1] - 1e-9), cz = (int) Math.floor(w[2]);
				if (!solidAt(cx, cy, cz)) continue;
				double best = 9, nx = 0, ny = 0, nz = 0;
				double[][] faces = {{cx + 1 - w[0], 1, 0, 0}, {w[0] - cx, -1, 0, 0}, {cy + 1 - w[1], 0, 1, 0}, {w[1] - cy, 0, -1, 0}, {cz + 1 - w[2], 0, 0, 1}, {w[2] - cz, 0, 0, -1}};
				for (double[] f : faces) {
					if (HULL_UP && f[2] != 1) continue;
					if (f[0] < best && !solidAt(cx + (int) f[1], cy + (int) f[2], cz + (int) f[3])) { best = f[0]; nx = f[1]; ny = f[2]; nz = f[3]; }
				}
				if (best > 1.5) continue;
				cps.add(new double[] {w[0], w[1], w[2], nx, ny, nz, Math.min(best, 0.5)});
			}
			double share = 6.0 / Math.max(6, cps.size());
			for (double[] cp : cps) {
				double nx = cp[3], ny = cp[4], nz = cp[5], depth = cp[6];
				double[] r = {cp[0] - s.p[0], cp[1] - s.p[1], cp[2] - s.p[2]};
				double[] vp = {s.v[0] + s.w[1] * r[2] - s.w[2] * r[1], s.v[1] + s.w[2] * r[0] - s.w[0] * r[2], s.v[2] + s.w[0] * r[1] - s.w[1] * r[0]};
				double vn = vp[0] * nx + vp[1] * ny + vp[2] * nz;
				double k = mass * G / (0.05 * 6) * share, c = 2 * Math.sqrt(k * mass / 6 * share);
				double fn = Math.max(0, k * depth - c * vn);
				double[] vt = {vp[0] - vn * nx, vp[1] - vn * ny, vp[2] - vn * nz};
				double vtl = Math.sqrt(vt[0] * vt[0] + vt[1] * vt[1] + vt[2] * vt[2]);
				double ft = vtl > 1e-6 ? Math.min(0.6 * fn, mass / 6 * share * vtl / DT * 0.3) / vtl : 0;
				double[] fc = {fn * nx - ft * vt[0], fn * ny - ft * vt[1], fn * nz - ft * vt[2]};
				F[0] += fc[0]; F[1] += fc[1]; F[2] += fc[2];
				tau[0] += r[1] * fc[2] - r[2] * fc[1];
				tau[1] += r[2] * fc[0] - r[0] * fc[2];
				tau[2] += r[0] * fc[1] - r[1] * fc[0];
				touching |= ny > 0.5;
				pts++;
			}
			if (System.getenv("CORE_RIGHT") != null && step % 6 == 0 && t > dropAt - 0.1 && t < dropAt + 6) System.out.printf(java.util.Locale.ROOT, "RT %.2f jump %d falling %b used %d y %.2f vy %.2f F %.0f airTau %.0f %.0f %.0f w %.2f %.2f %.2f tilt %.1f%n", t, plan.jump, plan.falling, hull.lastUsed, s.p[1], s.v[1], hull.lastF[1], hull.airTau[0], hull.airTau[1], hull.airTau[2], s.w[0], s.w[1], s.w[2], s.tilt());
			// U15: the righting torque the hull asks for with no foot holding
			tau[0] += hull.airTau[0]; tau[1] += hull.airTau[1]; tau[2] += hull.airTau[2];
			// integrate
			for (int c = 0; c < 3; c++) s.v[c] += F[c] / mass * DT;
			double[] iw = CoreState.mul(s.inertia, s.w);
			double[] gyro = {s.w[1] * iw[2] - s.w[2] * iw[1], s.w[2] * iw[0] - s.w[0] * iw[2], s.w[0] * iw[1] - s.w[1] * iw[0]};
			double[] dw = CoreState.mul(s.invInertia, new double[] {tau[0] - gyro[0], tau[1] - gyro[1], tau[2] - gyro[2]});
			for (int c = 0; c < 3; c++) s.w[c] += dw[c] * DT;
			for (int c = 0; c < 3; c++) s.p[c] += s.v[c] * DT;
			double[] dq = {0, s.w[0] * DT * 0.5, s.w[1] * DT * 0.5, s.w[2] * DT * 0.5};
			double[] qd = CraneRigMath.mul(dq, s.q);
			s.q = CraneRigMath.normalize(new double[] {s.q[0] + qd[0], s.q[1] + qd[1], s.q[2] + qd[2], s.q[3] + qd[3]});
			s.setInertia(ix, iy, iz);
			for (int k = hist.length - 1; k > 0; k--) hist[k] = hist[k - 1];
			hist[0] = s.copy();
			// ---- metrics ------------------------------------------------------------------------------------------
			double tilt = s.tilt();
            if (grip && t >= 2) {
                double gap = wallGrip ? s.p[2]+16 : 56-s.p[1];
                if (hull.lastUsed < 3 || !(Math.abs(tilt-(wallGrip?90:180)) < 2)
                        || !(Math.abs(gap-plan.hOn()) < .5) || wallGrip && Math.abs(s.p[1]-26) > .8)
                    throw new AssertionError("lost grip t="+t+" tilt="+tilt+" gap="+gap+" feet="+hull.lastUsed);
            }
			tiltMax = Math.max(tiltMax, tilt);
			// LIMB-9 wall metrics: highest, falls (dropping faster than 6 m/s), tilt from the target up, distance hung under a ceiling
			wMaxY = Math.max(wMaxY, s.p[1]);
			boolean fallingNow = s.v[1] < -6.0;
			if (fallingNow && !wFalling) wFell++;
			wFalling = fallingNow;
			if (t > 1.0 && plan.jump == CorePlanner.JUMP_NONE && tg != null && tg.upT != null) {
				double[] su = s.up();
				double cu = su[0] * tg.upT[0] + su[1] * tg.upT[1] + su[2] * tg.upT[2];
				wRelTilt = Math.max(wRelTilt, Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, cu)))));
			}
			if (plan.surfaceNormal()[1] < -0.9) {
				double[] sn = plan.surfaceNormal();
				double vn = s.v[0] * sn[0] + s.v[1] * sn[1] + s.v[2] * sn[2];
				wCeil += Math.sqrt(Math.max(0.0, s.v[0] * s.v[0] + s.v[1] * s.v[1] + s.v[2] * s.v[2] - vn * vn)) * DT;
			}
			boolean lyingNow = plan.lying;
			if (touching && !lyingNow && plan.jump == CorePlanner.JUMP_NONE) beltSecs += DT;
			double vh = Math.hypot(s.v[0], s.v[2]);
			if (t > secs * 0.5 && (Double.isNaN(stopAt) || t < stopAt) && speed > 0) { vSum += vh; vN++; }
			if (Double.isFinite(stopAt) && t >= stopAt && Double.isNaN(stopTime) && vh < 0.3 && Math.abs(plan.vCmd) < 1e-9) stopTime = t - stopAt;
			if (speed > 0 && t >= 1.0 && Double.isNaN(accT) && vh >= 0.9 * Math.min(speed, plan.vMax)) accT = t - 1.0;
			if (turn != 0 && t >= turnAt && Double.isNaN(yawAtTurn)) yawAtTurn = plan.heading(s);
			if (turn != 0 && Double.isFinite(yawAtTurn) && Double.isNaN(turned1) && t >= turnAt + 1.0) turned1 = Math.toDegrees(Math.abs(CorePlanner.wrap(plan.heading(s) - yawAtTurn)));
			double yaw = plan.heading(s);
			if (turn == 0 && spin == 0) yawDrift = Math.max(yawDrift, Math.abs(Math.toDegrees(CorePlanner.wrap(yaw - startYaw))));
			if (spin != 0) {
				spun += Math.toDegrees(CorePlanner.wrap(yaw - lastYaw));
				if (Double.isNaN(spinT) && Math.abs(spun) >= 360) spinT = t - 1.0;
			}
			lastYaw = yaw;
			if (Double.isFinite(jumpAt) && t > jumpAt) {
				rise = Math.max(rise, s.p[1] - standY);
				if (plan.jump == CorePlanner.JUMP_LAND || plan.jump == CorePlanner.JUMP_NONE && Double.isFinite(landT)) landTilt = Math.max(landTilt, tilt);
				if (plan.jump == CorePlanner.JUMP_LAND && Double.isNaN(landT)) landT = t;
				if (Double.isFinite(landT) && Double.isNaN(settleT) && plan.jump == CorePlanner.JUMP_NONE && Math.abs(s.v[1]) < 0.3 && Math.abs(s.p[1] - standY) < 0.5)
					settleT = t - landT;
			}
			if (lost && t > loseAt) tiltAfterLose = Math.max(tiltAfterLose, tilt);
			if (System.getenv("CORE_TRACE") != null && step % 3 == 0 && t >= Double.parseDouble(System.getenv("CORE_TRACE"))) {
				StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT, "T %.2f tilt %.2f v %.2f y %.2f z %.2f th %.2f sN %.0f/%.0f/%.0f yref %.2f F %.0f %.0f %.0f used %d |", t, tilt,
						Math.sqrt(s.v[0] * s.v[0] + s.v[1] * s.v[1] + s.v[2] * s.v[2]), s.p[1], s.p[2], plan.cornerTh, plan.surfaceNormal()[0], plan.surfaceNormal()[1], plan.surfaceNormal()[2], tg.yRef, hull.lastF[0], hull.lastF[1], hull.lastF[2], hull.lastUsed));
				for (int i = 0; i < n; i++) sb.append(String.format(java.util.Locale.ROOT, " %d:%d%s%.2f/%.0f", i, plan.mode[i], plan.group[i] == 0 ? "a" : "b",
						plan.poses[i] == null ? -1 : plan.poses[i].miss, hull.lastFeet[i][1] / 1000));
				System.out.println(sb);
			}
			if (System.getenv("CORE_LEGS") != null && step % 3 == 0 && t >= Double.parseDouble(System.getenv("CORE_LEGS").split(":")[0]) && t <= Double.parseDouble(System.getenv("CORE_LEGS").split(":")[1])) {
				StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT, "P %.2f th %.2f p %.1f %.1f %.1f |", t, plan.cornerTh, s.p[0], s.p[1], s.p[2]));
				for (int i = 0; i < n; i++) {
					double[] hw = s.toWorld(legs[i].hip);
					double[] an = plan.anchor[i];
					double dd = an == null ? -1 : Math.sqrt((hw[0] - an[0]) * (hw[0] - an[0]) + (hw[1] - an[1]) * (hw[1] - an[1]) + (hw[2] - an[2]) * (hw[2] - an[2]));
					sb.append(String.format(java.util.Locale.ROOT, " %d:m%d a(%.1f,%.1f,%.1f) r%.2f", i, plan.mode[i], an == null ? 0 : an[0], an == null ? 0 : an[1], an == null ? 0 : an[2], dd / legs[i].reachMax));
				}
				System.out.println(sb);
			}
			if (!(s.p[1] > -50) || !Double.isFinite(s.p[1])) break;
		}
		lyingEnd = plan.lying;
		if (leap==0 && pitchDeg<0) {
			double pitch=Math.toDegrees(Math.asin(s.dirToWorld(dir)[1]));
			System.out.printf(java.util.Locale.ROOT,"S50 pitch %.2f low %.2f support %d%n",pitch,plan.h0-s.p[1],hull.lastUsed);
			if (Math.abs(pitch-Math.max(-16,pitchDeg))>1 || hull.lastUsed<3 || plan.h0-s.p[1]<1)
				throw new AssertionError("Aim pose lost alignment");
		}
		if (leap>0 && flight!=null) {
			double miss = Math.hypot(flight.x()-s.p[0], flight.z()-s.p[2]);
			System.out.printf(java.util.Locale.ROOT,"Leap D %.1f goal %.2f max %.2f touchdown %.3f miss %.2f force %.2fg crouch %.2f/%.2f recover %.2fs push %.3fs fall %.2fs contact %.2f%n",
					leap, flight.apex()-standY, wMaxY-standY, landedAt, miss, peakForce, chargeDepth, impactDepth, recoveredAt-landedAt,powered,descent,contactSpeed);
			if (Boolean.getBoolean("verifyLeap") && (!Double.isFinite(landedAt) || miss>2 || peakForce>61 ||
					powered<.10 || powered>.14 || takeoffSpeed<1 || descent<1 || contactSpeed<7 || contactSpeed>13 ||
					Math.abs(wMaxY-flight.apex())>1 || s.tilt()>5 || plan.jump!=CorePlanner.JUMP_NONE ||
					chargeDepth<legs[0].standH*.22 || chargeDepth>legs[0].standH*.30 ||
					impactDepth<1.5 || impactDepth>3 || Math.abs(s.p[1]-flight.y())>1 ||
					!Double.isFinite(recoveredAt) || recoveredAt-landedAt<.75 || recoveredAt-landedAt>1.75))
				throw new AssertionError("S50 leap did not settle");
			if (Boolean.getBoolean("rejectLeap") && (peakForce>0 || Double.isFinite(landedAt)))
				throw new AssertionError("Unauthorized or uncharged S50 guidance");
		}
		double[] dw = s.dirToWorld(dir);
		double prog = (s.p[0] - start[0]) * dir[0] + (s.p[2] - start[2]) * dir[2];
		if (Boolean.getBoolean("side")) prog = s.p[0] - start[0];
		if (Double.isFinite(repairAt) && (!restored || plan.mode[loseLeg] == CoreTargets.FOOT_LOST
				|| plan.poses[loseLeg] == null || lyingEnd || !(s.tilt() < 20))) throw new AssertionError("repair");
		System.out.printf(java.util.Locale.ROOT, "W maxY %.2f y %.2f z %.2f fell %d relTilt %.1f ceil %.2f surf %.0f/%.0f/%.0f%n", wMaxY, s.p[1], s.p[2], wFell, wRelTilt, wCeil,
				plan.surfaceNormal()[0], plan.surfaceNormal()[1], plan.surfaceNormal()[2]);
		if(cmd.manual) System.out.printf(java.util.Locale.ROOT,"M %.3f %.3f %.3f %.3f %d%n",
				s.p[0]-start[0],start[2]-s.p[2],Math.hypot(s.v[0],s.v[2]),s.tilt(),plan.jump);
		System.out.printf(java.util.Locale.ROOT,
				"R %s %.3f %.2f %.2f %.3f %.4f %.4f %.4f %.3f %.2f %.2f %.3f %.2f %.2f %.2f %.2f %.2f %.3f %d %.3f %.3f %.3f %.1f%n",
				layout, vN > 0 ? vSum / vN : 0.0, tiltMax, yawDrift, beltSecs, volHull, volLegs, volGround, missMax, loadMax, rise,
				Double.isNaN(stopTime) ? -1.0 : stopTime, Double.isNaN(spinT) ? -1.0 : spinT, landTilt, Double.isNaN(settleT) ? -1.0 : settleT,
				tiltAfterLose, prog, plan.strideMax, lyingEnd ? 1 : 0, plan.vMax, s.tilt(), Double.isNaN(accT) ? -1.0 : accT, Double.isNaN(turned1) ? -1.0 : turned1);
	}
}
