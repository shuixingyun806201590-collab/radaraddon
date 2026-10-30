package com.yourname.radaraddon.gal;

/**
 * 教程右侧滑动目录。独立顶层类，禁止塞进 Screen。
 * 01-04 是 10-12 的老四课；05-17 是 GAL-2（10-29）新课（14 = PL-008 雷达操作台；15-17 = 原"以后的课"）；最后一行是没写的课，锁着。
 */
public final class GalTutorialToc {

    private GalTutorialToc() {}

    private static final String[] TITLES = {
            "简易雷达站", "基础发射单元", "IFF · A射B导", "垂发导弹",
            "履带载具", "起落架 · 刹车", "机载雷达", "光电吊舱", "弹射 · 阻拦索",
            "ECS 反导", "舰船 AI 核心", "模块化转台", "巨炮 · 登机梯", "雷达操作台",
            "声纳 · 鱼雷", "固定相控阵", "重磅炸弹 · 机炮吊舱",
            "以后的课"
    };

    private static final String[] SUBS = {
            "天线 · 馈源 · 搜索 · 火控", "跟踪 · 挂架 · 底座 · 击落", "ANT · SHR · FTT", "注油 · 火控 · GPS指示器",
            "自动档 · 液气 · 断带修理", "GR · 轮刹 · 停机刹车", "ANT · 扫描 · 跟踪 · 头瞄", "F锁 · 激光 · GPS点", "EMALS · 尾钩 · 透镜",
            "天线 · 武器 · 半自动", "巡逻 · 跟随 · 交战规则", "多级 · 设定 · 炮手位", "3×3 · 登机梯 · 调船", "说明书 · 坐席 · 修复",
            "被动 · 主动 · 锁定 · 鱼雷管", "拼阵面 · 阵面设置 · ANT", "挂架 · BOMB/PEN · 弹药箱",
            "等新内容"
    };

    private static final String[] SCRIPTS = {
            "tutorial_radar", "tutorial_launch", "tutorial_iff", "tutorial_vls",
            "tutorial_tracks", "tutorial_gear", "tutorial_air_radar", "tutorial_eo_pod", "tutorial_carrier",
            "tutorial_ecs", "tutorial_ship_ai", "tutorial_tel", "tutorial_misc", "tutorial_console",
            "tutorial_sonar", "tutorial_array", "tutorial_heavy",
            ""
    };

    private static final String[] MEDIA = {
            "lesson:radar_station", "lesson:launch_unit", "lesson:iff", "lesson:vls",
            "lesson:tracks", "lesson:gear", "lesson:air_radar", "lesson:eo_tgp", "lesson:carrier",
            "lesson:ecs2", "lesson:ship_ai", "lesson:tel", "lesson:naval_misc", "lesson:radar_console",
            "lesson:sonar_torpedo", "lesson:fixed_array", "lesson:heavy_bombs",
            ""
    };

    public static final int SIZE = TITLES.length;

    public static boolean applies(String scriptId) {
        if (scriptId == null || scriptId.isBlank()) return false;
        return scriptId.startsWith("tutorial");
    }

    public static String num(int i) {
        return i < 0 || i >= SIZE ? "--" : String.format("%02d", i + 1);
    }

    public static String title(int i) {
        return i < 0 || i >= SIZE ? "" : TITLES[i];
    }

    public static String sub(int i) {
        return i < 0 || i >= SIZE ? "" : SUBS[i];
    }

    public static String script(int i) {
        return i < 0 || i >= SIZE ? "" : SCRIPTS[i];
    }

    public static String media(int i) {
        return i < 0 || i >= SIZE ? "" : MEDIA[i];
    }

    public static boolean locked(int i) {
        return i < 0 || i >= SIZE || SCRIPTS[i].isEmpty();
    }

    public static int indexOf(String scriptId) {
        if (scriptId == null || scriptId.isEmpty()) return -1;
        for (int i = 0; i < SIZE; i++) {
            if (scriptId.equals(SCRIPTS[i])) return i;
        }
        return -1;
    }
}
