package com.yourname.radaraddon.ai.ground.nav;

/**
 * What the navigation wants from the drive layer this tick (PL-007 section 6: GV-2 → GV-1's GroundDriver). The driver executes and
 * protects (gear, slip, roll / pitch guards); it never has to interpret the route. One mutable instance per vehicle, rewritten every
 * tick by {@link GroundNavPilot#tick}.
 * <ul>
 * <li>{@link #STOP}: brake to a standstill ({@code speed} = 0).</li>
 * <li>{@link #DRIVE}: hold ground speed {@code speed} (m/s, negative = reverse) and curvature {@code curvature} (1/m, positive = heading
 * increases, i.e. {@code yawRate = speed * curvature}); {@code heading} is the heading the nav expects to be on after the first
 * second, for a driver that steers on heading instead of curvature.</li>
 * <li>{@link #PIVOT}: turn in place to {@code heading} (speed 0); the driver reports done through the state it feeds back.</li>
 * </ul>
 * {@code stopX/stopZ} is the point the route ends at and {@code stopDistance} the arc length left to it (so the driver can plan its own
 * braking); {@code urgent} marks an emergency brake (collision ahead) rather than a plan. {@code stopClear} (GV-7) says whether the
 * straight line from the hull to the stop point is clear of every contact's hull sweep, i.e. whether the driver may run its own point
 * approach there (it is not checked against contacts by anything else).
 */
public final class GroundDriveIntent {
	public static final int STOP = 0, DRIVE = 1, PIVOT = 2;
	public int mode = STOP;
	public double speed, curvature, heading;
	public double stopX, stopZ, stopDistance;
	public boolean urgent;
	/** GV-7: the straight run (and a turn in place) from the hull to {@code stopX/stopZ} keeps clear of every contact ({@link GroundNavPilot#tick}). */
	public boolean stopClear = true;
	/**
	 * GV-10: how far (m) the hull may still be from {@code stopX/stopZ} when the navigation has arrived and the driver's stop-point mode takes
	 * over (NaN = the bridge's default 3 m). A car arrives early (its stop point may lie inside its turning circle) and the driver backs and
	 * fills the rest.
	 */
	public double settle = Double.NaN;
	/** Short constant reason for logs / replay ("route", "pivot", "yield", "blocked", "arrived", ...). */
	public String why = "idle";

	public void stop(String why, boolean urgent) {
		mode = STOP;
		speed = 0.0;
		curvature = 0.0;
		this.urgent = urgent;
		this.why = why;
	}

	public void drive(double speed, double curvature, double heading, String why) {
		mode = DRIVE;
		this.speed = speed;
		this.curvature = curvature;
		this.heading = heading;
		urgent = false;
		this.why = why;
	}

	public void pivot(double heading, String why) {
		mode = PIVOT;
		speed = 0.0;
		curvature = 0.0;
		this.heading = heading;
		urgent = false;
		this.why = why;
	}
}
