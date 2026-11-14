package com.yourname.radaraddon.roulette;

/** 磷光轮盘的道具（原创，雷达题材）。只在尾部追加：网络按序号。 */
public enum RouletteItem {
    /** 雷达扫描：看当前这发是实是空。 */
    SCAN("雷达扫描", "S"),
    /** 抛壳：退掉当前这发，并亮出它是什么。 */
    EJECT("抛壳", "E"),
    /** 过载：自己的下一枪若是实弹，伤害 2（这一枪不论实空都用掉）。 */
    OVERLOAD("过载", "O"),
    /** 抢修：信号 +1（不超过上限）。 */
    REPAIR("抢修", "R"),
    /** 回声定位：随机得知后面某一发（不含当前）的位置与实空。 */
    ECHO("回声定位", "C");

    public final String zh;
    public final String glyph;

    RouletteItem(String zh, String glyph) {
        this.zh = zh;
        this.glyph = glyph;
    }

    public String blurb() {
        return switch (this) {
            case SCAN -> "看当前这发是实弹还是空包";
            case EJECT -> "退掉当前这发，并亮出它";
            case OVERLOAD -> "下一枪若是实弹，伤害 2";
            case REPAIR -> "信号 +1";
            case ECHO -> "随机得知后面某一发";
        };
    }
}
