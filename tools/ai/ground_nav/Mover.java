/** Scripted dynamic obstacle of the harness (player, entity, VS hull): straight legs between waypoints at a constant speed, from a start time. */
final class Mover {
	final double[] px, pz;
	final double speed, radius, startTime;
	final String kind;

	Mover(String kind, double radius, double speed, double startTime, double... pts) {
		this.kind = kind;
		this.radius = radius;
		this.speed = speed;
		this.startTime = startTime;
		int n = pts.length / 2;
		px = new double[n];
		pz = new double[n];
		for (int i = 0; i < n; i++) {
			px[i] = pts[2 * i];
			pz[i] = pts[2 * i + 1];
		}
	}

	/** Position (out[0..1]) and velocity (out[2..3]) at time t. */
	void at(double t, double[] out) {
		double s = Math.max(0.0, t - startTime) * speed;
		for (int i = 0; i + 1 < px.length; i++) {
			double len = Math.hypot(px[i + 1] - px[i], pz[i + 1] - pz[i]);
			if (s <= len) {
				double f = len < 1e-9 ? 0 : s / len;
				out[0] = px[i] + (px[i + 1] - px[i]) * f;
				out[1] = pz[i] + (pz[i + 1] - pz[i]) * f;
				out[2] = len < 1e-9 ? 0 : (px[i + 1] - px[i]) / len * speed;
				out[3] = len < 1e-9 ? 0 : (pz[i + 1] - pz[i]) / len * speed;
				if (t < startTime) {
					out[2] = 0;
					out[3] = 0;
				}
				return;
			}
			s -= len;
		}
		out[0] = px[px.length - 1];
		out[1] = pz[pz.length - 1];
		out[2] = 0;
		out[3] = 0;
	}
}
