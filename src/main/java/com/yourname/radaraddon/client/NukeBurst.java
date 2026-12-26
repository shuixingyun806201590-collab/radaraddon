package com.yourname.radaraddon.client;

/** Visual clock in client ticks. One small, fixed set of scratch arrays per detonation. */
final class NukeBurst {
    static final int LIFE = 900, RAYS = 96;
    static final int MAX_SPRITES = 256;
    static final double TAU = 2 * Math.PI;
    static final int FLAME = 3, CORE = 4, STEAM = 5, GLOW = 6;
    static final double[] X = new double[RAYS + 1], Z = new double[RAYS + 1];

    static {
        for (int i = 0; i <= RAYS; i++) {
            X[i] = Math.cos(TAU * i / RAYS);
            Z[i] = Math.sin(TAU * i / RAYS);
        }
    }

    final double x, y, z, distance, arrival;
    final long birth;
    final boolean audible;
    final double[] floor = new double[RAYS], previous = new double[RAYS];
    final double[] px = new double[MAX_SPRITES], py = new double[MAX_SPRITES], pz = new double[MAX_SPRITES];
    final double[] half = new double[MAX_SPRITES], spin = new double[MAX_SPRITES], depth = new double[MAX_SPRITES];
    final int[] tile = new int[MAX_SPRITES], tint = new int[MAX_SPRITES], order = new int[MAX_SPRITES];
    int count;
    private boolean heard;

