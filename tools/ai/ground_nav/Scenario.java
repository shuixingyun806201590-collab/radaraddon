import java.util.ArrayList;
import java.util.List;

/** One harness scenario: terrain, vehicles (x, z, heading, goalX, goalZ), optional platoon, movers, timed terrain edits and gates. */
final class Scenario {
	interface Edit { void apply(SynthTerrain t); }

	String name;
	SynthTerrain terrain;
	final List<double[]> vehicles = new ArrayList<>();
	final List<Mover> movers = new ArrayList<>();
	final List<double[]> editTimes = new ArrayList<>();
	final List<Edit> edits = new ArrayList<>();
	/** Followers after the leader (vehicle 0); 0 = independent vehicles. */
	int platoon;
	double timeLimit = 240.0;
	// gates
	boolean expectArrive = true;
	int expectStatus = -1;
	double maxRatio = 1.3, minClear = 0.25, maxFormationMedian = -1, respreadWithin = -1, minRoadFraction = -1, maxCrestSpeedFraction = -1;
	double crestX = Double.NaN, crestHalf = 6.0;
	int maxPlanTicks = -1, maxChunks = -1;
	boolean expectStuckEvent, expectReplan, allowSlopeStall;
	/**
	 * Side-slope limit (deg) of a conservative vehicle variant for this scenario, NaN = the identified T72 table. The real T72 (5 m wide,
	 * centre of mass 1.0 m up) tips at 66° and its identified side limit (49°) is above its climb limit (26.6°), so the "straight up, never
	 * across" rule never binds for it; the rule is still exercised with a variant whose side limit is below the slopes of the scenario.
	 */
	double sideLimitDeg = Double.NaN;
	String note = "";

	Scenario(String name) {
		this.name = name;
	}

	Scenario vehicle(double x, double z, double heading, double gx, double gz) {
		vehicles.add(new double[] { x, z, heading, gx, gz });
		return this;
	}

	Scenario mover(Mover m) {
		movers.add(m);
		return this;
	}

	Scenario edit(double t, Edit e) {
		editTimes.add(new double[] { t });
		edits.add(e);
		return this;
	}
}
