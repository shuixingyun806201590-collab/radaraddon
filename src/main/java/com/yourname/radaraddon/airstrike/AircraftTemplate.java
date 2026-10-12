package com.yourname.radaraddon.airstrike;

/**
 * 飞机数据模板——纯数据，无物理
 *
 * 借鉴MC RTS Carrier的AircraftTemplate设计：
 * - cruiseSpeed: 巡航速度（格/tick）
 * - turnSpeed: 转向速度（度/tick）
 * - preparationTicks: 整备时间
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/airstrike/AircraftTemplate.java
 */
public enum AircraftTemplate {

    // 鱼雷机：中等速度，良好转向
    TORPEDO("Torpedo", 0.42D, 2.5D, 2400),
    // 俯冲轰炸机：高速，中等转向
    DIVE_BOMBER("Dive Bomber", 0.46D, 2.0D, 2000),
    // 水平轰炸机：低速，差转向
    LEVEL_BOMBER("Level Bomber", 0.38D, 1.5D, 2800);

    public final String displayName;
    public final double cruiseSpeed;     // 格/tick
    public final double turnSpeed;       // 度/tick
    public final int preparationTicks;   // 整备时间

    AircraftTemplate(String displayName, double cruiseSpeed, double turnSpeed, int preparationTicks) {
        this.displayName = displayName;
        this.cruiseSpeed = cruiseSpeed;
        this.turnSpeed = turnSpeed;
        this.preparationTicks = preparationTicks;
    }
}