    NukeBurst(double x, double y, double z, double distance, long birth, boolean audible) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.distance = distance;
        this.birth = birth;
        this.audible = audible;
        this.arrival = distance * 20 / 343;
    }

    boolean due(double age) {
        if (!audible || heard || age < arrival || age >= LIFE) return false;
        heard = true;
        return true;
    }

    float volume() { return (float) (1 / (1 + distance / 1050)); }

    double flash(double age) {
        return age < 0 ? 0 : .96 * (1 - smooth(0, 16, age)) / (1 + distance / 830);
    }

    double shake(double age) {
        double t = age - arrival;
        return t < 0 ? 0 : 1.7 * (1 - smooth(0, 22, t)) / (1 + distance / 330);
    }

    static double smooth(double start, double end, double t) {
        double f = Math.max(0, Math.min(1, (t - start) / (end - start)));
        return f * f * (3 - 2 * f);
    }

    static double wave(double age) {
        return smooth(8, 13, age) * (1 - smooth(60, 90, age));
    }

    static double radius(double age) {
        double t = Math.min(1, Math.max(0, (age - 8) / 82));
        return 42 + 450 * t * (1.25 - .25 * t);
    }

    static double height(double age) {
        double t = Math.max(0, age - 30);
        return 100 + 252 * (1 - Math.exp(-t / 29)) + .30 * t;
    }

    static double persistence(double age) {
        return smooth(30, 53, age) * (1 - smooth(610, LIFE, age));
    }

    /** Interpolate heights sampled on the client tick, never inside the world render loop. */
    double ground(int i, float partial) {
        int k = i == RAYS ? 0 : i;
        return previous[k] + (floor[k] - previous[k]) * partial;
    }

    /** All offsets are relative to the epicentre. Material 0..2 is a shaded billow, 3..6 fire, steam and glow. */
    void gather(double age, float partial, boolean lean) {
        count = 0;
        if (age < 0 || age >= LIFE) return;
        double wave = wave(age), r = radius(age), t = age / 20;
        if (wave > 0) {
            int step = lean ? 2 : 1;
            for (int i = 0; i < RAYS; i += step) {
                double wisp = Math.sin(17 * i + 1.7 * t);
                add(STEAM, X[i] * r, ground(i, partial) + 4 + wisp, Z[i] * r,
                        (8 + r * (lean ? .081 : .045)) * (1 + .17*wisp), i + .8*t, 0xfff5e7, wave * .61);
            }
        }
        // A flash followed by a slower incandescent pulse. Fade the dust well before the rising column.
        double pulse = 1 - smooth(55, 163, age);
        double lift = 12 + 42 * (1 - Math.exp(-age / 18));
        double core = 16 + 70 * (1 - Math.exp(-age / 12)) + 7*Math.sin(.17 * age) * pulse;
        if (pulse > 0) {
            for (int i = 0; i < (lean ? 7 : 13); i++) {
                double a = i * 2.4 + .13*t;
                add(FLAME, core*.64*Math.cos(a), lift + core*.42*Math.sin(i*8+t*.54), core*.64*Math.sin(a),
                        core*(.42+.13*Math.cos(9*i)), i*3+t*.34, 0xffebc1, pulse);
            }
            add(CORE, 0, lift, 0, core, t*.12, 0xffffff, pulse);
            add(GLOW, 0, lift, 0, core*2.5, 0, 0xffb03c, pulse*.48);
            add(GLOW, 0, lift, 0, core*1.42, 0, 0xfffff2, pulse*.98);
        }
        double dust = smooth(3, 24, age) * (1 - smooth(120, 385, age));
        if (dust > 0) {
            double spread = 42 + 135*(1 - Math.exp(-age/92));
            for (int i = 0; i < 20; i += lean ? 2 : 1) {
                double a = i*TAU/20;
                add(i%3, Math.cos(a)*spread, 7+Math.sin(2*i+t)*5, Math.sin(a)*spread,
                        spread*(lean ? .43 : .31), i+t*.27, 0xc6aa87, dust*.64);
            }
        }
        double fade = persistence(age);
        if (fade <= 0) return;
        double h = height(age), heat = 1 - smooth(78, 330, age);
        double spread = 54 + (1 - Math.exp(-(age-30)/43))*154 + t*1.7;
        double drift = .079 * (age-30);
        // The rising stem broadens into the cap. Offset the lobes on a helix, with a slower sway near the top.
        int layers = lean ? 12 : 20;
        for (int i = 0; i < layers; i++) {
            double f = (i + .5)/layers;
            double a = i*2.4 + t*.45;
            double size = 49 + 19*Math.cos(f*TAU) + t*.66;
            double cx = drift*f*f + Math.cos(a)*size*.33, cz = Math.sin(a)*size*.33;
            add(i%3, cx, h*f, cz, size, a*.33, i%2 == 0 ? 0x736357 : 0x958674, fade*.95);
            if (heat > 0 && (i & 1) == 0)
                add(FLAME, cx*1.48, h*f + size*.21, cz*1.48, size*.82, a, 0xff9d5a, fade*heat*.8);
        }
        // A rolling torus around an opaque central mass. Hot underside cools to soot as the cap expands.
        add(1, drift, h + spread*.20, 0, spread*.92, .09*t, 0x66584f, fade);
        int lobes = lean ? 10 : 18;
        for (int i = 0; i < lobes; i++) {
            double a = i*TAU/lobes + t*.019;
            double roll = i*3.74 + t*.47;
            double d = spread*(.77+.11*Math.sin(roll));
            double cy = h + spread*(.17+.13*Math.cos(roll));
            double size = spread*(.52 + .08*Math.sin(i*7.7));
            double cx = Math.cos(a)*d, cz = Math.sin(a)*d;
            add(i%3, drift+cx, cy, cz, size, roll*.31, i%2 == 0 ? 0x544843 : 0x70615a, fade);
            add((i+1)%3, drift+cx*.62, cy+size*.57, cz*.62, size*.94, roll*.19, 0xa89580, fade*.92);
            if (heat > 0) {
                add(FLAME, drift+cx*1.01, cy-size*.51, cz*1.01, size*.71, -roll*.28,
                        0xff9354, fade*heat*(.58+.23*Math.cos(roll)));
            }
        }
    }

    private void add(int material, double x, double y, double z, double size, double angle, int rgb, double opacity) {
        int alpha = (int) Math.round(255 * opacity);
        if (alpha <= 0) return;
        int i = count++;
        px[i] = x; py[i] = y; pz[i] = z;
        half[i] = size; spin[i] = angle; tile[i] = material;
        tint[i] = rgb | (alpha << 24);
    }

    /** Stable back-to-front projection, bounded to one burst, no comparator or TimSort scratch allocation. */
    void sort(float ax, float ay, float az) {
        for (int i = 0; i < count; i++) {
            // Lens glow belongs above the local dust but still goes through the terrain depth test.
            depth[i] = tile[i] == GLOW ? -Double.MAX_VALUE : ax*px[i]+ay*py[i]+az*pz[i];
            int j = i;
            while (j > 0 && depth[order[j-1]] < depth[i]) {
                order[j] = order[j-1];
                j--;
            }
            order[j] = i;
        }
    }
}
