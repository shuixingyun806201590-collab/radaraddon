package com.yourname.radaraddon.beam;

/**
 * 光束武器天气系数（LANCE-1，用户 11-05）：该位置晴天 100%、下雨 75%、雷暴 50%。
 * 纯函数、无 MC 依赖，离线测试直接 javac。雷暴是全局标志，只在“该位置正在下雨”时才降到 50%，
 * 所以无降水生物群系（沙漠等）和下雪处都按晴天。
 * <p>
 * 与小型光束近防塔（feat/beam-pd）共用的统一点：对方合入后两边都改用本类或对方的同名类，只留一份。
 */
public final class BeamWeatherMath {
    public static final double CLEAR = 1.0;
    public static final double RAIN = 0.75;
    public static final double THUNDER = 0.5;

    private BeamWeatherMath() {}

    /** @param rainingHere {@code level.isRainingAt(pos)}；@param thundering {@code level.isThundering()} */
    public static double factor(boolean rainingHere, boolean thundering) {
        if (!rainingHere) return CLEAR;
        return thundering ? THUNDER : RAIN;
    }

    /**
     * 同一判定、各武器自己的系数（LZ-1 小型光束近防塔：雨 0.5、雷暴 0.25；光矛仍用上面的 0.75 / 0.5）。
     * @param rain 该位置下雨（不打雷）时的系数；@param thunder 该位置下雨且全局雷暴时的系数
     */
    public static double factor(boolean rainingHere, boolean thundering, double rain, double thunder) {
        return rainingHere ? (thundering ? thunder : rain) : CLEAR;
    }
}
