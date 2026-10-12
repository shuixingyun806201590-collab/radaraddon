package com.yourname.radaraddon.carrier;

import net.minecraft.util.Mth;

/**
 * 简化版「飞机 Motion Matching」：用当前姿态 + 期望未来轨迹，在 mocap 库中搜最佳起始帧。
 * <p>
 * 公开资料（角色动画 → 移植为轨迹搜帧）：
 * <ul>
 *   <li>Ubisoft La Forge —
 *       <a href="https://www.ubisoft.com/en-us/studio/laforge/news/6xXL85Q3bF2vEj76xmnmIu/introducing-learned-motion-matching">
 *       Introducing Learned Motion Matching</a>
 *       （query = 当前姿态 + 未来轨迹特征；库中最近邻）</li>
 *   <li>概念综述：
 *       <a href="https://mocaponline.com/blogs/mocap-news/motion-matching-games-guide">
 *       Motion Matching for Games</a></li>
 * </ul>
 * 本实现不做神经网络，只做显式代价：位置 + 航向 + 短时轨迹对齐。
 * 绑轨后仍按时间推进；join 阶段可每隔若干 tick 重搜一次。
 */
public final class CarrierMocapMatch {

    private CarrierMocapMatch() {}

    public static final class Query {
        public double x, y, z;
        public float courseBody;
        /** 期望未来轨迹（世界 XZ），长度 1..N；t 越大越远 */
        public double[] futX = EMPTY;
        public double[] futZ = EMPTY;
        public double[] futY = EMPTY;
        public float wPos = 1f;
        public float wYaw = 0.35f;
        public float wTraj = 0.55f;
        public float wAlt = 0.4f;
        /** 只搜 along &lt; 此值的帧（降落靠近甲板的段）；NaN=不限 */
        public double maxAlong = Double.NaN;
        public double minAlong = Double.NEGATIVE_INFINITY;
    }

    private static final double[] EMPTY = new double[0];

    /**
     * @param worldXyzYaw 回调：frameIndex → 世界 x,y,z,bodyYawDeg 写入 out[4]
     */
    @FunctionalInterface
    public interface FrameWorld {
        void pose(int frameIndex, float[] outXyzYaw);
    }

    /**
     * 搜最佳起始帧。失败返回 fallback。
     */
    public static int findBest(CarrierMocapClip clip, Query q, FrameWorld world, int fallback) {
        if (clip == null || clip.length() < 2 || world == null) return fallback;
        int last = clip.length() - 1;
        int best = Mth.clamp(fallback, 0, last);
        double bestCost = Double.POSITIVE_INFINITY;
        float[] pose = new float[4];
        float[] pose2 = new float[4];
        int step = Math.max(1, clip.length() / 400); // 长轨降采样
        for (int i = 0; i <= last; i += step) {
            CarrierMocapClip.Frame f = clip.frame(i);
            if (Double.isFinite(q.maxAlong) && f.along > q.maxAlong) continue;
            if (f.along < q.minAlong) continue;
            world.pose(i, pose);
            double dx = pose[0] - q.x;
            double dy = pose[1] - q.y;
            double dz = pose[2] - q.z;
            double dist = Math.sqrt(dx * dx + dy * dy * q.wAlt + dz * dz);
            float dYaw = Math.abs(CarrierSteer.shortestDeltaYaw(q.courseBody, pose[3]));
            double traj = 0;
            int nFut = Math.min(q.futX.length, Math.min(q.futZ.length, 6));
            if (nFut > 0) {
                for (int k = 0; k < nFut; k++) {
                    int j = Math.min(last, i + 2 + k * 3);
                    world.pose(j, pose2);
                    double ex = pose2[0] - q.futX[k];
                    double ez = pose2[2] - q.futZ[k];
                    double ey = q.futY.length > k ? pose2[1] - q.futY[k] : 0;
                    traj += Math.sqrt(ex * ex + ez * ez + ey * ey * 0.5);
                }
                traj /= nFut;
            }
            double cost = q.wPos * dist + q.wYaw * dYaw + q.wTraj * traj;
            if (cost < bestCost) {
                bestCost = cost;
                best = i;
            }
        }
        // 邻域精修
        int lo = Math.max(0, best - step * 2);
        int hi = Math.min(last, best + step * 2);
        for (int i = lo; i <= hi; i++) {
            CarrierMocapClip.Frame f = clip.frame(i);
            if (Double.isFinite(q.maxAlong) && f.along > q.maxAlong) continue;
            if (f.along < q.minAlong) continue;
            world.pose(i, pose);
            double dx = pose[0] - q.x;
            double dy = pose[1] - q.y;
            double dz = pose[2] - q.z;
            double dist = Math.sqrt(dx * dx + dy * dy * q.wAlt + dz * dz);
            float dYaw = Math.abs(CarrierSteer.shortestDeltaYaw(q.courseBody, pose[3]));
            double cost = q.wPos * dist + q.wYaw * dYaw;
            if (cost < bestCost) {
                bestCost = cost;
                best = i;
            }
        }
        return best;
    }

    /** 沿期望航向生成短时未来轨迹（用于 query） */
    public static void fillStraightFuture(Query q, double x, double z, float courseBody,
                                          double speed, int n, double dt) {
        q.futX = new double[n];
        q.futZ = new double[n];
        q.futY = new double[n];
        double[] d = new double[2];
        CarrierSteer.dirFromYaw(courseBody, d);
        for (int i = 0; i < n; i++) {
            double t = (i + 1) * dt;
            q.futX[i] = x + d[0] * speed * t;
            q.futZ[i] = z + d[1] * speed * t;
            q.futY[i] = q.y;
        }
    }

    /** 沿 Dubins 路径填充未来轨迹 */
    public static void fillDubinsFuture(Query q, CarrierDubins.Path path, double s0, int n, double ds) {
        if (path == null || !path.valid) {
            fillStraightFuture(q, q.x, q.z, q.courseBody, 1.0, n, ds);
            return;
        }
        q.futX = new double[n];
        q.futZ = new double[n];
        q.futY = new double[n];
        double[] xz = new double[2];
        float[] yaw = new float[1];
        for (int i = 0; i < n; i++) {
            CarrierDubins.sample(path, s0 + (i + 1) * ds, xz, yaw);
            q.futX[i] = xz[0];
            q.futZ[i] = xz[1];
            q.futY[i] = q.y;
        }
    }
}
