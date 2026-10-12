package com.yourname.radaraddon.radionet;

/** ATP 预制语条目。顶层类，禁止塞进 EventBus / Screen。 */
public final class RadioNetPhrase {

    public final String id;
    public final String zh;
    public final String en;
    public final String group;

    public RadioNetPhrase(String id, String zh, String en) {
        this(id, zh, en, "");
    }

    public RadioNetPhrase(String id, String zh, String en, String group) {
        this.id = id;
        this.zh = zh;
        this.en = en;
        this.group = group == null ? "" : group;
    }
}
