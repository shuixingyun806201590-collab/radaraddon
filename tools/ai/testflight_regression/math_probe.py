#!/usr/bin/env python3
"""Compile and exercise the actual production TestFlightMath, without MC/VS/JOML stubs.

This is a numerical unit regression, not a Gradle build or a real-game/VS integration test.
Uses the installed Java compiler module where no javac launcher is present. Source/target 17
checks Java language/bytecode compatibility; it does not substitute for the Java 17 ABI gate.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile


JAVA = r'''
import com.yourname.radaraddon.testflight.TestFlightMath;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class TestFlightMathProbe {
    private static int assertions;
    private static final List<String> groups = new ArrayList<>();
    private static final double[] ID = {0, 0, 0, 1};

    public static void main(String[] args) {
        directionAndUnits();
        feedbackLimits();
        velocityTrajectories();
        hoverTrajectories();
        attitudeRepresentations();
        attitudeFrameCovariance();
        attitudeTrajectories();
        inertiaFrames();
        invalidInputs();
        bodyMountedLookDoesNotTurnAttitude();
        System.out.println("{\"assertions\":" + assertions + ",\"groups\":[\""
                + String.join("\",\"", groups) + "\"]}");
    }

    private static void check(boolean ok, String label) {
        assertions++;
        if (!ok) throw new AssertionError(label);
    }

    private static void near(double actual, double expected, double tol, String label) {
        check(Double.isFinite(actual) && Math.abs(actual - expected) <= tol,
                label + " expected=" + expected + " actual=" + actual);
    }

    private static void vector(double[] a, double[] b, double tol, String label) {
        check(a != null && a.length == b.length, label + " shape");
        for (int i = 0; i < b.length; i++) near(a[i], b[i], tol, label + " axis " + i);
    }

    private static double length(double[] a) {
        double s = 0.0;
        for (double v : a) s += v * v;
        return Math.sqrt(s);
    }

    private static void directionAndUnits() {
        vector(TestFlightMath.targetVelocity(0, 0, -2, 60), new double[]{0, 0, -60}, 0, "60 m/s, no x20");
        vector(TestFlightMath.targetVelocity(0, 5, 0, 60), new double[]{0, 60, 0}, 0, "upward gaze");
        vector(TestFlightMath.targetVelocity(0, -1, 0, 60), new double[]{0, -60, 0}, 0, "downward gaze");
        vector(TestFlightMath.targetVelocity(0, 0, 0, 0), new double[3], 0, "zero-speed stop");
        near(length(TestFlightMath.targetVelocity(3, -4, 12, 1000)), 1000, 1e-10, "diagonal speed norm");
        near(length(TestFlightMath.targetVelocity(Double.MAX_VALUE, Double.MAX_VALUE, 0, 60)), 60, 1e-12, "huge normalized direction");
        vector(TestFlightMath.targetVelocity(Double.MIN_VALUE, 0, 0, 60), new double[]{60, 0, 0}, 0, "subnormal direction");
        near(TestFlightMath.norm(3e200, 4e200, 0), 5e200, 1e185, "hypot avoids overflow");
        groups.add("direction-speed-units-and-extreme-normalization");
    }

    private static void feedbackLimits() {
        vector(TestFlightMath.acceleration(5, 6, 7, 5, 6, 7), new double[]{0, 10, 0}, 0, "gravity feed-forward");
        vector(TestFlightMath.acceleration(1, 2, -3, 0, 0, 0), new double[]{5, 20, -15}, 0, "unsaturated gain");
        double[] a = TestFlightMath.acceleration(1000, 1000, 1000, 0, 0, 0);
        a[1] -= TestFlightMath.GRAVITY;
        near(length(a), 30, 1e-12, "cap is total norm, not each axis");
        near(a[0], a[1], 1e-12, "isotropic cap");
        near(a[1], a[2], 1e-12, "isotropic cap 2");
        double[] huge = TestFlightMath.acceleration(1e300, 1e300, 1e300, 0, 0, 0);
        check(huge != null && TestFlightMath.finite(huge), "finite extreme error bounded");
        huge[1] -= 10;
        near(length(huge), 30, 1e-12, "scaled saturation avoids overflow");
        near(length(TestFlightMath.hoverVelocity(20, 20, 20, 0, 0, 0)), 15, 1e-12, "hover velocity norm cap");
        groups.add("vector-feedback-caps-and-gravity-feed-forward");
    }

    private static double[] integrateVelocity(double[] initial, double[] target, int hz, double seconds) {
        double[] v = initial.clone();
        for (int i = 0; i < (int) (hz * seconds); i++) {
            double[] a = TestFlightMath.acceleration(target[0], target[1], target[2], v[0], v[1], v[2]);
            check(a != null, "trajectory acceleration finite");
            a[1] -= 10; // Actual environmental gravity: controller's feed-forward must cancel it.
            check(length(a) <= 30.000000001, "trajectory feedback cap");
            for (int k = 0; k < 3; k++) v[k] += a[k] / hz;
        }
        return v;
    }

    private static void velocityTrajectories() {
        for (int hz : new int[]{20, 60, 120}) {
            double[] target = TestFlightMath.targetVelocity(3, 4, -5, 60);
            double[] v = integrateVelocity(new double[3], target, hz, 10);
            vector(v, target, 1e-7, "3D acquisition at " + hz + " Hz");
            vector(integrateVelocity(v, new double[3], hz, 10), new double[3], 1e-7, "braking at " + hz + " Hz");
            double[] reverse = {-target[0], -target[1], -target[2]};
            vector(integrateVelocity(v, reverse, hz, 12), reverse, 1e-7, "180-degree velocity reversal at " + hz + " Hz");
            vector(integrateVelocity(new double[3], new double[]{0, -60, 0}, hz, 10),
                    new double[]{0, -60, 0}, 1e-7, "descent target at " + hz + " Hz");
            vector(integrateVelocity(new double[]{0, 0, 1000}, new double[]{0, 0, 1000}, hz, 2),
                    new double[]{0, 0, 1000}, 1e-9, "1000 m/s equilibrium at " + hz + " Hz");
            vector(integrateVelocity(new double[3], new double[]{0, 0, 1000}, hz, 40),
                    new double[]{0, 0, 1000}, 1e-7, "1000 m/s bounded acquisition at " + hz + " Hz");
        }
        groups.add("velocity-climb-descent-brake-reversal-at-20-60-120hz");
    }

    private static void hoverTrajectories() {
        for (int hz : new int[]{20, 60, 120}) {
            double[] anchor = {100.5, 500.25, -1000.75};
            double[] p = anchor.clone(), v = {60, -5, -10};
            for (int step = 0; step < hz * 35; step++) {
                double[] target = TestFlightMath.hoverVelocity(p[0], p[1], p[2], anchor[0], anchor[1], anchor[2]);
                double[] a = TestFlightMath.acceleration(target[0], target[1], target[2], v[0], v[1], v[2]);
                a[1] -= 10;
                for (int k = 0; k < 3; k++) { v[k] += a[k] / hz; p[k] += v[k] / hz; }
            }
            vector(p, anchor, 1e-5, "hover recovers anchor at " + hz + " Hz");
            vector(v, new double[3], 1e-5, "hover arrests velocity at " + hz + " Hz");
        }
        groups.add("hover-position-recovery-with-initial-momentum");
    }

    private static double[] quaternion(double x, double y, double z, double angle) {
        double n = Math.sqrt(x*x + y*y + z*z), s = Math.sin(angle / 2) / n;
        return new double[]{x*s, y*s, z*s, Math.cos(angle / 2)};
    }

    private static double[] multiply(double[] a, double[] b) {
        return new double[]{a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1],
                a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0],
                a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3],
                a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]};
    }

    private static double[] negative(double[] a) {
        double[] out = a.clone();
        for (int i = 0; i < out.length; i++) out[i] = -out[i];
        return out;
    }

    private static void attitudeRepresentations() {
        vector(TestFlightMath.angularAcceleration(ID, ID, 0, 0, 0), new double[3], 0, "identity hold");
        vector(TestFlightMath.angularAcceleration(quaternion(0, 1, 0, .1), ID, 0, .2, 0),
                new double[]{0, -.2, 0}, 1e-12, "attitude radians and world damping");
        for (double angle : new double[]{0, 1e-13, .1, 1, Math.PI-1e-9, Math.PI, Math.PI+1e-9}) {
            double[] q = quaternion(-1, 2, -3, angle);
            double[] a = TestFlightMath.angularAcceleration(q, ID, .1, -.2, .3);
            vector(TestFlightMath.angularAcceleration(negative(q), ID, .1, -.2, .3), a, 1e-12, "q/-q target at " + angle);
            vector(TestFlightMath.angularAcceleration(q, negative(ID), .1, -.2, .3), a, 1e-12, "q/-q current at " + angle);
            check(length(a) <= 3.000000000001, "angular acceleration cap");
        }
        vector(TestFlightMath.angularAcceleration(new double[]{1,0,0,0}, ID,0,0,0),
                TestFlightMath.angularAcceleration(new double[]{-1,0,0,-0.0}, ID,0,0,0), 0, "exact 180 deg sign canonicalization");
        vector(TestFlightMath.normalizeQuaternion(new double[]{0,0,0,1e300}), ID, 0, "huge quaternion normalizes");
        vector(TestFlightMath.normalizeQuaternion(new double[]{0,0,0,Double.MIN_VALUE}), ID, 0, "subnormal quaternion normalizes");
        groups.add("quaternion-shortest-arc-sign-equivalence-and-half-turns");
    }

    private static void attitudeFrameCovariance() {
        Random random = new Random(1202026);
        for (int n = 0; n < 250; n++) {
            double[] current = quaternion(random.nextDouble(), random.nextDouble(), random.nextDouble(),
                    (random.nextDouble() - .5) * 6);
            double[] axis = {random.nextDouble()-.5, random.nextDouble()-.5, random.nextDouble()-.5};
            double len = length(axis);
            for (int i=0;i<3;i++) axis[i] /= len;
            double angle = .01 + random.nextDouble()*.2;
            double[] target = multiply(quaternion(axis[0],axis[1],axis[2],angle),current);
            vector(TestFlightMath.angularAcceleration(target,current,0,0,0),
                    new double[]{axis[0]*angle*8,axis[1]*angle*8,axis[2]*angle*8},1e-12,
                    "world error independent of current body rotation " + n);
        }
        groups.add("world-space-attitude-error-250-arbitrary-frames");
    }

    private static void attitudeTrajectories() {
        for (int hz : new int[]{20,60,120}) {
            double[] q = quaternion(1,-2,3,Math.PI-.001), w={.4,-.2,.7};
            for (int step=0;step<hz*14;step++) {
                double[] a = TestFlightMath.angularAcceleration(ID,q,w[0],w[1],w[2]);
                for(int k=0;k<3;k++)w[k]+=a[k]/hz;
                double omega=length(w);
                if(omega>0)q=multiply(quaternion(w[0],w[1],w[2],omega/hz),q);
                q=TestFlightMath.normalizeQuaternion(q);
            }
            double error=2*Math.atan2(Math.sqrt(q[0]*q[0]+q[1]*q[1]+q[2]*q[2]),Math.abs(q[3]));
            near(error,0,1e-6,"attitude captured pose convergence at "+hz+" Hz");
            near(length(w),0,1e-6,"spin arrested at "+hz+" Hz");
        }
        groups.add("bounded-attitude-recovery-near-180deg-at-20-60-120hz");
    }

    // Independent Rodrigues rotation for the inertia-coordinate regression.
    private static double[] rodrigues(double[] q,double[] v,boolean inverse) {
        double s=Math.sqrt(q[0]*q[0]+q[1]*q[1]+q[2]*q[2]);
        if(s<1e-14)return v.clone();
        double[] a={q[0]/s,q[1]/s,q[2]/s};
        double angle=2*Math.atan2(s,q[3])*(inverse?-1:1),c=Math.cos(angle),si=Math.sin(angle);
        double dot=a[0]*v[0]+a[1]*v[1]+a[2]*v[2];
        return new double[]{v[0]*c+(a[1]*v[2]-a[2]*v[1])*si+a[0]*dot*(1-c),
                v[1]*c+(a[2]*v[0]-a[0]*v[2])*si+a[1]*dot*(1-c),
                v[2]*c+(a[0]*v[1]-a[1]*v[0])*si+a[2]*dot*(1-c)};
    }

    private static double[] solve(double[] matrix,double[] rhs) {
        double[][] m={{matrix[0],matrix[1],matrix[2],rhs[0]},
                {matrix[3],matrix[4],matrix[5],rhs[1]},{matrix[6],matrix[7],matrix[8],rhs[2]}};
        for(int col=0;col<3;col++) {
            int pivot=col;
            for(int row=col+1;row<3;row++)if(Math.abs(m[row][col])>Math.abs(m[pivot][col]))pivot=row;
            double[] temp=m[col];m[col]=m[pivot];m[pivot]=temp;
            double div=m[col][col];
            for(int k=col;k<4;k++)m[col][k]/=div;
            for(int row=0;row<3;row++)if(row!=col) {
                double factor=m[row][col];
                for(int k=col;k<4;k++)m[row][k]-=factor*m[col][k];
            }
        }
        return new double[]{m[0][3],m[1][3],m[2][3]};
    }

    private static void inertiaFrames() {
        double[] diagonal={2,0,0,0,8,0,0,0,20};
        vector(TestFlightMath.torque(quaternion(0,0,1,Math.PI/2),diagonal,new double[]{1,2,3}),
                new double[]{8,4,60},1e-12,"anisotropic tensor rotates to world axes");
        double[] offdiag={4,1,0,1,3,.5,0,.5,2};
        vector(TestFlightMath.torque(ID,offdiag,new double[]{1,2,3}),
                new double[]{6,8.5,7},0,"off-diagonal inertia retained");
        double[] slender={1,0,0,0,1000000,0,0,0,1000000};
        vector(TestFlightMath.torque(ID,slender,new double[]{1,0,0}),
                new double[]{1,0,0},0,"long thin hull never uses largest inertia on roll axis");
        Random r=new Random(31415926);
        for(int n=0;n<250;n++) {
            double[] q=quaternion(r.nextDouble(),r.nextDouble(),r.nextDouble(),r.nextDouble()*6);
            double[] alpha={r.nextDouble()-.5,r.nextDouble()-.5,r.nextDouble()-.5};
            double[] torque=TestFlightMath.torque(q,offdiag,alpha);
            double[] recovered=rodrigues(q,solve(offdiag,rodrigues(q,torque,true)),false);
            vector(recovered,alpha,1e-12,"independent inverse inertia reconstructs world alpha "+n);
        }
        groups.add("full-body-inertia-known-offdiagonal-anisotropic-and-250-frames");
    }

    private static void invalidInputs() {
        check(TestFlightMath.targetVelocity(0,0,0,60)==null,"zero direction rejected");
        check(TestFlightMath.targetVelocity(1,0,0,-1)==null,"negative speed rejected");
        check(TestFlightMath.targetVelocity(Double.NaN,0,0,0)==null,"NaN is invalid even at zero speed");
        check(TestFlightMath.acceleration(0,0,0,Double.POSITIVE_INFINITY,0,0)==null,"infinite velocity rejected");
        check(TestFlightMath.acceleration(Double.MAX_VALUE,0,0,-Double.MAX_VALUE,0,0)==null,"overflow difference rejected");
        check(TestFlightMath.hoverVelocity(0,0,0,Double.NaN,0,0)==null,"NaN hover anchor rejected");
        check(TestFlightMath.normalizeQuaternion(new double[4])==null,"zero quaternion rejected");
        check(TestFlightMath.normalizeQuaternion(new double[]{0,0,0,Double.NaN})==null,"NaN quaternion rejected");
        check(TestFlightMath.angularAcceleration(ID,ID,0,Double.NaN,0)==null,"NaN angular velocity rejected");
        check(TestFlightMath.angularAcceleration(null,ID,0,0,0)==null,"missing target rejected");
        check(TestFlightMath.torque(ID,null,new double[3])==null,"missing inertia rejected");
        check(TestFlightMath.torque(ID,new double[]{1,0,0,0,-1,0,0,0,1},new double[3])==null,"negative inertia rejected");
        check(TestFlightMath.torque(ID,new double[]{1,2,0,2,1,0,0,0,1},new double[3])==null,"indefinite inertia rejected");
        check(TestFlightMath.torque(ID,new double[]{1,1,0,0,1,0,0,0,1},new double[3])==null,"nonsymmetric inertia rejected");
        check(TestFlightMath.torque(ID,new double[]{1,0,0,0,1,0,0,0,Double.NaN},new double[3])==null,"NaN inertia rejected");
        check(TestFlightMath.torque(ID,new double[]{1,0,0,0,1,0,0,0,1},new double[]{1,Double.NaN,1})==null,"NaN alpha rejected");
        groups.add("invalid-inputs-fail-closed-without-nan-forces");
    }

    private static void bodyMountedLookDoesNotTurnAttitude() {
        double[] captured=quaternion(1,2,3,.8),current=captured.clone();
        double[] localSideLook={1,0,0};
        double[] worldLook=rodrigues(current,localSideLook,false);
        for(int step=0;step<300;step++) {
            double[] target=TestFlightMath.targetVelocity(worldLook[0],worldLook[1],worldLook[2],60);
            near(length(target),60,1e-10,"sideways seat gaze still supplies 3D travel velocity");
            vector(TestFlightMath.angularAcceleration(captured,current,0,0,0),new double[3],1e-14,
                    "seat local gaze is excluded from attitude feedback");
        }
        groups.add("captured-attitude-excludes-body-mounted-look-feedback");
    }
}
'''


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--java", default="java")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[3]
    source = root / "src/main/java/com/yourname/radaraddon/testflight/TestFlightMath.java"
    with tempfile.TemporaryDirectory(prefix="testflight-math-") as tmp:
        temp = Path(tmp)
        probe = temp / "TestFlightMathProbe.java"
        probe.write_text(JAVA, encoding="utf-8")
        output = temp / "classes"
        output.mkdir()
        build = subprocess.run([
            args.java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
            "-encoding", "UTF-8", "-d", str(output), str(source), str(probe)
        ], capture_output=True, text=True, timeout=60)
        if build.returncode:
            raise SystemExit(build.stdout + build.stderr)
        run = subprocess.run([args.java, "-cp", str(output), "TestFlightMathProbe"],
                             capture_output=True, text=True, timeout=60)
        if run.returncode:
            raise SystemExit(run.stdout + run.stderr)
        result = json.loads(run.stdout)
        result.update({
            "status": "PASS",
            "kind": "production Java numerical regression",
            "source": str(source.relative_to(root)),
            "source_sha256": hashlib.sha256(source.read_bytes()).hexdigest(),
            "java_language_target": 17,
            "compiler_notes": build.stderr.strip(),
            "not_verified": ["Full Gradle/reobfJar/sealCores", "Java 17 platform ABI", "Actual VS physics engine", "Minecraft client/dedicated server"]
        })
        report = json.dumps(result, indent=2, ensure_ascii=False) + "\n"
        if args.output:
            args.output.parent.mkdir(parents=True, exist_ok=True)
            args.output.write_text(report, encoding="utf-8")
        print(report, end="")


if __name__ == "__main__":
    main()
