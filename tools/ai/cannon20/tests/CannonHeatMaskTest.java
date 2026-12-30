package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;

/** Read the actual rigid OBJ parts without starting a renderer. Coordinates are in unrotated block space. */
public final class CannonHeatMaskTest {
    private static final float EPS = 1e-5f;

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static Path models() {
        for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) {
            Path dir = p.resolve("src/main/resources/assets/radaraddon/models/block");
            if (Files.isDirectory(dir)) return dir;
        }
        throw new AssertionError("Run inside the source tree");
    }

    // Independently measured limits in model pixels. Positive Z goes back towards the receiver.
    private static float root(AircraftCannonProfile gun) {
        return switch (gun) {
            case HMG_127 -> 18;
            case SINGLE_20 -> 20;
            case SINGLE_30 -> 21;
            case TWIN -> 19;
            case ROTARY_20, SINGLE_40 -> 22;
            case HEAVY -> 26;
            case SINGLE_57 -> 32;
            case SINGLE_75 -> 38;
            case BELLY_30 -> 0;
        } / 16f;
    }

    private static void gradient(AircraftCannonProfile gun, float x, float y, float tip) {
        float last = CannonHeatMask.weight(gun,x,y,root(gun));
        check(last == 0, gun + " hot root");
        int increases = 0;
        for (int step = 1; step <= 32; step++) {
            float z = root(gun) + (tip - root(gun)) * step / 32;
            float w = CannonHeatMask.weight(gun,x,y,z);
            check(w >= last - EPS && w <= 1, gun + " reversed axial gradient");
            if (w > last + EPS) increases++;
            last = w;
        }
        check(increases >= 4 && last > .9f, gun + " missing gradient or muzzle");
    }

    private static int scan(Path dir, AircraftCannonProfile gun) throws Exception {
        String[] parts = switch (gun) {
            case ROTARY_20, HEAVY -> new String[]{"", "_drum"};
            case SINGLE_40, SINGLE_57, SINGLE_75 -> new String[]{"", "_barrel"};
            case BELLY_30 -> new String[]{"", "_yaw", "_pitch", "_barrel"};
            default -> new String[]{""};
        };
        int active = CannonHeatMask.part(gun);
        check(active == parts.length - 1, gun + " wrong mesh");
        int lanes = gun == TWIN ? 2 : gun == HEAVY ? 7 : gun == ROTARY_20 ? 6 : 1;
        int mouths = 0, faces = 0, hot = 0, protectedFaces = 0;
        float tip = (float)(8 - gun.halfLength) / 16;
        for (int i = 0; i < parts.length; i++) {
            var vertices = new ArrayList<float[]>();
            Path file = dir.resolve(gun.id + parts[i] + ".obj");
            int before = faces;
            for (String line : Files.readAllLines(file)) {
                if (line.startsWith("v ")) {
                    String[] v = line.split("\\s+");
                    vertices.add(new float[]{Float.parseFloat(v[1]), Float.parseFloat(v[2]), Float.parseFloat(v[3])});
                }
                if (!line.startsWith("f ")) continue;
                faces++;
                float left = Float.POSITIVE_INFINITY, right = Float.NEGATIVE_INFINITY;
                float low = left, front = left, strength = 0;
                boolean accepted = i == active, outsideCluster = false;
                float[] muzzle = null;
                for (String ref : line.substring(2).trim().split("\\s+")) {
                    float[] v = vertices.get(Integer.parseInt(ref.split("/",2)[0]) - 1);
                    float x = v[0], y = v[1], z = v[2];
                    left = Math.min(left,x); right = Math.max(right,x);
                    low = Math.min(low,y); front = Math.min(front,z);
                    if (i != active) continue;
                    accepted &= CannonHeatMask.accepts(gun,x,y);
                    if (gun == ROTARY_20 || gun == HEAVY) {
                        double radius = Math.hypot(x-.5,y-.5)*16;
                        outsideCluster |= gun == ROTARY_20 ? radius < .81 || radius > 1.91
                                                          : radius < 1.49 || radius > 3.501;
                    }
                    float w = CannonHeatMask.weight(gun,x,y,z);
                    check(w >= 0 && w <= 1, gun + " invalid weight");
                    if (z >= root(gun)) check(w == 0, gun + " hot rear vertex");
                    strength = Math.max(strength,w);
                    if (Math.abs(z-tip) < EPS && w > .9f) muzzle = v;
                }
                boolean draw = accepted && strength > 0 && CannonHeatMask.sameTube(gun,left,right);
                // Independent exclusion checks for the gas rods, bridges, lower cylinder and side mounts.
                boolean cold = i != active || front >= root(gun) || outsideCluster
                        || gun == TWIN && (left < .5f && right > .5f || left >= 7.6f/16 && right <= 8.4f/16)
                        || gun == SINGLE_40 && low < 6.39f/16
                        || gun == BELLY_30 && (left < 6.61f/16 || right > 9.39f/16);
                if (cold) {
                    protectedFaces++;
                    check(!draw, file.getFileName() + " heated mount or housing at face " + (faces-before));
                }
                if (i == active && (gun == ROTARY_20 || gun == HEAVY) && !outsideCluster)
                    check(draw, gun + " missing tube surface");
                if (!draw) continue;
                hot++;
                if (muzzle == null) continue;
                double angle = Math.atan2(muzzle[1]-.5, muzzle[0]-.5);
                int lane = gun == TWIN ? (muzzle[0]<.5f ? 0 : 1)
                        : Math.floorMod((int)Math.round(angle * lanes / (2*Math.PI)),lanes);
                if ((mouths & (1<<lane)) == 0) gradient(gun,muzzle[0],muzzle[1],tip);
                mouths |= 1<<lane;
            }
            check(faces > before, "no faces in " + file);
        }
        check(Integer.bitCount(mouths) == lanes && protectedFaces > 0, gun + " incomplete coverage");
        System.out.printf("%s part=%d mouths=%d hot=%d/%d protected=%d%n",gun,active,lanes,hot,faces,protectedFaces);
        return faces;
    }

    private static void temperatures() {
        float[] heat={0,.29f,.30f,.65f,.90f,1};
        int[] colour={0x6b1208,0x6b1208,0x6b1208,0xc8280a,0xf25514,0xff9a2e};
        for(int i=0;i<heat.length;i++) {
            check(CannonHeatMask.colour(heat[i])==colour[i],"wrong colour at "+heat[i]);
            check((CannonHeatMask.intensity(heat[i])==0)==(i<=2),"cold draw");
        }
        float last=0;
        for(int i=301;i<=1000;i++) {
            float value=CannonHeatMask.intensity(i/1000f);
            check(value>last && value-last<.004f,"flash at "+i);
            last=value;
        }
    }

    public static void main(String[] args) throws Exception {
        temperatures();
        Path dir = models();
        int faces = 0;
        for (AircraftCannonProfile gun : values()) faces += scan(dir,gun);
        System.out.printf("CannonHeatMaskTest PASS profiles=%d faces=%d%n",values().length,faces);
    }
}
