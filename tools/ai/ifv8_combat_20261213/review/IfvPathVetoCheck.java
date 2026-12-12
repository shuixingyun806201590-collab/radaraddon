import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Runs production multi-segment body clipping against real Minecraft AABB/Vec3 and production CBC equations. */
public final class IfvPathVetoCheck {
    private static Vec3 v(Vec3d a) { return new Vec3(a.x(), a.y(), a.z()); }
    public static void main(String[] args) throws Exception {
        var intersects = GroundIfvTargets.class.getDeclaredMethod("intersects", AABB.class, Vec3[].class);
        intersects.setAccessible(true);
        for (double crossTrack : new double[] {0.0, 0.3}) {
            Vec3d muzzle = new Vec3d(0, 2, 0), target = new Vec3d(0, 0.9, 200), own = new Vec3d(crossTrack, 0, 0);
            var solution = GunPodBallistics.lead(muzzle, target, Vec3d.ZERO, own);
            if (solution == null) throw new AssertionError("test shot must be solvable");
            Vec3d velocity = GunPodBallistics.launchVelocity(solution.dir(), own);
            Vec3d spawn = muzzle.add(solution.dir().scale(0.45)); // same entity spawn offset as native GunPodCbc
            int segments = Math.max(1, Math.min(8, (int) Math.ceil(solution.ticks() / 3.0)));
            Vec3[] path = new Vec3[segments + 1];
            path[0] = v(muzzle);
            for (int i = 1; i <= segments; i++) path[i] = v(GunPodBallistics.position(spawn, velocity, solution.ticks() * i / segments));
            Vec3 center = path[segments / 2];
            AABB protectedBody = new AABB(center.x-.3, center.y-.9, center.z-.3, center.x+.3, center.y+.9, center.z+.3);
            boolean curved = (boolean) intersects.invoke(null, protectedBody, (Object) path);
            if (!curved) throw new AssertionError("native path must veto a protected body in the arc");
            Vec3[] oldRay = {v(muzzle), v(muzzle.add(solution.dir().scale(target.subtract(muzzle).length())))};
            boolean straight = (boolean) intersects.invoke(null, protectedBody, (Object) oldRay);
            if (crossTrack > 0 && straight) throw new AssertionError("cross-track counterexample must escape the old barrel-only veto");
            System.out.printf(java.util.Locale.ROOT, "cross_track_mps=%.1f segments=%d old_barrel_veto=%s new_native_path_veto=%s%n",
                    crossTrack*20, segments, straight, curved);
        }
    }
}
