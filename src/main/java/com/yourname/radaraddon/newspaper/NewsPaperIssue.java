package com.yourname.radaraddon.newspaper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/** 一期报纸。顶层类。 */
public final class NewsPaperIssue {

    public String id = "";
    public String title = "大冒险日报";
    public String subtitle = "海上号外";
    public String dateLabel = "";
    public String volume = "第1期";
    public boolean published;
    public boolean front;
    public final List<NewsPaperBlock> blocks = new ArrayList<>();

    public NewsPaperIssue copy() {
        NewsPaperIssue i = new NewsPaperIssue();
        i.id = id;
        i.title = title;
        i.subtitle = subtitle;
        i.dateLabel = dateLabel;
        i.volume = volume;
        i.published = published;
        i.front = front;
        for (NewsPaperBlock b : blocks) i.blocks.add(b.copy());
        return i;
    }

    public int pageCount() {
        int max = 0;
        for (NewsPaperBlock b : blocks) max = Math.max(max, b.page);
        return Math.max(1, max + 1);
    }

    public List<NewsPaperBlock> ofPage(int page) {
        List<NewsPaperBlock> out = new ArrayList<>();
        for (NewsPaperBlock b : blocks) {
            if (b.page == page) out.add(b);
        }
        return out;
    }

    public NewsPaperBlock byId(String blockId) {
        if (blockId == null || blockId.isBlank()) return null;
        for (NewsPaperBlock b : blocks) {
            if (blockId.equals(b.id)) return b;
        }
        return null;
    }

    public void clamp() {
        id = NewsPaperCatalog.sanitizeId(id);
        if (title == null || title.isBlank()) title = "大冒险日报";
        if (title.length() > 48) title = title.substring(0, 48);
        if (subtitle == null) subtitle = "";
        if (subtitle.length() > 64) subtitle = subtitle.substring(0, 64);
        if (dateLabel == null) dateLabel = "";
        if (dateLabel.length() > 32) dateLabel = dateLabel.substring(0, 32);
        if (volume == null) volume = "";
        if (volume.length() > 24) volume = volume.substring(0, 24);
        while (blocks.size() > NewsPaperCatalog.MAX_BLOCKS) {
            blocks.remove(blocks.size() - 1);
        }
        for (NewsPaperBlock b : blocks) b.clamp();
    }

    public JsonObject toJson() {
        clamp();
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("title", title);
        o.addProperty("subtitle", subtitle);
        o.addProperty("date", dateLabel);
        o.addProperty("volume", volume);
        o.addProperty("published", published);
        o.addProperty("front", front);
        JsonArray arr = new JsonArray();
        for (NewsPaperBlock b : blocks) arr.add(b.toJson());
        o.add("blocks", arr);
        return o;
    }

    public JsonObject summaryJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("title", title == null || title.isBlank() ? id : title);
        o.addProperty("date", dateLabel == null ? "" : dateLabel);
        o.addProperty("volume", volume == null ? "" : volume);
        o.addProperty("published", published);
        o.addProperty("front", front);
        o.addProperty("pages", pageCount());
        o.addProperty("blocks", blocks.size());
        return o;
    }

    public static NewsPaperIssue fromJson(JsonObject o) {
        NewsPaperIssue i = new NewsPaperIssue();
        if (o == null) return i;
        i.id = str(o, "id");
        i.title = str(o, "title");
        i.subtitle = str(o, "subtitle");
        i.dateLabel = o.has("date") ? str(o, "date") : str(o, "dateLabel");
        i.volume = str(o, "volume");
        i.published = bool(o, "published");
        i.front = bool(o, "front");
        if (o.has("blocks") && o.get("blocks").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("blocks")) {
                if (!e.isJsonObject()) continue;
                NewsPaperBlock b = NewsPaperBlock.fromJson(e.getAsJsonObject());
                if (b.id == null || b.id.isBlank()) continue;
                i.blocks.add(b);
            }
        }
        i.clamp();
        return i;
    }

    public CompoundTag toNbt() {
        clamp();
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putString("title", title);
        t.putString("sub", subtitle);
        t.putString("date", dateLabel);
        t.putString("vol", volume);
        t.putBoolean("pub", published);
        t.putBoolean("front", front);
        ListTag list = new ListTag();
        for (NewsPaperBlock b : blocks) list.add(b.toNbt());
        t.put("blocks", list);
        return t;
    }

    public static NewsPaperIssue fromNbt(CompoundTag t) {
        NewsPaperIssue i = new NewsPaperIssue();
        if (t == null) return i;
        i.id = t.getString("id");
        i.title = t.getString("title");
        i.subtitle = t.getString("sub");
        i.dateLabel = t.getString("date");
        i.volume = t.getString("vol");
        i.published = t.getBoolean("pub");
        i.front = t.getBoolean("front");
        ListTag list = t.getList("blocks", Tag.TAG_COMPOUND);
        for (int n = 0; n < list.size(); n++) {
            NewsPaperBlock b = NewsPaperBlock.fromNbt(list.getCompound(n));
            if (b.id != null && !b.id.isBlank()) i.blocks.add(b);
        }
        i.clamp();
        return i;
    }

    public static NewsPaperIssue blank(String id, int index) {
        NewsPaperIssue i = new NewsPaperIssue();
        i.id = NewsPaperCatalog.sanitizeId(id);
        if (i.id.isEmpty()) i.id = "issue_" + Mth.clamp(index, 0, 99);
        i.title = "大冒险日报";
        i.subtitle = "号外";
        i.volume = "第" + Math.max(1, index + 1) + "期";
        i.dateLabel = "";
        NewsPaperBlock head = NewsPaperCatalog.newBlock(NewsPaperBlockKind.HEADLINE, 0, "b_head");
        head.title = "新刊头条";
        head.body = "";
        NewsPaperBlock body = NewsPaperCatalog.newBlock(NewsPaperBlockKind.BODY, 0, "b_body");
        body.body = "在此撰写正文。拖动版面块摆栏，右侧改文字与插图。";
        NewsPaperBlock img = NewsPaperCatalog.newBlock(NewsPaperBlockKind.IMAGE, 0, "b_img");
        img.image = NewsPaperCatalog.ILLUSTRATIONS[0];
        i.blocks.add(head);
        i.blocks.add(img);
        i.blocks.add(body);
        i.clamp();
        return i;
    }

    private static String str(JsonObject o, String k) {
        try {
            return o.has(k) ? o.get(k).getAsString() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean bool(JsonObject o, String k) {
        try {
            return o.has(k) && o.get(k).getAsBoolean();
        } catch (Exception e) {
            return false;
        }
    }
}
