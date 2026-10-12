package com.yourname.radaraddon.client.display;

/** 战术桌面应用 ID；顺序是网络/存档协议的一部分，只能在末尾追加。 */
enum App {
    FCS("FCS", 0xFFFF6644),
    SEARCH("SRCH", 0xFF3CFF9A),
    SONAR("SONR", 0xFF66CCFF),
    MARK("MARK", 0xFFFFCC66),
    DEPTH("DEEP", 0xFF88AACC),
    GYRO("GYRO", 0xFFE0C060),
    AH("AH", 0xFF66AADD),
    SPD("SPD", 0xFF88FFAA),
    SAT("SAT", 0xFF44CCFF),
    OP("OP", 0xFFB8FFE0),
    LOCK("LOCK", 0xFFFF8866),
    HYDRO("HYDR", 0xFFE0C060),
    ALRT("ALRT", 0xFFFF6644),
    CLK("CLK", 0xFFAADDEE),
    POS("POS", 0xFF88FFCC),
    AIR("AIR", 0xFF00E5FF),
    MSL("MSL", 0xFFFF8866),
    LOG("LOG", 0xFF9AB8A8),
    RADIO("RAD", 0xFFE8C060),
    REACT("RCT", 0xFF66FF99),
    MINE("MINE", 0xFFFFAA66),
    SNAKE("SNK", 0xFF3CFF9A),
    HELM("HELM", 0xFF88FFAA),
    BOARD("GPS", 0xFF3CFF9A);

    final String label;
    final int accent;

    App(String label, int accent) {
        this.label = label;
        this.accent = accent;
    }
}
