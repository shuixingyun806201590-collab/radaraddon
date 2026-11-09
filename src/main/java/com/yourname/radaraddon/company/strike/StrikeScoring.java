package com.yourname.radaraddon.company.strike;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 轰炸计分（纯函数）。
 * <ul>
 *   <li>计量：框内 1.0；框外 {@link StrikeConfig#NEAR_BAND} 格内 0.5；更远 0。</li>
 *   <li>命中比 = Σ计量·威力 / Σ威力；CEP = 威力加权的落点到框心距离中位数；R = 等面积圆半径。</li>
 *   <li>CEP 分 = clamp((2R − CEP) / 1.5R, 0, 1)；精度 = W·命中比 + (1−W)·CEP 分。</li>
 *   <li>档位：没投 → TIMEOUT；命中比 &lt; 0.5 → FAIL；精度 ≥0.85 S、≥0.70 A、否则 B。</li>
 * </ul>
 */
public final class StrikeScoring {

    private StrikeScoring() {}

    public static double credit(StrikeTarget t, double x, double z) {
        if (t == null) return 0;
        if (t.contains(x, z)) return 1.0;
        return t.edgeDistance(x, z) <= StrikeConfig.NEAR_BAND ? 0.5 : 0.0;
    }

    /** 该爆炸是否算“这次轰炸”（距框心不超过记录半径）。 */
    public static boolean inRecordRange(StrikeTarget t, double x, double z) {
        if (t == null) return false;
        double r = t.recordRadius > 0 ? t.recordRadius : StrikeConfig.RECORD_RADIUS;
        return t.horizontalDistanceToCenter(x, z) <= r;
    }

    /** 威力加权中位距离；没有命中返回 0。 */
    public static double cep(StrikeTarget t, List<StrikeHit> hits) {
        if (t == null || hits == null || hits.isEmpty()) return 0;
        List<double[]> d = new ArrayList<>(hits.size());
        double total = 0;
        for (StrikeHit h : hits) {
            double w = Math.max(0, h.power);
            if (w <= 0) continue;
            d.add(new double[]{t.horizontalDistanceToCenter(h.x, h.z), w});
            total += w;
        }
        if (d.isEmpty()) return 0;
        d.sort(Comparator.comparingDouble(a -> a[0]));
        double acc = 0;
        for (double[] e : d) {
            acc += e[1];
            if (acc >= total * 0.5) return e[0];
        }
        return d.get(d.size() - 1)[0];
    }

    public static double cepScore(StrikeTarget t, double cep) {
        double r = t.equivRadius();
        return clamp((2.0 * r - cep) / (1.5 * r), 0, 1);
    }

    /**
     * @param delivered 全部计入爆炸的威力总和（含超出命中表上限的）
     * @param credited  全部计入爆炸的 计量×威力 总和
     * @param hits      命中表（CEP 用，可能被截断）
     * @param timedOut  是否按到期/放弃结算（没投时判 TIMEOUT）
     */
    public static StrikeResult evaluate(StrikeTarget t, double delivered, double credited, List<StrikeHit> hits, boolean timedOut) {
        if (t == null) return StrikeResult.EMPTY;
        double yf = clamp(delivered / StrikeConfig.REQUIRED_YIELD, 0, 1);
        if (delivered <= 1e-9) {
            StrikeGrade g = timedOut ? StrikeGrade.TIMEOUT : StrikeGrade.NONE;
            int pay = timedOut ? -StrikeConfig.PENALTY_TIMEOUT : 0;
            int rep = timedOut ? StrikeConfig.REP_TIMEOUT : 0;
            return new StrikeResult(0, 0, 0, 0, 0, 0, 0, g, pay, rep);
        }
        double hr = clamp(credited / delivered, 0, 1);
        double cep = cep(t, hits);
        double cs = hits == null || hits.isEmpty() ? hr : cepScore(t, cep);
        double acc = StrikeConfig.W_HIT * hr + (1 - StrikeConfig.W_HIT) * cs;
        StrikeGrade g;
        int pay, rep;
        if (hr < StrikeConfig.FAIL_HIT_RATIO) {
            g = StrikeGrade.FAIL;
            pay = -StrikeConfig.PENALTY_FAIL;
            rep = StrikeConfig.REP_FAIL;
        } else {
            if (acc >= StrikeConfig.GRADE_S) { g = StrikeGrade.S; rep = StrikeConfig.REP_S; }
            else if (acc >= StrikeConfig.GRADE_A) { g = StrikeGrade.A; rep = StrikeConfig.REP_A; }
            else { g = StrikeGrade.B; rep = StrikeConfig.REP_B; }
            pay = reward(g, yf);
        }
        return new StrikeResult(delivered, credited, hr, cep, cs, acc, yf, g, pay, rep);
    }

    /** 某档、某投量比例下的奖金（券）；结算与电台显示共用，保证一致。非奖励档返回 0。 */
    public static int reward(StrikeGrade g, double yieldFactor) {
        double mult = switch (g) {
            case S -> StrikeConfig.MULT_S;
            case A -> StrikeConfig.MULT_A;
            case B -> StrikeConfig.MULT_B;
            default -> 0;
        };
        if (mult <= 0) return 0;
        return Math.max(1, (int) Math.round(StrikeConfig.BONUS * mult * clamp(yieldFactor, 0, 1)));
    }

    /** 电台显示的奖金行（与 {@link #reward} 同源）。 */
    public static String rewardLine() {
        return "奖 S" + reward(StrikeGrade.S, 1) + " / A" + reward(StrikeGrade.A, 1) + " / B" + reward(StrikeGrade.B, 1) + " 券（按投量比例）";
    }

    /** 电台显示的罚款行。 */
    public static String penaltyLine() {
        return "偏离罚 " + StrikeConfig.PENALTY_FAIL + "  不投罚 " + StrikeConfig.PENALTY_TIMEOUT + " 券";
    }

    /** 达量门槛：REQUIRED − TOL。 */
    public static boolean yieldReached(double delivered) {
        return delivered + 1e-9 >= StrikeConfig.REQUIRED_YIELD - StrikeConfig.YIELD_TOLERANCE;
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
