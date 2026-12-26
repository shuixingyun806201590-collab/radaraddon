package com.yourname.radaraddon.company.strike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 轰炸目标：某座已建成战役城市里的一块多边形区域，以及侦察照片的取景框。
 * 坐标全部是主世界方块坐标（世界坐标，不是船坞坐标）。不可变。
 */
public final class StrikeTarget {

    public static final int MAX_VERTS = 8;

    public final int slot;
    public final String city;
    public final String sector;
    /** 目标代号，例如 "B-7"，粉笔批注用。 */
    public final String code;
    public final int cityX, cityZ, cityRadius;
    /** 框心。 */
    public final double cx, cz;
    /** 多边形顶点（逆/顺时针都可，按顺序连成闭合环）。 */
    public final int[] px, pz;
    /** 照片取景：左上（最小 x、最小 z）与边长（格）。 */
    public final int frameX0, frameZ0, frameSize;
    public final double recordRadius;
    public final long seed;

    public StrikeTarget(int slot, String city, String sector, String code, int cityX, int cityZ, int cityRadius,
                        int[] px, int[] pz, int frameX0, int frameZ0, int frameSize, double recordRadius, long seed) {
        if (px == null || pz == null || px.length != pz.length || px.length < 3 || px.length > MAX_VERTS) {
            throw new IllegalArgumentException("strike polygon");
        }
        this.slot = slot;
        this.city = city == null ? "" : city;
        this.sector = sector == null ? "" : sector;
        this.code = code == null ? "" : code;
        this.cityX = cityX;
        this.cityZ = cityZ;
        this.cityRadius = cityRadius;
        this.px = px.clone();
        this.pz = pz.clone();
        this.frameX0 = frameX0;
        this.frameZ0 = frameZ0;
        this.frameSize = Math.max(16, Math.min(256, frameSize));
        this.recordRadius = recordRadius;
        this.seed = seed;
        double sx = 0, sz = 0;
        for (int i = 0; i < px.length; i++) { sx += px[i]; sz += pz[i]; }
        this.cx = sx / px.length;
        this.cz = sz / px.length;
    }

    public int verts() {
        return px.length;
    }

    /** 方块中心 (x+0.5, z+0.5) 之类的连续坐标是否在多边形内（射线奇偶法）。 */
    public boolean contains(double x, double z) {
        boolean in = false;
        int n = px.length;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = px[i], zi = pz[i], xj = px[j], zj = pz[j];
            if ((zi > z) != (zj > z)) {
                double xc = xi + (z - zi) * (xj - xi) / (zj - zi);
                if (x < xc) in = !in;
            }
        }
        return in;
    }

    /** 到多边形边界的最短水平距离（在内外都返回正值）。 */
    public double edgeDistance(double x, double z) {
        double best = Double.MAX_VALUE;
        int n = px.length;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            best = Math.min(best, segDist(x, z, px[j], pz[j], px[i], pz[i]));
        }
        return best;
    }

    public static double segDist(double x, double z, double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az;
        double l2 = dx * dx + dz * dz;
        double t = l2 <= 1e-12 ? 0 : ((x - ax) * dx + (z - az) * dz) / l2;
        t = Math.max(0, Math.min(1, t));
        double qx = ax + t * dx - x, qz = az + t * dz - z;
        return Math.sqrt(qx * qx + qz * qz);
    }

    /** 多边形面积（鞋带公式，绝对值）。 */
    public double area() {
        double a = 0;
        int n = px.length;
        for (int i = 0, j = n - 1; i < n; j = i++) a += (double) px[j] * pz[i] - (double) px[i] * pz[j];
        return Math.abs(a) * 0.5;
    }

    /** 等面积圆半径，CEP 归一化用。 */
    public double equivRadius() {
        return Math.sqrt(Math.max(1.0, area()) / Math.PI);
    }

    public double horizontalDistanceToCenter(double x, double z) {
        double dx = x - cx, dz = z - cz;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** 胶片编号（照片印字），由种子定。 */
    public String filmCode() {
        return String.format("F-%04d", (int) Math.floorMod(seed >>> 7, 10000L));
    }

    /** 合同、侦察照片和地图共用的设施名。保留原始攻城区名，旧档照常读写。 */
    public String facility() {
        String zone = sector.strip();
        if (zone.startsWith("居民区")) {
            return switch (zone.substring("居民区".length()).strip()) {
                case "B" -> "防空指挥所";
                case "C" -> "军需仓库";
                case "D" -> "车辆维修站";
                default -> "前线雷达阵地";
            };
        }
        return switch (zone) {
            case "", "广场", "中央广场", "市中心" -> "通信枢纽";
            case "机场" -> "航空燃料库";
            case "火车站" -> "弹药中转站";
            case "港口", "港区" -> "港口油库";
            default -> zone;
        };
    }

    public String label() {
        return city.isBlank() ? facility() : city + " · " + facility();
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("slot", slot);
        t.putString("city", city);
        t.putString("sec", sector);
        t.putString("code", code);
        t.putInt("cx", cityX);
        t.putInt("cz", cityZ);
        t.putInt("cr", cityRadius);
        t.putIntArray("px", px);
        t.putIntArray("pz", pz);
        t.putInt("fx", frameX0);
        t.putInt("fz", frameZ0);
        t.putInt("fs", frameSize);
        t.putDouble("rr", recordRadius);
        t.putLong("seed", seed);
        return t;
    }

    /** 坏数据返回 null（不抛），调用方把该条当作无目标。 */
    public static StrikeTarget load(CompoundTag t) {
        if (t == null) return null;
        int[] px = t.getIntArray("px"), pz = t.getIntArray("pz");
        if (px.length < 3 || px.length != pz.length || px.length > MAX_VERTS) return null;
        return new StrikeTarget(t.getInt("slot"), t.getString("city"), t.getString("sec"), t.getString("code"),
                t.getInt("cx"), t.getInt("cz"), t.getInt("cr"), px, pz,
                t.getInt("fx"), t.getInt("fz"), t.getInt("fs"), t.getDouble("rr"), t.getLong("seed"));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(slot);
        buf.writeUtf(city, 80);
        buf.writeUtf(sector, 80);
        buf.writeUtf(code, 16);
        buf.writeInt(cityX);
        buf.writeInt(cityZ);
        buf.writeVarInt(cityRadius);
        buf.writeVarInt(px.length);
        for (int i = 0; i < px.length; i++) {
            buf.writeInt(px[i]);
            buf.writeInt(pz[i]);
        }
        buf.writeInt(frameX0);
        buf.writeInt(frameZ0);
        buf.writeVarInt(frameSize);
        buf.writeDouble(recordRadius);
        buf.writeLong(seed);
    }

    public static StrikeTarget read(FriendlyByteBuf buf) {
        int slot = buf.readVarInt();
        String city = buf.readUtf(80), sector = buf.readUtf(80), code = buf.readUtf(16);
        int cityX = buf.readInt(), cityZ = buf.readInt(), cityR = buf.readVarInt();
        int n = buf.readVarInt();
        if (n < 3 || n > MAX_VERTS) throw new IllegalArgumentException("strike polygon size " + n);
        int[] px = new int[n], pz = new int[n];
        for (int i = 0; i < n; i++) {
            px[i] = buf.readInt();
            pz[i] = buf.readInt();
        }
        int fx = buf.readInt(), fz = buf.readInt(), fs = buf.readVarInt();
        double rr = buf.readDouble();
        long seed = buf.readLong();
        return new StrikeTarget(slot, city, sector, code, cityX, cityZ, cityR, px, pz, fx, fz, fs, rr, seed);
    }
}
