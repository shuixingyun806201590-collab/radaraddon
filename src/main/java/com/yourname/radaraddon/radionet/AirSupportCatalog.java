package com.yourname.radaraddon.radionet;

import java.util.List;

/** 可召唤的队友机（PL-014 R6 E1）：服务端与界面共用的纯常量，不引用服务端类。顶层类。 */
public final class AirSupportCatalog {

    /** AI_INFO 名（TAOV 键为 default:名）；不开放 jh17-nuke。 */
    public static final List<String> BLUEPRINTS = List.of("jh17", "jh17-s25", "jh17-jdam", "jh17-bomb", "noxes-jdam", "noxes-bomb");
    public static final List<String> LABELS = List.of("JH-17 火箭/机炮/AGM", "JH-17 S-25O 重火箭", "JH-17 JDAM 抛投",
            "JH-17 高阻炸弹", "NOXES JDAM 抛投", "NOXES 高阻炸弹");
    /** E2：每架次券价。 */
    public static final int COST = 20;

    private AirSupportCatalog() {}
}
