package com.yourname.radaraddon.eventveh;

/**
 * PL-010 一次 VMod 蓝图采集结果：.vschem 字节（VMod 原生格式）+ 元数据。error 非空表示失败。顶层类。
 */
public final class EventVehSchem {

    public byte[] data;
    public int ships;
    /** VMod IShipSchematicInfo.getMaxObjectPos：以放置中心为原点的半尺寸。 */
    public double hx, hy, hz;
    public String error;

    public static EventVehSchem fail(String why) {
        EventVehSchem s = new EventVehSchem();
        s.error = why == null ? "未知错误" : why;
        return s;
    }
}
