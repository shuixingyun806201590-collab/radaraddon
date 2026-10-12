package com.yourname.radaraddon.client.display;

import java.util.HashMap;
import java.util.HashSet;

/** 战术桌面告警边沿状态；独立顶层类型供逐帧绘制安全加载。 */
public final class TacOsAlertState {
    public final HashSet<String> prevKeys = new HashSet<>();
    public final HashMap<String, Long> flashUntil = new HashMap<>();
    public String topLine = "";
    public int topCol = 0xFF6A8878;
}
