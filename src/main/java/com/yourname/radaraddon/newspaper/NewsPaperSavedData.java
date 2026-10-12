package com.yourname.radaraddon.newspaper;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 全服报纸存档。 */
public class NewsPaperSavedData extends SavedData {

    public static final String DATA_NAME = "radaraddon_newspaper";

    public final Map<String, NewsPaperIssue> issues = new LinkedHashMap<>();
    public String currentId = "";
    /** TAOV 日报插图路径；空则用世界事件默认图。 */
    public String figure = "";
    /** 本机上传的 PNG；空则没有自定义插图。 */
    public byte[] heroPng = new byte[0];

    public static NewsPaperSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                NewsPaperSavedData::load, NewsPaperSavedData::create, DATA_NAME);
    }

    public static NewsPaperSavedData create() {
        NewsPaperSavedData d = new NewsPaperSavedData();
        NewsPaperCatalog.installJarDefault(d);
        d.setDirty();
        return d;
    }

    public static NewsPaperSavedData load(CompoundTag tag) {
        NewsPaperSavedData d = new NewsPaperSavedData();
        ListTag list = tag.getList("issues", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            NewsPaperIssue issue = NewsPaperIssue.fromNbt(list.getCompound(i));
            if (!issue.id.isEmpty()) d.issues.put(issue.id, issue);
        }
        d.currentId = NewsPaperCatalog.sanitizeId(tag.getString("current"));
        d.figure = NewsPaperCatalog.sanitizeFigure(tag.getString("figure"));
        if (tag.contains("heroPng")) {
            byte[] png = tag.getByteArray("heroPng");
            d.heroPng = NewsDailyImage.acceptPng(png);
        }
        if (d.issues.isEmpty()) {
            NewsPaperCatalog.installJarDefault(d);
        }
        if (d.currentId.isEmpty() || !d.issues.containsKey(d.currentId)) {
            NewsPaperIssue front = d.front();
            d.currentId = front == null ? "" : front.id;
        }
        return d;
    }

    public NewsPaperIssue get(String id) {
        String s = NewsPaperCatalog.sanitizeId(id);
        if (s.isEmpty()) return null;
        return issues.get(s);
    }

    public void put(NewsPaperIssue issue) {
        if (issue == null) return;
        issue.clamp();
        if (issue.id.isEmpty()) return;
        if (issue.front) {
            for (NewsPaperIssue o : issues.values()) {
                if (!issue.id.equals(o.id)) o.front = false;
            }
        }
        issues.put(issue.id, issue);
        if (currentId.isEmpty() || issue.front) currentId = issue.id;
        setDirty();
    }

    public boolean remove(String id) {
        String s = NewsPaperCatalog.sanitizeId(id);
        if (s.isEmpty()) return false;
        NewsPaperIssue gone = issues.remove(s);
        if (gone == null) return false;
        if (s.equals(currentId)) {
            NewsPaperIssue front = front();
            currentId = front == null ? (issues.isEmpty() ? "" : issues.keySet().iterator().next()) : front.id;
        }
        setDirty();
        return true;
    }

    public NewsPaperIssue front() {
        for (NewsPaperIssue i : issues.values()) {
            if (i.front && i.published) return i;
        }
        for (NewsPaperIssue i : issues.values()) {
            if (i.published) return i;
        }
        if (!currentId.isEmpty() && issues.containsKey(currentId)) return issues.get(currentId);
        return issues.isEmpty() ? null : issues.values().iterator().next();
    }

    public List<NewsPaperIssue> published() {
        List<NewsPaperIssue> out = new ArrayList<>();
        for (NewsPaperIssue i : issues.values()) {
            if (i.published) out.add(i);
        }
        if (out.isEmpty() && !issues.isEmpty()) out.add(issues.values().iterator().next());
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        int n = 0;
        for (NewsPaperIssue i : issues.values()) {
            if (n++ >= NewsPaperCatalog.MAX_ISSUES) break;
            list.add(i.toNbt());
        }
        tag.put("issues", list);
        tag.putString("current", currentId == null ? "" : currentId);
        tag.putString("figure", figure == null ? "" : figure);
        byte[] png = NewsDailyImage.acceptPng(heroPng);
        if (png.length > 8) tag.putByteArray("heroPng", png);
        return tag;
    }
}
