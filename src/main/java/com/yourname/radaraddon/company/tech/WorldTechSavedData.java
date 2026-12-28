package com.yourname.radaraddon.company.tech;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 全服一条科技树 + 每人私有产线。 */
public class WorldTechSavedData extends SavedData {

    public static final String DATA_NAME = "radaraddon_world_tech";

    public final Map<String, NodeState> nodes = new LinkedHashMap<>();
    public final List<QuestState> quests = new ArrayList<>();
    public final Map<UUID, List<LineState>> lines = new HashMap<>();
    long nextDeadline; // Transient exact wake-up between regular one-second updates.
    /** OP 覆盖 / 新增的科技定义（按 id 盖掉内置）。 */
    public final Map<String, TechCatalog.Node> overlays = new LinkedHashMap<>();
    public final Map<String, TechCatalog.Recipe> recipeOverlays = new LinkedHashMap<>();
    /** OP 从编辑器删掉的 id（含内置）；保存同 id 会从这里拿掉并重新出现。 */
    public final Set<String> removedIds = new LinkedHashSet<>();
    /** 只删工厂配方、不删科技节点。NBT 键 removedRec，勿与 removed 混用。 */
    public final Set<String> removedRecipeIds = new LinkedHashSet<>();

    public static WorldTechSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                WorldTechSavedData::load, WorldTechSavedData::new, DATA_NAME);
    }

    public NodeState node(String id) {
        if (id == null || id.isBlank()) return null;
        return nodes.computeIfAbsent(id, k -> new NodeState(k));
    }

    public List<LineState> linesOf(UUID player) {
        if (player == null) return List.of();
        return lines.computeIfAbsent(player, k -> {
            List<LineState> list = new ArrayList<>();
            for (int i = 0; i < TechCatalog.MAX_LINES; i++) list.add(new LineState());
            return list;
        });
    }

    public static class NodeState {
        public final String id;
        public int chequePts;
        public int rpPts;
        public int timePts;
        long timeMark = -1;
        public int questPts;
        public int matPts;
        public boolean complete;

        public NodeState(String id) {
            this.id = id;
        }
    }

    public static class QuestState {
        public UUID id = UUID.randomUUID();
        public String nodeId = "";
        public TechCatalog.QuestKind kind = TechCatalog.QuestKind.CARGO;
        public long fromIsland;
        public long toIsland;
        public String itemId = "";
        public int count = 1;
        public int required = 1;
        public int progress;
        public long expiresAtMs;
        public String fromName = "";
        public String toName = "";
        public boolean done;
    }

    public static class LineState {
        public String recipeId = "";
        public int ticksLeft;
        long dueAt;
        int legacyDuration; // Older jobs have no frozen duration in the order.
        public int outputReady;
        public int batchQty;
        public boolean busy;
        public CompoundTag order = new CompoundTag();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag ns = new ListTag();
        for (NodeState n : nodes.values()) {
            CompoundTag t = new CompoundTag();
            t.putString("id", n.id);
            t.putInt("cheque", n.chequePts);
            t.putInt("rp", n.rpPts);
            t.putInt("sec", n.timePts);
            if (n.timeMark >= 0 && !n.complete) t.putLong("timeMark", n.timeMark);
            t.putInt("quest", n.questPts);
            t.putInt("mat", n.matPts);
            t.putBoolean("ok", n.complete);
            ns.add(t);
        }
        tag.put("nodes", ns);
        ListTag ov = new ListTag();
        for (TechCatalog.Node n : overlays.values()) {
            if (n != null) ov.add(TechCatalog.nodeNbt(n));
        }
        tag.put("overlays", ov);
        ListTag rv = new ListTag();
        for (TechCatalog.Recipe r : recipeOverlays.values()) {
            if (r != null) rv.add(TechCatalog.recipeNbt(r));
        }
        tag.put("recipeOv", rv);
        ListTag rem = new ListTag();
        for (String id : removedIds) {
            if (id != null && !id.isBlank()) rem.add(StringTag.valueOf(id));
        }
        tag.put("removed", rem);
        ListTag rrem = new ListTag();
        for (String id : removedRecipeIds) {
            if (id != null && !id.isBlank()) rrem.add(StringTag.valueOf(id));
        }
        tag.put("removedRec", rrem);
        ListTag qs = new ListTag();
        for (QuestState q : quests) {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", q.id);
            t.putString("n", q.nodeId);
            t.putString("k", q.kind.name());
            t.putLong("from", q.fromIsland);
            t.putLong("to", q.toIsland);
            t.putString("item", q.itemId);
            t.putInt("c", q.count);
            t.putInt("req", q.required);
            t.putInt("p", q.progress);
            t.putLong("exp", q.expiresAtMs);
            t.putString("fn", q.fromName);
            t.putString("tn", q.toName);
            t.putBoolean("done", q.done);
            qs.add(t);
        }
        tag.put("quests", qs);
        ListTag ls = new ListTag();
        for (Map.Entry<UUID, List<LineState>> e : lines.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("p", e.getKey());
            ListTag arr = new ListTag();
            for (LineState line : e.getValue()) {
                CompoundTag lt = new CompoundTag();
                lt.putString("r", line.recipeId == null ? "" : line.recipeId);
                lt.putInt("t", line.ticksLeft);
                if (line.busy && line.dueAt > 0) lt.putLong("dueAt", line.dueAt);
                if (line.busy && line.legacyDuration > 0) lt.putInt("legacyDuration", line.legacyDuration);
                lt.putInt("out", line.outputReady);
                lt.putInt("n", line.batchQty);
                lt.putBoolean("b", line.busy);
                if (!line.order.isEmpty()) lt.put("job", line.order.copy());
                arr.add(lt);
            }
            t.put("ls", arr);
            ls.add(t);
        }
        tag.put("lines", ls);
        return tag;
    }

    public static WorldTechSavedData load(CompoundTag tag) {
        WorldTechSavedData d = new WorldTechSavedData();
        ListTag ns = tag.getList("nodes", Tag.TAG_COMPOUND);
        for (int i = 0; i < ns.size(); i++) {
            CompoundTag t = ns.getCompound(i);
            NodeState n = new NodeState(t.getString("id"));
            n.chequePts = t.contains("cheque") ? t.getInt("cheque") : 0;
            n.rpPts = t.getInt("rp");
            n.timePts = t.contains("sec") ? t.getInt("sec") : 0;
            if (t.contains("timeMark")) n.timeMark = t.getLong("timeMark");
            n.questPts = t.getInt("quest");
            n.matPts = t.getInt("mat");
            n.complete = t.getBoolean("ok");
            if (!n.id.isBlank()) d.nodes.put(n.id, n);
        }
        ListTag ov = tag.getList("overlays", Tag.TAG_COMPOUND);
        for (int i = 0; i < ov.size(); i++) {
            TechCatalog.Node n = TechCatalog.nodeFromNbt(ov.getCompound(i));
            if (n != null) d.overlays.put(n.id(), n);
        }
        ListTag rv = tag.getList("recipeOv", Tag.TAG_COMPOUND);
        for (int i = 0; i < rv.size(); i++) {
            TechCatalog.Recipe r = TechCatalog.recipeFromNbt(rv.getCompound(i));
            if (r != null) d.recipeOverlays.put(r.id(), r);
        }
        ListTag rem = tag.getList("removed", Tag.TAG_STRING);
        for (int i = 0; i < rem.size(); i++) {
            String id = rem.getString(i);
            if (id != null && !id.isBlank()) d.removedIds.add(id);
        }
        ListTag rrem = tag.getList("removedRec", Tag.TAG_STRING);
        for (int i = 0; i < rrem.size(); i++) {
            String id = rrem.getString(i);
            if (id != null && !id.isBlank()) d.removedRecipeIds.add(id);
        }
        ListTag qs = tag.getList("quests", Tag.TAG_COMPOUND);
        for (int i = 0; i < qs.size(); i++) {
            CompoundTag t = qs.getCompound(i);
            if (!t.hasUUID("id")) continue;
            QuestState q = new QuestState();
            q.id = t.getUUID("id");
            q.nodeId = t.getString("n");
            try {
                q.kind = TechCatalog.QuestKind.valueOf(t.getString("k"));
            } catch (Exception ignored) {}
            q.fromIsland = t.getLong("from");
            q.toIsland = t.getLong("to");
            q.itemId = t.getString("item");
            q.count = Math.max(1, t.getInt("c"));
            q.required = Math.max(1, t.getInt("req"));
            q.progress = t.getInt("p");
            q.expiresAtMs = t.getLong("exp");
            q.fromName = t.getString("fn");
            q.toName = t.getString("tn");
            q.done = t.getBoolean("done");
            d.quests.add(q);
        }
        ListTag ls = tag.getList("lines", Tag.TAG_COMPOUND);
        for (int i = 0; i < ls.size(); i++) {
            CompoundTag t = ls.getCompound(i);
            if (!t.hasUUID("p")) continue;
            List<LineState> arr = new ArrayList<>();
            ListTag inner = t.getList("ls", Tag.TAG_COMPOUND);
            for (int j = 0; j < inner.size(); j++) {
                CompoundTag lt = inner.getCompound(j);
                LineState line = new LineState();
                line.recipeId = lt.getString("r");
                line.ticksLeft = lt.getInt("t");
                line.dueAt = lt.getLong("dueAt");
                line.legacyDuration = lt.getInt("legacyDuration");
                line.outputReady = lt.getInt("out");
                line.batchQty = lt.contains("n") ? Math.max(0, lt.getInt("n")) : 0;
                line.busy = lt.getBoolean("b");
                line.order = lt.getCompound("job");
                arr.add(line);
            }
            while (arr.size() < TechCatalog.MAX_LINES) arr.add(new LineState());
            d.lines.put(t.getUUID("p"), arr);
        }
        d.transferLegacyInvestments();
        return d;
    }

    /**
     * Credit a retired, partially paid technology to one successor only. Both records use
     * the original NBT fields. Leave excess on the old record and never spend a point twice.
     * Completed old technologies keep their former factory rights without financing other items.
     */
    void transferLegacyInvestments() {
        Map<String, TechCatalog.Node> builtins = TechCatalog.builtinNodes();
        for (var entry : TechCatalogSeed.creditTargets().entrySet()) {
            String from = entry.getKey(), to = entry.getValue();
            NodeState source = nodes.get(from);
            TechCatalog.Node def = builtins.get(to);
            if (source == null || source.complete || def == null || builtins.containsKey(from)
                    || removedIds.contains(from) || removedIds.contains(to)
                    || overlays.containsKey(from) || overlays.containsKey(to)) continue;
            if (source.chequePts <= 0 && source.rpPts <= 0) continue;
            NodeState target = node(to);
            if (target.complete) continue;
            int cheque = transferAmount(source.chequePts, target.chequePts, def.chequeNeed());
            int rp = transferAmount(source.rpPts, target.rpPts, def.rpNeed());
            int time = transferAmount(source.timePts, target.timePts, def.timeNeed());
            if (cheque == 0 && rp == 0 && time == 0) continue;
            source.chequePts -= cheque;
            source.rpPts -= rp;
            source.timePts -= time;
            target.chequePts += cheque;
            target.rpPts += rp;
            target.timePts += time;
            setDirty();
        }
    }

    private static int transferAmount(int available, int paid, int need) {
        if (available <= 0 || paid < 0 || paid >= need) return 0;
        return Math.min(available, need - paid);
    }
}
