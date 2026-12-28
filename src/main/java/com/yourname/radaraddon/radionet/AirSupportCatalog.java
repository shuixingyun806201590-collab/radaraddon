package com.yourname.radaraddon.radionet;

import java.util.List;

/**
 * 可召唤的队友机（PL-014 R6；用户 11-05 定为四种，GA-8 追加 jh17-cbu 集束轰炸为第五种，只追加不改旧编号）：服务端与界面共用的纯常量，不引用服务端类。顶层类。
 * 驾驶员编号与 {@code ai.tac.GaSupport.GA / TAC / HELI} 一致（0 对地攻击、1 战术空战、2 攻击直升机）。
 */
public final class AirSupportCatalog {

    /** AI_INFO 名；TAOV 键为 default:名。 */
    public static final List<String> BLUEPRINTS = List.of("jh17", "noxes-FOX2", "noxes-jdam", "rseji-AGM", "jh17-cbu", "ch53-lift");
    public static final List<Integer> DRIVERS = List.of(0, 1, 0, 2, 0, 2);
    public static final List<String> LABELS = List.of("JH-17 对地（火箭/机炮/AGM）", "NOXES FOX2 制空", "NOXES JDAM 轰炸",
            "RSEJI 直升机（AGM+机枪）", "JH-17 集束轰炸（8×500kg）", "CH-53 运输机（指定降落）");

    /** The requested blueprint still determines the loadout, even when three share one roster type. */
    public static String model(int blueprint) {
        if (blueprint < 0 || blueprint >= BLUEPRINTS.size()) return "";
        return switch (BLUEPRINTS.get(blueprint)) {
            case "jh17", "jh17-cbu", "noxes-jdam" -> "attack";
            case "noxes-FOX2" -> "fighter";
            case "rseji-AGM" -> "rseji";
            case "ch53-lift" -> "ch53";
            default -> "";
        };
    }

    public static final int SHUTTLE = BLUEPRINTS.indexOf("ch53-lift");

    private AirSupportCatalog() {}
}
