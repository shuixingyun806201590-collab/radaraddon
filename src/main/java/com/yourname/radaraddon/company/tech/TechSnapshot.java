package com.yourname.radaraddon.company.tech;

import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.logistics.FastCd;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** 大厅科技/工厂页快照：节点定义 + 进度 + 任务 + 产线。 */
public class TechSnapshot {

    public static final class NodeView {
        public String id = "";
        public String name = "";
        public String branch = "radar";
        public final List<String> prereqs = new ArrayList<>();
        public boolean unlocked;
        public boolean complete;
        public int cheque;
        public int rp;
        public int time;
        public int quest;
        public int mat;
        public int chequeNeed;
        public int rpNeed;
        public int timeNeed;
        private boolean fastCd;
        public int displayedTimeNeed() { return fastCd ? Math.min(timeNeed, FastCd.TICKS / 20) : timeNeed; }
        public int questNeed;
        public int matNeed;
        public TechCatalog.QuestKind questKind = TechCatalog.QuestKind.NONE;
        public String unlockRecipe = "";
        public String iconId = "";
        public String blurb = "";
        public String media = "";
        public final List<TechCatalog.Cost> extraMats = new ArrayList<>();
        public int col;
        public int row;
    }

    public static final class QuestView {
        public String nodeId = "";
        public TechCatalog.QuestKind kind = TechCatalog.QuestKind.NONE;
        public String fromName = "";
        public String toName = "";
        public String itemId = "";
        public int count = 1;
        public int required = 1;
        public int progress;
        public long expiresAtMs;
        public boolean done;
    }

    public static final class LineView {
        public String recipeId = "";
        public int ticksLeft;
        public int outputReady;
        public int batchQty;
        public boolean busy;
    }

    public static final class RecipeView {
        public String id = "";
        public String name = "";
        public String techId = "";
        public boolean unlocked;
        public final List<TechCatalog.Cost> inputs = new ArrayList<>();
        public String outputId = "";
        public int outputCount = 1;
        public int seconds = 30;
    }

    public final List<NodeView> nodes = new ArrayList<>();
    public final List<QuestView> quests = new ArrayList<>();
    public final List<LineView> lines = new ArrayList<>();
    public final List<RecipeView> recipes = new ArrayList<>();
    public int walletCheque;
    public int walletRp;
    private boolean fastCd;
    void fastCd(boolean enabled) {
        fastCd = enabled;
        for (var node : nodes) node.fastCd = enabled;
    }

    public NodeView node(String id) {
        if (id == null || id.isEmpty()) return null;
        for (NodeView n : nodes) {
            if (id.equals(n.id)) return n;
        }
        return null;
    }

    public QuestView questFor(String nodeId) {
        if (nodeId == null) return null;
        for (QuestView q : quests) {
            if (nodeId.equals(q.nodeId) && !q.done) return q;
        }
        return null;
    }

    public RecipeView recipe(String id) {
        if (id == null || id.isEmpty()) return null;
        for (RecipeView r : recipes) {
            if (id.equals(r.id)) return r;
        }
        return null;
    }

    public void installClientCatalog() {
        List<TechCatalog.Node> defs = new ArrayList<>();
        for (NodeView n : nodes) {
            defs.add(new TechCatalog.Node(n.id, n.name, n.branch, n.prereqs, n.chequeNeed, n.rpNeed, n.timeNeed,
                    n.questNeed, n.questKind, n.unlockRecipe, n.iconId, n.blurb, n.media, n.extraMats, n.col, n.row,
                    TechCatalog.isBuiltin(n.id)));
        }
        List<TechCatalog.Recipe> recs = new ArrayList<>();
        for (RecipeView r : recipes) {
            recs.add(new TechCatalog.Recipe(r.id, r.name, r.techId, r.inputs, r.outputId, r.outputCount, r.seconds));
        }
        TechCatalog.installClient(defs, recs);
    }

