package com.yourname.radaraddon.ai.ground.nav;

import com.yourname.radaraddon.ai.ground.GroundModel;

/**
 * The vehicle's passability and cost rules, derived once from its {@link GroundModel} (the single source of truth, PL-007 section 4) and
 * shared by the global search, the smoother and the local layer. Everything is a public field so the harness can mutate one rule at a
 * time and show the matching scenario fail.
 * <ul>
 * <li>Clearance: a cell is drivable for the hull centre when its chamfer distance to the nearest blocked cell centre is at least
 * {@code halfWidth + margin + 0.5} (the half cell between a blocked cell's centre and its face). Cells closer than {@code prefClear} cost
 * extra so routes keep away from walls where there is room.</li>
 * <li>Steps: consecutive cells may differ by at most {@code maxStep} blocks; a bigger difference is a cliff and the cells on both sides
 * of it are blocked outright (so clearance keeps the hull away from the edge).</li>
 * <li>Slopes: the gradient of a cell is measured over ±2 cells (about the hull length, so one-block steps read as 14°, not 45°). A
 * gradient steeper than {@code tanClimb} blocks the cell; otherwise a move is allowed when its along-track component is within
 * ±{@code tanClimb} and its cross-track component within {@code tanSide} (the "straight up, never across" rule), and costs more the
 * steeper it is: uphill up to {@code 1 + uphillCost}, cross slope up to {@code 1 + crossCost}.</li>
 * <li>Classes: road 0.7, open 1.0, soft 1.3, fordable water 1.6, crushable obstacle {@code crushCost} (GV-13, up to {@code crushNeedMax});
 * deeper water, trees, solids, lava and unknown block.</li>
 * </ul>
 * Costs are per metre; {@code minCostPerMeter} (the road factor) keeps the A* heuristic admissible.
 */
public final class GroundNavRules {
	public final GroundModel model;
	public double halfWidth, halfLength, halfDiag, margin = 0.75;
	/** Required chamfer clearance (m) of the hull centre, and the same in eighths of a cell as the chunks store it. */
	public double clearNeed;
	public int clearNeed8;
	/**
	 * GV-20: the clearance (eighths) the cell-level layers ask of a route (search, follower, rejoin): {@link #clearNeed8} for a tracked hull;
	 * half a cell less for a car, whose centre may stand anywhere in its cell — on a 9-wide deck the wheeled IFV's cells of full clearance
	 * were a broken one-row band the search could not connect; the local layer still holds its centre to the full clearance between cell
	 * centres (interpolated).
	 */
	public int routeNeed8;
	/** Clearance (m) beyond which no proximity cost applies. */
	public double prefClear;
	public double tanClimb, tanSide, maxStep, fordDepth;
	/** Planning margin (tan units, ~3°) under both slope limits: the chunk gradient is quantised to 1/64 and the hull is never exactly on the route. */
	public double slopeMargin = 0.05;
	/**
	 * GV-11: half-span (cells) of the least-squares grade (GroundNavMap.gradient) so MC's 1 m block steps average out: ±3 (6 m, most of the
	 * hull) reads a 21° staircase at ≤ 0.43 (the old ±2 central difference: 0.5, over the 0.45 limit).
	 */
	public int gradSpan = 3;
	public double uphillCost = 2.0, downhillCost = 0.5, crossCost = 1.5, proximityCost = 0.6;
	/** Factor on road cells that border non-road cells: paths run inside a road, so straight shortcuts between path vertices stay on it. */
	public double roadEdgeCost = 1.15;
	/** Speed loss on grades: uphill {@code 1 - gradeSlowUp x along/tanClimb}, downhill {@code 1 - gradeSlowDown x |along|/tanClimb}. */
	public double gradeSlowUp = 0.6, gradeSlowDown = 0.3;
	/**
	 * GV-20 (strait: the truss comes down its east viaduct at the road's 0.25 grade and bends 30° on the ramp): on a pitch over
	 * {@code GroundDriver.STEEP} (10°) the driver caps the yaw rate at {@code GroundDriver.STEEP_YAW} (0.12 rad/s, "straight up and down"),
	 * so a tracked vehicle's bend on a grade steeper than {@code steepTan} is planned at ≤ {@code steepYaw} / curvature (0 = off). The nav does not see
	 * the driver (nav compiles alone): the chain bench checks these stay inside the driver's numbers. 0.07 (about 60 % of the driver's cap,
	 * the rest for heading corrections): trained on two strait exports — before integrate 11-06 0.06–0.12 passed, after it (the same S bend,
	 * the approach changed by edits elsewhere on the road) 0.05–0.08; 0.1 failed there.
	 */
	public double steepTan = 0.9 * Math.tan(Math.toRadians(10.0)), steepYaw = 0.07;
	/**
	 * GV-13 (user 11-03: "得让它知道自己的履带是在一定速度上能碾压一点方块清除障碍的"): a {@link GroundCell#CRUSH} column is planned
	 * through when the approach speed it needs is at most {@code crushNeedMax} m/s (a run-up the route gives in a street: single-layer
	 * walls / fences need 0.5, a two-layer brick wall about 3.6 for a 14 t T-72 — not planned), at {@code crushCost} per metre (a detour of
	 * a few metres is still preferred to wrecking a wall); it does not count as an obstacle for the clearance.
	 */
	public double crushNeedMax = 3.0, crushCost = 4.0;
	/** Unknown columns block (PL-007 invariant 3); the harness flips it to show the unloaded-boundary scenario fail. */
	public boolean unknownBlocked = true;
	public final double[] classCost = new double[GroundCell.COUNT];
	public double minCostPerMeter;
	private double invClimb, invSide, invProx, climbLim, sideLim;
	/** Minimum clearance (eighths of a cell) of the four hull corners in the local layer (0.5 m from a blocked face). */
	public int cornerClear8 = 8;
	/**
	 * GV-20: the clearance margin of a car's rules ({@link #forModel} for a car model): the wheeled IFV is 7 m wide, the campaign's road
	 * bridges and tunnels 9 and its town streets 11 wall to wall; with the T-72's 0.75 m its centre had to keep within ±0.25 m of a 9-wide
	 * deck's middle and the local layer found no arc onto it (台架：过桥 / 隧道前停住). Bench sweep 0.0 / 0.1 / 0.15 / 0.2 / 0.3 / 0.5 over the
	 * world marches: 0.1 crosses the river bridge and the tunnel without touching, 0.2+ stops where the bank drops beside a bridge head.
	 * Its hull corners keep the local layer's corner margin.
	 */
	public double carMargin = 0.1;

