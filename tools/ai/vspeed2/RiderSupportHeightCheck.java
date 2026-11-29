import com.yourname.radaraddon.world.RiderSupportHeight;

/** Non-game oracle for the MC 1.20.1 BlockCollisions cursor in a supporting-block query. */
public class RiderSupportHeightCheck {
    static int checked;
    static int floor(double value) {
        int i = (int) value;
        return value < i ? i - 1 : i;
    }

    static void compare(double feet, int bottom, int top) {
        double min = feet - 1e-6, max = feet;
        int first = floor(min - 1e-7) - 1, last = floor(max + 1e-7) + 1;
        boolean potentialBlock = false;
        for (int y = first; y <= last; ++y) {
            if (y >= bottom && y < top) potentialBlock = true;
        }
        boolean skip = RiderSupportHeight.outside(min, max, bottom, top);
        if (skip == potentialBlock) throw new AssertionError(feet + " " + bottom + " " + top);
        ++checked;
    }

    static void rejects(double lo, double hi, int bottom, int top) {
        if (RiderSupportHeight.outside(lo, hi, bottom, top)) throw new AssertionError("invalid range accepted");
        ++checked;
    }

    public static void main(String[] args) {
        for (int[] dimension : new int[][]{{-64,320},{-512,-256},{0,128},{32,64},{-2032,2032}}) {
            int min = dimension[0], max = dimension[1];
            for (int edge : new int[]{min, max}) {
                for (int block = edge - 4; block <= edge + 4; block++) {
                    for (double e : new double[]{-1e-5,-1.1e-6,-1e-6,-1e-7,0,1e-7,1e-6,1.1e-6,1e-5,.5,.99999}) {
                        double center = block + e;
                        compare(Math.nextDown(center), min, max);compare(center, min, max);compare(Math.nextUp(center), min, max);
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
