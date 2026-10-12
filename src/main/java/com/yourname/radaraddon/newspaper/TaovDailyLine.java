package com.yourname.radaraddon.newspaper;

import com.google.gson.JsonObject;

/** TAOV 日报一条新闻。顶层类，禁止塞进 Screen。 */
public final class TaovDailyLine {

    public String key = "";
    public String text = "";
    public boolean custom;
    public int origin = -1;

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("key", key == null ? "" : key);
        o.addProperty("text", text == null ? "" : text);
        o.addProperty("custom", custom);
        o.addProperty("origin", origin);
        return o;
    }

    public static TaovDailyLine fromJson(JsonObject o) {
        TaovDailyLine l = new TaovDailyLine();
        if (o == null) return l;
        l.key = o.has("key") ? o.get("key").getAsString() : "";
        l.text = o.has("text") ? o.get("text").getAsString() : "";
        l.custom = o.has("custom") && o.get("custom").getAsBoolean();
        l.origin = o.has("origin") ? o.get("origin").getAsInt() : -1;
        if (l.text == null) l.text = "";
        if (l.text.length() > NewsPaperCatalog.MAX_DAILY_LINE) {
            l.text = l.text.substring(0, NewsPaperCatalog.MAX_DAILY_LINE);
        }
        return l;
    }
}
