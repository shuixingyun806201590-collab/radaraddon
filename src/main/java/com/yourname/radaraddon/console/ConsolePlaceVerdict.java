package com.yourname.radaraddon.console;

/** 放置一块操作台方块的服务端判定（TK-007 1.2/1.4）。语言键见 {@link #langKey()}。 */
public enum ConsolePlaceVerdict {
    OK(""),
    /** 会让一台出现两个核心，或把两台连起来。 */
    TWO_CORES("console.limit.core"),
    /** 面板 &gt; 32、框架 &gt; 32 或离核心 &gt; 64 步。 */
    LIMIT("console.limit.panels");

    private final String langKey;

    ConsolePlaceVerdict(String langKey) {
        this.langKey = langKey;
    }

    public String langKey() {
        return langKey;
    }
}
