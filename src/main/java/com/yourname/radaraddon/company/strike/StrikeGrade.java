package com.yourname.radaraddon.company.strike;

/** 轰炸结算档位。只在尾部追加（NBT 存名字，网络存序号）。 */
public enum StrikeGrade {
    NONE, S, A, B, FAIL, TIMEOUT;

    public String zh() {
        return switch (this) {
            case S -> "S 精确";
            case A -> "A 命中";
            case B -> "B 勉强";
            case FAIL -> "偏离";
            case TIMEOUT -> "未投弹";
            default -> "—";
        };
    }

    public boolean penalty() {
        return this == FAIL || this == TIMEOUT;
    }
}
