package com.yourname.radaraddon.company;

public enum DailyMissionKind {
    CAP("日常制空", "两波巡逻编队 · 击落 3 架", 800, 220, 35),
    INTERCEPT("拦截目标", "截击主机 1 架 · 护航机 2 架", 800, 240, 40),
    SEAD("防空压制", "警戒雷达必毁 · 共摧毁 3 个单元", 1600, 300, 50),
    BASE_DESTROY("摧毁敌人基地", "仓库、雷达站、燃料站全部摧毁", 50, 260, 45),
    CAS_FRONTLINE("前线支援", "击杀步兵 " + FrontOrder.INFANTRY_TARGET + " 名 · 击毁装甲 " + FrontOrder.ARMOR_TARGET + " 辆", 56, 320, 55),
    CITY_BOMBING("后方城市轰炸", "标准投量 256 · 有效命中 ≥50%", 48, 280, 45),
    HVT_CONVOY("车队猎杀", "护卫车队 · 击毁指定重型核心", 40, 250, 40);

    private final String title, brief;
    final int radius, cheque, rp;
    DailyMissionKind(String title, String brief, int radius, int cheque, int rp) {
        this.title = title;
        this.brief = brief;
        this.radius = radius;
        this.cheque = cheque;
        this.rp = rp;
    }

    public boolean fighter() { return this == CAP || this == INTERCEPT; }
    public String title() { return title; }
    public String brief() { return brief; }
}
