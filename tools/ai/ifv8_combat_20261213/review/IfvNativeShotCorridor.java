import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;

/** Independent review probe: runs the existing production CBC ballistic equations, no fake weapon implementation. */
public final class IfvNativeShotCorridor {
    public static void main(String[] args) {
        Vec3d muzzle = new Vec3d(0, 2, 0), target = new Vec3d(0, 0.9, 200);
        Vec3d own = new Vec3d(0.3, 0, 0); // existing IFV8 6 m/s cross-track motion
        var solution = GunPodBallistics.lead(muzzle, target, Vec3d.ZERO, own);
        if (solution == null) throw new AssertionError("representative 200m shot must be solvable");
        Vec3d velocity = GunPodBallistics.launchVelocity(solution.dir(), own);
        Vec3d midway = GunPodBallistics.position(muzzle, velocity, solution.ticks() * 0.5);
        Vec3d offset = midway.subtract(muzzle);
        Vec3d barrelClosest = muzzle.add(solution.dir().scale(offset.dot(solution.dir())));
        double miss = midway.subtract(barrelClosest).length();
        if (miss < 0.7) throw new AssertionError("expected barrel-only safety line to omit a body on the real trajectory");
        Vec3d impact = GunPodBallistics.position(muzzle, velocity, solution.ticks());
        if (impact.subtract(target).length() > 1.0e-7) throw new AssertionError("production ballistic solution must still hit the target");
        System.out.printf(java.util.Locale.ROOT,
                "native_speed_mps=%.1f flight_ticks=%.4f midpoint=(%.5f,%.5f,%.5f) barrel_distance=%.5f impact_error=%.12f%n",
                GunPodBallistics.SPEED * 20, solution.ticks(), midway.x(), midway.y(), midway.z(), miss, impact.subtract(target).length());
        var tooFar = GunPodBallistics.lead(muzzle, new Vec3d(0, 0.9, 240), Vec3d.ZERO, own);
        if (tooFar != null) throw new AssertionError("this baseline's 240m shot must be outside its native lifetime");
        System.out.println("native_240m_solution=null; 250m target-acquisition radius can retain an unfireable target");
    }
}
