package com.yourname.radaraddon.radionet;

/** APP-6 单位条目。顶层类，禁止塞进 Screen / EventBus。 */
public final class RadioNatoType {

    public final byte fn;
    public final byte cat;
    public final String zh;

    public RadioNatoType(byte fn, byte cat, String zh) {
        this.fn = fn;
        this.cat = cat;
        this.zh = zh == null ? "" : zh;
    }
}
