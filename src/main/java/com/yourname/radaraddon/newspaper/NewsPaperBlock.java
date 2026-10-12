package com.yourname.radaraddon.newspaper;

import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/** 一期报纸上的一块版面。顶层类，不要写成 Screen 内部 record。 */
public final class NewsPaperBlock {

    public String id = "";
    public int page;
    public NewsPaperBlockKind kind = NewsPaperBlockKind.BODY;
    public int x = 40;
    public int y = 200;
    public int w = 440;
    public int h = 240;
    public String title = "";
    public String body = "";
    public String image = "";
    public String align = "left";
    public float scale = 1f;

    public NewsPaperBlock copy() {
        NewsPaperBlock b = new NewsPaperBlock();
        b.id = id;
        b.page = page;
        b.kind = kind;
        b.x = x;
        b.y = y;
        b.w = w;
        b.h = h;
        b.title = title;
        b.body = body;
        b.image = image;
        b.align = align;
        b.scale = scale;
        return b;
    }

    public void clamp() {
        page = Mth.clamp(page, 0, NewsPaperCatalog.MAX_PAGES - 1);
        w = Mth.clamp(w, 24, NewsPaperCatalog.PAGE_U);
        h = Mth.clamp(h, kind == NewsPaperBlockKind.RULE ? 4 : 18, NewsPaperCatalog.PAGE_V);
        x = Mth.clamp(x, 0, NewsPaperCatalog.PAGE_U - 8);
        y = Mth.clamp(y, 0, NewsPaperCatalog.PAGE_V - 8);
        if (x + w > NewsPaperCatalog.PAGE_U) x = NewsPaperCatalog.PAGE_U - w;
        if (y + h > NewsPaperCatalog.PAGE_V) y = NewsPaperCatalog.PAGE_V - h;
        scale = Mth.clamp(scale, 0.7f, 2.4f);
        if (title != null && title.length() > NewsPaperCatalog.MAX_TITLE) {
            title = title.substring(0, NewsPaperCatalog.MAX_TITLE);
        }
        if (body != null && body.length() > NewsPaperCatalog.MAX_BODY) {
            body = body.substring(0, NewsPaperCatalog.MAX_BODY);
        }
        if (image != null && image.length() > 96) image = image.substring(0, 96);
        if (!"center".equals(align) && !"right".equals(align)) align = "left";
        if (kind == null) kind = NewsPaperBlockKind.BODY;
        if (id == null) id = "";
        if (title == null) title = "";
        if (body == null) body = "";
        if (image == null) image = "";
    }

    public JsonObject toJson() {
        clamp();
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("page", page);
        o.addProperty("kind", kind.name());
        o.addProperty("x", x);
        o.addProperty("y", y);
        o.addProperty("w", w);
        o.addProperty("h", h);
        o.addProperty("title", title);
        o.addProperty("body", body);
        o.addProperty("image", image);
        o.addProperty("align", align);
        o.addProperty("scale", scale);
        return o;
    }

    public static NewsPaperBlock fromJson(JsonObject o) {
        NewsPaperBlock b = new NewsPaperBlock();
        if (o == null) return b;
        b.id = str(o, "id");
        b.page = i(o, "page", 0);
        b.kind = NewsPaperBlockKind.parse(str(o, "kind"));
        b.x = i(o, "x", 40);
        b.y = i(o, "y", 200);
        b.w = i(o, "w", 440);
        b.h = i(o, "h", 240);
        b.title = str(o, "title");
        b.body = str(o, "body");
        b.image = str(o, "image");
        b.align = str(o, "align");
        if (o.has("scale")) {
            try {
                b.scale = o.get("scale").getAsFloat();
            } catch (Exception ignored) {
            }
        }
        b.clamp();
        return b;
    }

    public CompoundTag toNbt() {
        clamp();
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putInt("p", page);
        t.putString("k", kind.name());
        t.putInt("x", x);
        t.putInt("y", y);
        t.putInt("w", w);
        t.putInt("h", h);
        t.putString("t", title);
        t.putString("b", body);
        t.putString("i", image);
        t.putString("a", align);
        t.putFloat("s", scale);
        return t;
    }

    public static NewsPaperBlock fromNbt(CompoundTag t) {
        NewsPaperBlock b = new NewsPaperBlock();
        if (t == null) return b;
        b.id = t.getString("id");
        b.page = t.getInt("p");
        b.kind = NewsPaperBlockKind.parse(t.getString("k"));
        b.x = t.getInt("x");
        b.y = t.getInt("y");
        b.w = t.getInt("w");
        b.h = t.getInt("h");
        b.title = t.getString("t");
        b.body = t.getString("b");
        b.image = t.getString("i");
        b.align = t.getString("a");
        b.scale = t.contains("s") ? t.getFloat("s") : 1f;
        b.clamp();
        return b;
    }

    private static String str(JsonObject o, String k) {
        try {
            return o.has(k) ? o.get(k).getAsString() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static int i(JsonObject o, String k, int d) {
        try {
            return o.has(k) ? o.get(k).getAsInt() : d;
        } catch (Exception e) {
            return d;
        }
    }
}