	public GroundNavRules(GroundModel model) {
		this.model = model;
		halfWidth = 0.5 * model.width;
		halfLength = 0.5 * model.length;
		halfDiag = Math.sqrt(halfWidth * halfWidth + halfLength * halfLength);
		tanClimb = model.tanClimb();
		tanSide = model.tanSide();
		maxStep = model.maxStepBlocks;
		fordDepth = model.fordDepth;
		classCost[GroundCell.UNKNOWN] = Double.POSITIVE_INFINITY;
		classCost[GroundCell.OPEN] = 1.0;
		classCost[GroundCell.ROAD] = 0.7;
		classCost[GroundCell.SOFT] = 1.3;
		classCost[GroundCell.WATER] = 1.6;
		classCost[GroundCell.TREE] = Double.POSITIVE_INFINITY;
		classCost[GroundCell.SOLID] = Double.POSITIVE_INFINITY;
		classCost[GroundCell.LAVA] = Double.POSITIVE_INFINITY;
        if (model == GroundModel.N1000) {
            gradSpan = 6;
            margin = .25;
            uphillCost = .42;
            downhillCost = .15;
            crossCost = .8;
            steepTan = .32;
            crushCost = 1.18;
            classCost[GroundCell.ROAD] = .94;
        }
		refresh();
	}

	/** Recomputes the derived numbers after a field was changed (the harness's mutations call it). */
	/**
	 * GV-10：同一张地图上另一种车的规则（局部层 / 跟线用）：车体尺寸、坡度、台阶、涉水按 {@code m}，代价与开关照抄本规则。同一个模型 = 本规则。
	 * 地图（全局寻路）仍按建图时的规则（游戏里一张图按 T-72）；轮式步战车更宽、爬坡更差，局部层按自己的车体与能力把关。
	 */
	public GroundNavRules forModel(GroundModel m) {
		if (m == null || m == model) return this;
		GroundNavRules r = new GroundNavRules(m);
		r.carMargin = carMargin;
		r.margin = m.car() ? carMargin : margin;
		r.slopeMargin = slopeMargin;
		r.gradSpan = gradSpan;
		r.uphillCost = uphillCost;
		r.downhillCost = downhillCost;
		r.crossCost = crossCost;
		r.proximityCost = proximityCost;
		r.roadEdgeCost = roadEdgeCost;
		r.gradeSlowUp = gradeSlowUp;
		r.gradeSlowDown = gradeSlowDown;
		r.steepTan = steepTan;
		r.steepYaw = steepYaw;
		r.crushNeedMax = crushNeedMax;
		r.crushCost = crushCost;
		r.unknownBlocked = unknownBlocked;
		r.cornerClear8 = cornerClear8;
		System.arraycopy(classCost, 0, r.classCost, 0, classCost.length);
		r.refresh();
		return r;
	}