    public static TechSnapshot build(ServerPlayer player) {
        TechSnapshot snap = new TechSnapshot();
        if (player == null || player.server == null) return snap;
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        var clock = FastCd.get(player.serverLevel());
        long tick = player.server.overworld().getGameTime();
        var catalog=TechCatalog.merged(data);
        var phase=WorldTechOps.stages(data,catalog);
        for (TechCatalog.Node def : catalog.values()) {
            WorldTechSavedData.NodeState st = data.nodes.get(def.id());
            NodeView n = new NodeView();
            n.id = def.id();
            n.name = def.name();
            n.branch = def.branch();
            n.prereqs.addAll(def.prereqs());
            n.unlocked = WorldTechOps.unlocked(data,catalog,phase,def.id());
            n.complete = st != null && st.complete;
            n.cheque = st == null ? 0 : st.chequePts;
            n.rp = st == null ? 0 : st.rpPts;
            n.time = WorldTechOps.progress(def, st, clock, tick);
            n.quest = st == null ? 0 : st.questPts;
            n.mat = st == null ? 0 : st.matPts;
            n.chequeNeed = def.chequeNeed();
            n.rpNeed = def.rpNeed();
            n.timeNeed = def.timeNeed();
            n.questNeed = def.questNeed();
            n.matNeed = def.extraMatTotal();
            n.questKind = def.quest();
            n.unlockRecipe = def.unlockRecipe();
            n.iconId = def.iconId();
            n.blurb = def.blurb();
            n.media = def.media();
            n.extraMats.addAll(def.extraMats());
            n.col = def.col();
            n.row = def.row();
            snap.nodes.add(n);
        }
        snap.walletCheque = ChequeCurrency.balanceInInventory(player.getInventory());
        snap.walletRp = TaovFactionBridge.researchPoints(player);
        long now = System.currentTimeMillis();
        for (WorldTechSavedData.QuestState q : data.quests) {
            if (q.done) continue;
            if (q.expiresAtMs > 0 && now > q.expiresAtMs) continue;
            QuestView v = new QuestView();
            v.nodeId = q.nodeId == null ? "" : q.nodeId;
            v.kind = q.kind == null ? TechCatalog.QuestKind.NONE : q.kind;
            v.fromName = q.fromName == null ? "" : q.fromName;
            v.toName = q.toName == null ? "" : q.toName;
            v.itemId = q.itemId == null ? "" : q.itemId;
            v.count = Math.max(1, q.count);
            v.required = Math.max(1, q.required);
            v.progress = q.progress;
            v.expiresAtMs = q.expiresAtMs;
            v.done = q.done;
            snap.quests.add(v);
        }
        List<WorldTechSavedData.LineState> src = data.linesOf(player.getUUID());
        int visible=TechCatalog.MAX_LINES;
        for (int i = 0; i < visible; i++) {
            LineView v = new LineView();
            if (i < src.size()) {
                WorldTechSavedData.LineState line = src.get(i);
                v.recipeId = line.recipeId == null ? "" : line.recipeId;
                v.ticksLeft = FactoryOrders.remaining(line, clock, tick);
                v.outputReady = line.outputReady;
                v.batchQty = line.batchQty;
                v.busy = line.busy;
            }
            snap.lines.add(v);
        }
        for (TechCatalog.Recipe rec : TechCatalog.recipes(data)) {
            RecipeView v = new RecipeView();
            v.id = rec.id();
            v.name = rec.name();
            v.techId = rec.techId();
            v.unlocked = WorldTechOps.recipeAvailable(data, rec);
            v.inputs.addAll(rec.inputs());
            v.outputId = rec.outputId();
            v.outputCount = rec.outputCount();
            v.seconds = rec.seconds();
            snap.recipes.add(v);
        }
        snap.fastCd(clock.enabled());
        return snap;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(walletCheque);
        buf.writeVarInt(walletRp);
        int nCount = Math.min(TechCatalog.SYNC_MAX_NODES, nodes.size());
        buf.writeVarInt(nCount);
        for (int i = 0; i < nCount; i++) {
            NodeView n = nodes.get(i);
            buf.writeUtf(n.id == null ? "" : n.id, 32);
            buf.writeUtf(n.name == null ? "" : n.name, 24);
            buf.writeUtf(n.branch == null ? "" : n.branch, 16);
            buf.writeVarInt(Math.min(6, n.prereqs.size()));
            for (int p = 0; p < Math.min(6, n.prereqs.size()); p++) {
                buf.writeUtf(n.prereqs.get(p) == null ? "" : n.prereqs.get(p), 32);
            }
            buf.writeBoolean(n.unlocked);
            buf.writeBoolean(n.complete);
            buf.writeVarInt(n.cheque);
            buf.writeVarInt(n.rp);
            buf.writeVarInt(n.time);
            buf.writeVarInt(n.quest);
            buf.writeVarInt(n.mat);
            buf.writeVarInt(n.chequeNeed);
            buf.writeVarInt(n.rpNeed);
            buf.writeVarInt(n.timeNeed);
            buf.writeVarInt(n.questNeed);
            buf.writeVarInt(n.matNeed);
            buf.writeEnum(n.questKind == null ? TechCatalog.QuestKind.NONE : n.questKind);
            buf.writeUtf(n.unlockRecipe == null ? "" : n.unlockRecipe, 32);
            buf.writeUtf(n.iconId == null ? "" : n.iconId, 64);
            buf.writeUtf(n.blurb == null ? "" : n.blurb, 240);
            buf.writeUtf(n.media == null ? "" : n.media, 80);
            buf.writeVarInt(Math.min(TechCatalog.MAX_MAT_SLOTS, n.extraMats.size()));
            for (int m = 0; m < Math.min(TechCatalog.MAX_MAT_SLOTS, n.extraMats.size()); m++) {
                TechCatalog.Cost c = n.extraMats.get(m);
                buf.writeUtf(c.itemId() == null ? "" : c.itemId(), 64);
                buf.writeVarInt(c.count());
            }
            buf.writeVarInt(n.col);
            buf.writeVarInt(n.row);
        }
        buf.writeVarInt(Math.min(16, quests.size()));
        int qCount = Math.min(16, quests.size());
        for (int i = 0; i < qCount; i++) {
            QuestView q = quests.get(i);
            buf.writeUtf(q.nodeId == null ? "" : q.nodeId, 32);
            buf.writeEnum(q.kind == null ? TechCatalog.QuestKind.NONE : q.kind);
            buf.writeUtf(q.fromName == null ? "" : q.fromName, 40);
            buf.writeUtf(q.toName == null ? "" : q.toName, 40);
            buf.writeUtf(q.itemId == null ? "" : q.itemId, 64);
            buf.writeVarInt(q.count);
            buf.writeVarInt(q.required);
            buf.writeVarInt(q.progress);
            buf.writeLong(q.expiresAtMs);
            buf.writeBoolean(q.done);
        }
        buf.writeVarInt(Math.min(8, lines.size()));
        int lCount = Math.min(8, lines.size());
        for (int i = 0; i < lCount; i++) {
            LineView l = lines.get(i);
            buf.writeUtf(l.recipeId == null ? "" : l.recipeId, 32);
            buf.writeVarInt(l.ticksLeft);
            buf.writeVarInt(l.outputReady);
            buf.writeBoolean(l.busy);
            buf.writeVarInt(Math.max(0, l.batchQty));
        }
        int rCount = Math.min(TechCatalog.SYNC_MAX_RECIPES, recipes.size());
        buf.writeVarInt(rCount);
        for (int i = 0; i < rCount; i++) {
            RecipeView r = recipes.get(i);
            buf.writeUtf(r.id == null ? "" : r.id, 32);
            buf.writeUtf(r.name == null ? "" : r.name, 24);
            buf.writeUtf(r.techId == null ? "" : r.techId, 32);
            buf.writeBoolean(r.unlocked);
            buf.writeUtf(r.outputId == null ? "" : r.outputId, 64);
            buf.writeVarInt(r.outputCount);
            buf.writeVarInt(r.seconds);
            buf.writeVarInt(Math.min(6, r.inputs.size()));
            for (int m = 0; m < Math.min(6, r.inputs.size()); m++) {
                TechCatalog.Cost c = r.inputs.get(m);
                buf.writeUtf(c.itemId() == null ? "" : c.itemId(), 64);
                buf.writeVarInt(c.count());
            }
        }
        // TechSyncPacket contains only this snapshot. Keep formal editor values
        // untouched, append an optional display flag only in debug mode.
        if (fastCd) buf.writeBoolean(true);
    }

