import com.yourname.radaraddon.client.eo.RackSeekerProjection;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Analytic projection checks against the production helper and real JOML/MC Vec3. */
final class RackSeekerProjectionCheck {
    private static int checks;
    private static void check(boolean test, String reason) {
        checks++;
        if (!test) throw new AssertionError(reason);
    }
    private static void near(double actual, double expected, String reason) {
        check(Math.abs(actual - expected) < 2e-4, reason + ": " + actual + " != " + expected);
    }
    public static void main(String[] args) {
        RackSeekerProjection p = new RackSeekerProjection();
        Matrix4f view = new Matrix4f();
        Matrix4f lens = new Matrix4f().perspective((float) Math.toRadians(90), 2, .05f, 100000);
        Vec3 origin = new Vec3(0, 0, 0), forward = new Vec3(0, 0, -1);

        check(p.project(view, lens, origin, origin, forward, Double.NaN), "infinite axis projects");
        near(p.screenX(1000), 500, "aligned axis is centered");
        near(p.screenY(500), 250, "aligned axis is centered vertically");
        check(p.onScreen(), "center is visible");

        // A physical rack to the right and below the main camera: known depth adds real parallax.
        Vec3 eye = new Vec3(3, -2, 0);
        check(p.project(view, lens, origin, eye, forward, 10), "finite optical axis projects");
        near(p.normalizedX(), .15, "rack right displacement and aspect ratio");
        near(p.normalizedY(), .2, "rack below camera has positive screen Y");
        near(p.screenX(1000), 575, "rightward marker position");
        near(p.screenY(500), 300, "downward marker position");

        // Moving camera and rack together at a distant world coordinate must not create float jitter.
        Vec3 distantCamera = new Vec3(1000000000, -1000000000, 1000000000);
        Vec3 distantRack = new Vec3(1000000003, -1000000002, 1000000000);
        check(p.project(view, lens, distantCamera, distantRack, forward, 10), "distant finite projection");
        near(p.screenX(1000), 575, "large-coordinate X retains parallax");
        near(p.screenY(500), 300, "large-coordinate Y retains parallax");
        check(p.project(view, lens, new Vec3(1, 0, 0), eye, forward, 10), "camera alone moves");
        near(p.screenX(1000), 550, "main-camera shoulder motion changes marker position");

        // Direction-only projection is translation invariant, and does not manufacture a wing offset.
        check(p.project(view, lens, distantCamera, eye, forward, 0), "no depth uses direction");
        near(p.screenX(1000), 500, "no fake unmeasured offset");
        check(p.project(new Matrix4f().translate(100, -200, 300), lens, null, null, forward, -1),
                "direction ignores view translation");
        near(p.screenX(1000), 500, "direction w=0 ignores translation X");
        near(p.screenY(500), 250, "direction w=0 ignores translation Y");

        // Known-depth projection normalizes the optical axis; vector scale cannot change range.
        check(p.project(view, lens, origin, eye, new Vec3(0, 0, -12), 10), "scaled look accepted");
        near(p.screenX(1000), 575, "known range independent of vector length");
        check(p.project(new Matrix4f().rotateY((float) Math.toRadians(90)), lens,
                origin, origin, new Vec3(1, 0, 0), Double.NaN), "rotated main camera");
        near(p.screenX(1000), 500, "sideways optical axis aligns with sideways camera");

        // FOV must come from the real projection. Narrowing it magnifies a measured angular separation.
        Vec3 offsetLook = new Vec3(.2, .1, -1);
        check(p.project(view, lens, origin, eye, offsetLook, 0), "off-axis ray");
        near(p.screenX(1000), 550, "wide-FOV ray X");
        near(p.screenY(500), 225, "wide-FOV ray Y");
        Matrix4f zoom = new Matrix4f().perspective((float) (2 * Math.atan(.5)), 2, .05f, 100000);
        check(p.project(view, zoom, origin, eye, offsetLook, 0), "zoomed ray");
        near(p.screenX(1000), 600, "double magnification X");
        near(p.screenY(500), 200, "double magnification Y");

        check(p.project(view, lens, origin, eye, new Vec3(4, 0, -1), 0), "front but outside view retained");
        check(!p.onScreen(), "offscreen is reported separately");
        near(p.screenX(1000), 1500, "true direction is not clamped to edge");
        check(!p.project(view, lens, origin, eye, new Vec3(0, 0, 1), 0), "behind is rejected");
        check(!p.valid() && Double.isNaN(p.screenX(1000)), "failure clears previous marker");
        check(!p.project(view, lens, origin, eye, Vec3.ZERO, 0), "zero axis rejected");
        check(!p.project(view, lens, origin, eye, new Vec3(Double.NaN, 0, -1), 0), "nonfinite axis rejected");
        check(!p.project(view, lens, new Vec3(Double.NaN, 0, 0), eye, forward, 10), "nonfinite camera rejected");
        check(!p.project(view, lens, origin, new Vec3(0, Double.POSITIVE_INFINITY, 0), forward, 10), "nonfinite eye rejected");
        check(!p.project(new Matrix4f().m00(Float.NaN), lens, origin, eye, forward, 0), "nonfinite matrix rejected");
        check(!p.project(view, lens, origin, origin, forward, .000001), "near-zero camera depth rejected");
        check(!p.project(view, lens, origin, eye, new Vec3(1, 0, 0), 0), "camera-plane axis rejected");
        p.clear();
        check(!p.valid() && !p.onScreen(), "explicit lifecycle clear");
        System.out.println("PASS " + checks + " production optical-axis projection checks; real MC Vec3/JOML; no GL/gameplay claim");
    }
}