	public void refresh() {
		classCost[GroundCell.CRUSH] = crushCost;
		clearNeed = halfWidth + margin + 0.5;
		clearNeed8 = (int) Math.ceil(clearNeed * 8.0 - 1.0e-9);
		routeNeed8 = model.car() ? Math.max(0, clearNeed8 - 4) : clearNeed8;
		prefClear = clearNeed + 2.5;
		double m = Double.POSITIVE_INFINITY;
		for (int i = 0; i < classCost.length; i++) if (classCost[i] < m) m = classCost[i];
		minCostPerMeter = m;
		invClimb = 1.0 / tanClimb;
		invSide = 1.0 / tanSide;
		invProx = 1.0 / Math.max(1.0e-9, prefClear - clearNeed);
		climbLim = Math.max(0.05, tanClimb - slopeMargin);
		sideLim = Math.max(0.05, tanSide - slopeMargin);
	}

	/** True when a column of this class / water depth can never carry the hull (before slopes and clearance). */
	public boolean hardBlocked(int cls, double waterDepth) {
		if (cls == GroundCell.UNKNOWN) return unknownBlocked;
		if (GroundCell.hard(cls)) return true;
		if (cls == GroundCell.CRUSH) return !(waterDepth <= crushNeedMax + 1.0e-6);
		return cls == GroundCell.WATER && waterDepth > fordDepth + 1.0e-6;
	}

	/**
	 * Cost of moving {@code len} metres in direction (dirX, dirZ) onto a cell with gradient (gx, gz) (tan units), class {@code cls},
	 * clearance {@code clearM} (m, chamfer) and height change {@code dh}; +inf when the move is not allowed (step, slope direction).
	 * The clearance requirement itself is checked by the caller (searches compare clear8), so the smoother can relax it near the start.
	 */
	public double edgeCost(double len, double dirX, double dirZ, double gx, double gz, int cls, double clearM, double dh) {
		double base = classCost[cls];
		if (base == Double.POSITIVE_INFINITY) return Double.POSITIVE_INFINITY;
		if (dh > maxStep + 0.05 || -dh > maxStep + 0.05) return Double.POSITIVE_INFINITY;
		double along = gx * dirX + gz * dirZ;
		double cross = gx * dirZ - gz * dirX;
		if (cross < 0.0) cross = -cross;
		if (along > climbLim || -along > climbLim) return Double.POSITIVE_INFINITY;
		if (cross > sideLim) return Double.POSITIVE_INFINITY;
		double f = 1.0;
		if (along > 0.0) {
			double u = along * invClimb;
			f += uphillCost * u * u;
		} else if (along < 0.0) {
			f += downhillCost * (-along * invClimb);
		}
		if (cross > 0.0) {
			double c = cross * invSide;
			f += crossCost * c * c;
		}
		if (clearM < prefClear) {
			double p = (prefClear - clearM) * invProx;
			if (p > 1.0) p = 1.0;
			if (p > 0.0) f += proximityCost * p;
		}
		return len * base * f;
	}

	/** True when driving in direction (dirX, dirZ) over a cell with gradient (gx, gz) is within the slope limits. */
	public boolean slopeOk(double dirX, double dirZ, double gx, double gz) {
		double along = gx * dirX + gz * dirZ;
		double cross = gx * dirZ - gz * dirX;
		if (cross < 0.0) cross = -cross;
		return along <= climbLim && -along <= climbLim && cross <= sideLim;
	}

	/** Planning limits actually applied (tan units, margin removed). */
	public double climbLimit() {
		return climbLim;
	}

	public double sideLimit() {
		return sideLim;
	}

	/** Cross-slope component (tan, ≥ 0) of a gradient for a direction. */
	public static double cross(double dirX, double dirZ, double gx, double gz) {
		double c = gx * dirZ - gz * dirX;
		return c < 0.0 ? -c : c;
	}

	/** Along-slope component (tan, positive uphill) of a gradient for a direction. */
	public static double along(double dirX, double dirZ, double gx, double gz) {
		return gx * dirX + gz * dirZ;
	}

	/** Speed (m/s) the vehicle can hold on a gradient with along-track component {@code along} (positive uphill). */
	public double slopeSpeed(double along) {
		double top = model.maxSpeed();
		if (along > 0.0) return top * Math.max(0.25, 1.0 - gradeSlowUp * along / tanClimb);
		return top * Math.max(0.4, 1.0 - gradeSlowDown * (-along) / tanClimb);
	}
}
