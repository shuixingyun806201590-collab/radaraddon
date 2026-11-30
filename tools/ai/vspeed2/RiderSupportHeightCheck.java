import com.yourname.radaraddon.world.RiderSupportHeight;

/** Non-game oracle for the MC 1.20.1 BlockCollisions cursor in a supporting-block query. */
public class RiderSupportHeightCheck {
    static int checked;
    static int floor(double value) {
        int i = (int) value;
        return value < i ? i - 1 : i;
    }

    static void compare(double feet, int bottom, int top) {
        compareBox(feet - 1e-6, feet, bottom, top);
    }

    static void compareBox(double min, double max, int bottom, int top) {
        int first = floor(min - 1e-7) - 1, last = floor(max + 1e-7) + 1;
        boolean potentialBlock = false;
        for (int y = first; y <= last; ++y) {
            if (y >= bottom && y < top) potentialBlock = true;
        }
        boolean skip = RiderSupportHeight.outside(min, max, bottom, top);
        if (skip == potentialBlock) throw new AssertionError(min + ".." + max + " vs " + bottom + ".." + top);
        ++checked;
    }

    static void rejects(double lo, double hi, int bottom, int top) {
        if (RiderSupportHeight.outside(lo, hi, bottom, top)) throw new AssertionError("invalid range accepted");
        ++checked;
    }

    public static void main(String[] args) {
        // The current rider can straddle two ordinary columns while an environmental query
        // samples above its head. Exact seam, both sides, negative coordinates, and shipyard separation.
        for (double x : new double[]{-28669937, -32, -16, -0.006, 0, 16, 35, 3000000})
            for (double z : new double[]{-6102.294, -32, -.003, 0, 32, 12290056})
                for (double width : new double[]{0,.3,1,16}) {
                    int minX = floor(x-width) >> 4, maxX = floor(x+width) >> 4;
                    int minZ = floor(z-width) >> 4, maxZ = floor(z+width) >> 4;
                    for (int cx = minX-1; cx <= maxX+1; cx++) for (int cz = minZ-1; cz <= maxZ+1; cz++) {
                        boolean expected = cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ;
                        if (RiderSupportHeight.bodyColumn(x-width,x+width,z-width,z+width,cx,cz) != expected)
                            throw new AssertionError("rider column");
                        checked++;
                    }
                }
        for (int[] dimension : new int[][]{{-64,320},{-512,-256},{0,128},{32,64},{-2032,2032}}) {
            int min = dimension[0], max = dimension[1];
            for (int edge : new int[]{min, max}) {
                for (int block = edge - 4; block <= edge + 4; block++) {
                    for (double e : new double[]{-1e-5,-1.1e-6,-1e-6,-1e-7,0,1e-7,1e-6,1.1e-6,1e-5,.5,.99999}) {
                        double center = block + e;
                        compare(Math.nextDown(center), min, max);compare(center, min, max);compare(Math.nextUp(center), min, max);
                        // Real travel expands the whole body by the attempted vertical movement.
                        for (double movement : new double[]{-8.0, -0.08, 0.0, 0.125, 12.0}) {
                            compareBox(center + Math.min(0, movement), center + 1.8 + Math.max(0, movement), min, max);
                        }
                    }
                }
            }
        }
        compare(326.30952923993146, -64, 320); // actual saved rider
        compare(231, -64, 320);                 // the same rider's Create seat in the shipyard
        compare(326.30952923993146, -64, 512);  // taller custom dimension, same pose
        rejects(Double.NaN, 3, -64, 320);
        rejects(333, Double.POSITIVE_INFINITY, -64, 320);
        rejects(-Double.MAX_VALUE, -Double.MAX_VALUE, -64, 320);
        rejects(333, 330, -64, 320);
        rejects(333, 334, 20, 20);
        if (!RiderSupportHeight.outside(326.30952923993146-1e-6,326.30952923993146,-64,320)
                || RiderSupportHeight.outside(231-1e-6,231,-64,320)
                || RiderSupportHeight.outside(326.30952923993146-1e-6,326.30952923993146,-64,512)) {
            throw new AssertionError("world versus shipyard pose or dimension regression");
        }
        System.out.println("support cursor and height limits verified across " + checked + " cases");
    }
}
