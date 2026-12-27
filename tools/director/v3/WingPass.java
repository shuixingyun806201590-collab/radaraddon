package field92probe;

import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.ai.tac.GaMode;
import com.yourname.radaraddon.ai.tac.GaPilot;
import com.yourname.radaraddon.ai.tac.GaTarget;
import com.yourname.radaraddon.ai.tac.GaWing;
import com.yourname.radaraddon.ai.tac.TacPicture;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Read-only end-of-tick observations. Assignment, aiming, release and pull-up belong to GA. */
final class WingPass {
    private static final VarHandle TARGET, STEERING, FLIGHT, LAST;
    static {
        try {
            var lookup = MethodHandles.privateLookupIn(GaPilot.class, MethodHandles.lookup());
            TARGET = lookup.findVarHandle(GaPilot.class, "target", GaTarget.class);
            STEERING = lookup.findVarHandle(GaPilot.class, "steering", boolean.class);
            FLIGHT = lookup.findVarHandle(GaPilot.class, "flight", GaWing.class);
            LAST = lookup.findVarHandle(GaPilot.class, "last", TacPicture.class);
        } catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private final Vec3[] positions = new Vec3[2];
    private final long[] previous = new long[2], confirmed = new long[2];
    private int sortie = -1;
    private String objective;
    private boolean paired, complete;

    boolean observe(ServerLevel level, long[] ids, GaPilot[] pilots, WingAmmo ammo, int rec) {
        ammo.sample();
        for (int i = 0; i < 2; i++) {
            if(complete && (GaDriver.pilot(ids[i])!=pilots[i] || VsPhysics.loadedShipById(level,ids[i])==null))
                return true;
            positions[i] = pose(level, ids[i]);
            if (GaDriver.pilot(ids[i]) != pilots[i]) {
                if (!complete) throw new IllegalStateException("lost original GA pilot " + ids[i]);
                return true;
            }
        }
        GaPilot lead = pilots[0], wing = pilots[1];
        boolean formation = lead.leaderId() == ids[0] && wing.leaderId() == ids[0]
                && lead.formationSize() == 2 && wing.formationRank() == 1 && ((GaWing) FLIGHT.get(lead)).mixedStrike;
        if (paired != formation) {
            paired = formation;
            V3.note("WING_FORM rec=" + rec + " paired=" + paired + " leader=" + ids[0] + " wing=" + ids[1]
                    + " spacing=" + positions[0].distanceTo(positions[1]));
        }
        for (int i = 0; i < 2; i++) {
            GaPilot p = pilots[i];
            long count = i == 0 ? p.bombShots() : p.gunRounds();
            long delta = count - previous[i];
            previous[i] = count;
            if (delta == 0 && rec % 20 != 0) continue;
            GaTarget t = (GaTarget) TARGET.get(p);
            String target = t == null || t.point ? "-" : t.shipId > 0 ? "ship_" + t.shipId
                    : t.player == null ? "-" : "player_" + t.player;
            var picture = (TacPicture) LAST.get(p);
            int pass = p.leaderPass();
            boolean steering = (boolean) STEERING.get(lead) && (boolean) STEERING.get(wing);
            boolean eligible = paired && steering && pass >= 0 && !target.equals("-") && rec >= 0
                    && delta > 0 && ammo.fired(i) == delta;
            V3.note((delta > 0 ? "WING_FIRE" : "WING_TRACK") + " rec=" + rec + " leader=" + p.leaderId()
                    + " pass=" + pass + " ship=" + ids[i] + " weapon=" + (i == 0 ? "BOMB" : "GUN")
                    + " count=" + delta + " joined=" + ammo.fired(i) + " target=" + target
                    + " mode=" + p.mode() + " paired=" + paired + " steering=" + steering
                    + " agl=" + (picture == null ? "-" : picture.agl) + " pos=" + vector(positions[i])
                    + " aim=" + (t == null ? "-" : vector(t.pos)) + " eligible=" + eligible);
            if (!eligible || complete) continue;
            if (sortie != pass) {
                sortie = pass;
                objective = target;
                confirmed[0] = confirmed[1] = 0;
            }
            if (target.equals(objective)) confirmed[i] += delta;
        }
        if (!complete && paired && confirmed[0] > 0 && confirmed[1] > 0
                && lead.mode() == GaMode.EGRESS && wing.mode() == GaMode.EGRESS) {
            complete = true;
            V3.note("WING_PASS rec=" + rec + " leader=" + ids[0] + " wing=" + ids[1] + " pass=" + sortie
                    + " gunRounds=" + confirmed[1] + " bombShots=" + confirmed[0] + " target=" + objective + " egress=2");
        }
        return complete;
    }

    // Same ship tuple, quaternion order, Euler convention and velocity units as DirectorScene.ship.
    private static Vec3 pose(ServerLevel level, long id) {
        var hull = VsPhysics.recordedRig(level, id);
        Object ship = VsPhysics.loadedShipById(level, id);
        if (hull == null || ship == null) throw new IllegalStateException("unloaded aircraft " + id);
        var q = hull.pose();
        Vec3 pos = q.point(), v = VsPhysics.linearVelocity(ship);
        var rotation = new Quaterniond(q.x(), q.y(), q.z(), q.w()).getEulerAnglesYXZ(new Vector3d());
        V3.note("WING_POSE {\"id\":\"ship_" + id + "\",\"kind\":\"ship\",\"type\":\"valkyrienskies:ship\",\"pos\":"
                + vector(pos) + ",\"yaw\":" + (-Math.toDegrees(rotation.y)) + ",\"pitch\":" + Math.toDegrees(rotation.x)
                + ",\"roll\":" + Math.toDegrees(rotation.z) + ",\"vel\":" + vector(v)
                + ",\"quat\":[" + q.x() + "," + q.y() + "," + q.z() + "," + q.w()
                + "],\"pivot\":" + vector(hull.pivot()) + ",\"scale\":" + vector(hull.scale()) + "}");
        return pos;
    }

    static String vector(Vec3 v) {
        if (!Double.isFinite(v.x + v.y + v.z)) throw new IllegalStateException("invalid aircraft vector");
        return "[" + v.x + "," + v.y + "," + v.z + "]";
    }
}