    public static TechSnapshot read(FriendlyByteBuf buf) {
        TechSnapshot snap = new TechSnapshot();
        snap.walletCheque = buf.readVarInt();
        snap.walletRp = buf.readVarInt();
        int nCount = Math.min(TechCatalog.SYNC_MAX_NODES, buf.readVarInt());
        for (int i = 0; i < nCount; i++) {
            NodeView n = new NodeView();
            n.id = buf.readUtf(32);
            n.name = buf.readUtf(24);
            n.branch = buf.readUtf(16);
            int pc = Math.min(6, buf.readVarInt());
            for (int p = 0; p < pc; p++) n.prereqs.add(buf.readUtf(32));
            n.unlocked = buf.readBoolean();
            n.complete = buf.readBoolean();
            n.cheque = buf.readVarInt();
            n.rp = buf.readVarInt();
            n.time = buf.readVarInt();
            n.quest = buf.readVarInt();
            n.mat = buf.readVarInt();
            n.chequeNeed = buf.readVarInt();
            n.rpNeed = buf.readVarInt();
            n.timeNeed = buf.readVarInt();
            n.questNeed = buf.readVarInt();
            n.matNeed = buf.readVarInt();
            n.questKind = buf.readEnum(TechCatalog.QuestKind.class);
            n.unlockRecipe = buf.readUtf(32);
            n.iconId = buf.readUtf(64);
            n.blurb = buf.readUtf(240);
            n.media = buf.readUtf(80);
            int mc = Math.min(TechCatalog.MAX_MAT_SLOTS, buf.readVarInt());
            for (int m = 0; m < mc; m++) {
                n.extraMats.add(new TechCatalog.Cost(buf.readUtf(64), buf.readVarInt()));
            }
            n.col = buf.readVarInt();
            n.row = buf.readVarInt();
            snap.nodes.add(n);
        }
        int qCount = Math.min(16, buf.readVarInt());
        for (int i = 0; i < qCount; i++) {
            QuestView q = new QuestView();
            q.nodeId = buf.readUtf(32);
            q.kind = buf.readEnum(TechCatalog.QuestKind.class);
            q.fromName = buf.readUtf(40);
            q.toName = buf.readUtf(40);
            q.itemId = buf.readUtf(64);
            q.count = buf.readVarInt();
            q.required = buf.readVarInt();
            q.progress = buf.readVarInt();
            q.expiresAtMs = buf.readLong();
            q.done = buf.readBoolean();
            snap.quests.add(q);
        }
        int lCount = Math.min(8, buf.readVarInt());
        for (int i = 0; i < lCount; i++) {
            LineView l = new LineView();
            l.recipeId = buf.readUtf(32);
            l.ticksLeft = buf.readVarInt();
            l.outputReady = buf.readVarInt();
            l.busy = buf.readBoolean();
            l.batchQty = buf.readVarInt();
            snap.lines.add(l);
        }
        int rCount = Math.min(TechCatalog.SYNC_MAX_RECIPES, buf.readVarInt());
        for (int i = 0; i < rCount; i++) {
            RecipeView r = new RecipeView();
            r.id = buf.readUtf(32);
            r.name = buf.readUtf(24);
            r.techId = buf.readUtf(32);
            r.unlocked = buf.readBoolean();
            r.outputId = buf.readUtf(64);
            r.outputCount = buf.readVarInt();
            r.seconds = buf.readVarInt();
            int ic = Math.min(6, buf.readVarInt());
            for (int m = 0; m < ic; m++) {
                r.inputs.add(new TechCatalog.Cost(buf.readUtf(64), buf.readVarInt()));
            }
            snap.recipes.add(r);
        }
        if (buf.isReadable()) snap.fastCd(buf.readBoolean());
        return snap;
    }
}
