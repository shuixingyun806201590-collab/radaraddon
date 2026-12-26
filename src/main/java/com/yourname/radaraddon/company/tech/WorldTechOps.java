package com.yourname.radaraddon.company.tech;

import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.economy.CommodityIds;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class WorldTechOps {

    private WorldTechOps() {}

    public static boolean unlocked(WorldTechSavedData data, String nodeId) {
        var catalog=TechCatalog.merged(data);
        return unlocked(data,catalog,stages(data,catalog),nodeId);
    }

    static ResearchStages stages(WorldTechSavedData data, java.util.Map<String,TechCatalog.Node> catalog) {
        var graph=new java.util.LinkedHashMap<String,List<String>>();
        catalog.forEach((id,n)->graph.put(id,n.prereqs()));
        return new ResearchStages(graph,id->data.nodes.containsKey(id) && data.nodes.get(id).complete);
    }

    static boolean unlocked(WorldTechSavedData data, java.util.Map<String,TechCatalog.Node> catalog,
                            ResearchStages stages,String nodeId) {
        TechCatalog.Node def=catalog.get(nodeId);
        if(def==null) return false;
        var prior=data.nodes.get(nodeId);
        if(prior!=null && prior.complete) return true;
        if(!stages.allows(nodeId,prior!=null && (started(prior)||prior.timePts>0||prior.questPts>0))) return false;
        for (String pre : def.prereqs()) {
            if (!catalog.containsKey(pre)) continue;
            WorldTechSavedData.NodeState st = data.nodes.get(pre);
            if (st == null || !st.complete) return false;
        }
        return true;
    }

    public static boolean recipeUnlocked(WorldTechSavedData data, String recipeId) {
        TechCatalog.Recipe r = TechCatalog.recipe(data, recipeId);
        return recipeAvailable(data,r);
    }

    static boolean recipeAvailable(WorldTechSavedData data, TechCatalog.Recipe r) {
        if (r == null) return false;
        if (r.techId() == null || r.techId().isBlank()) return true;
        WorldTechSavedData.NodeState st = data.nodes.get(r.techId());
        if (st != null && st.complete) return true;

        // Grandfather individual recipes, never new products or OP overrides.
        if (TechCatalog.builtinRecipes().get(r.id()) != r || data.overlays.containsKey(r.techId())) return false;
        String oldId = TechCatalogSeed.previousTech(r.id());
        if (oldId == null || data.removedIds.contains(oldId) || data.overlays.containsKey(oldId)) return false;
        var old = data.nodes.get(oldId);
        if (old == null || !old.complete) return false;
        // Only the old shoulder-launcher kit included fixed launchers.
        if ("msl_pads".equals(oldId)) return old.chequePts == 18 && old.rpPts == 12;
        // The former landing pack did not require dev_wheel. Retain its two moved recipes only.
        return "dev_landing".equals(oldId) || !TechCatalog.isBuiltin(oldId);
    }

    public static String fundHeld(ServerPlayer player, String nodeId) {
        return fundCheque(player, nodeId);
    }

    public static String fundCheque(ServerPlayer player, String nodeId) {
        if (player == null) return "§c无效玩家";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Node def = TechCatalog.node(data, nodeId);
        if (def == null) return "§c没有这条科技";
        if (!unlocked(data, nodeId)) return "§e全服阶段或前置科技尚未满足";
        WorldTechSavedData.NodeState st = data.node(nodeId);
        if (st.complete) return "§e已经研究完";
        int remain = Math.max(0, def.chequeNeed() - st.chequePts);
        if (remain <= 0) return "§e绿宝石券已经投满";
        if (!ChequeCurrency.itemsPresent()) return "§c未安装绿宝石券（taov_core:emerald_cheque）";
        int have = ChequeCurrency.balanceInInventory(player.getInventory());
        if (have <= 0) return "§e背包没有绿宝石券";
        int take = Math.min(remain, have);
        if (!ChequeCurrency.tryTake(player, take)) return "§c扣券失败";
        st.chequePts += take;
        data.setDirty();
        return "§a已向「" + def.name() + "」投入 " + take + " 绿宝石券（" + st.chequePts + "/" + def.chequeNeed() + "）";
    }

    public static String fundRp(ServerPlayer player, String nodeId) {
        if (player == null) return "§c无效玩家";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Node def = TechCatalog.node(data, nodeId);
        if (def == null) return "§c没有这条科技";
        if (!unlocked(data, nodeId)) return "§e全服阶段或前置科技尚未满足";
        WorldTechSavedData.NodeState st = data.node(nodeId);
        if (st.complete) return "§e已经研究完";
        int remain = Math.max(0, def.rpNeed() - st.rpPts);
        if (remain <= 0) return "§e研发点已经投满";
        int have = TaovFactionBridge.researchPoints(player);
        if (have <= 0) return "§e没有 TAOV 研发点";
        int take = Math.min(remain, have);
        if (!TaovFactionBridge.takeResearchPoints(player, take)) return "§c扣研发点失败";
        st.rpPts += take;
        data.setDirty();
        return "§a已向「" + def.name() + "」投入 " + take + " 研发点（" + st.rpPts + "/" + def.rpNeed() + "）";
    }

    public static void tick(MinecraftServer server) {
        if (server == null) return;
        WorldTechSavedData data = WorldTechSavedData.get(server);
        boolean dirty = false;
        long now = System.currentTimeMillis();
        var catalog=TechCatalog.merged(data);
        var phase=stages(data,catalog);
        boolean completed=false;
        for (TechCatalog.Node def : catalog.values()) {
            if (!unlocked(data,catalog,phase,def.id())) continue;
            WorldTechSavedData.NodeState st = data.node(def.id());
            if (st.complete) continue;
            if (!started(st)) {
                if (st.timePts != 0) {
                    st.timePts = 0;
                    dirty = true;
                }
            } else if (st.timePts < def.timeNeed()) {
                st.timePts = Math.min(def.timeNeed(), st.timePts + 1);
                dirty = true;
            }
            if (def.quest() != TechCatalog.QuestKind.NONE) {
                dirty |= ensureQuest(server, data, def, now);
            }
            if (isDone(def, st)) {
                st.complete = true;
                completed=true;
                dirty = true;
                broadcast(server, "§b全服科技完成：「" + def.name() + "」· 工厂已可生产");
            }
        }
        if (completed) {
            com.yourname.radaraddon.campaign.DispatchFront.researchCompleted(server.overworld());
            var next=stages(data,catalog);
            if(next.current>phase.current) broadcast(server,"§a全服研究进入阶段 "+next.title(next.current));
        }
        dirty |= pruneQuests(data, now);
        dirty |= tickLines(data);
        if (dirty) data.setDirty();
    }

    public static String deliver(ServerPlayer player) {
        if (player == null) return "§c无效玩家";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        for (WorldTechSavedData.QuestState q : data.quests) {
            if (q.done || q.kind != TechCatalog.QuestKind.CARGO) continue;
            if (q.expiresAtMs > 0 && System.currentTimeMillis() > q.expiresAtMs) continue;
            if (!TaovFactionBridge.isNearIsland(player, q.toIsland, CompanyOps.DELIVERY_RANGE)) continue;
            if (!CompanyOps.takeStock(player, q.itemId, Math.max(1, q.count), q.fromIsland)) {
                return "§e靠近「" + q.toName + "」但缺少 "
                        + CommodityIds.displayName(q.itemId) + "×" + q.count;
            }
            q.done = true;
            q.progress = q.count;
            creditQuest(data, q.nodeId, 80);
            data.setDirty();
            TechCatalog.Node def = TechCatalog.node(data, q.nodeId);
            String name = def == null ? q.nodeId : def.name();
            broadcast(player.server, "§a" + player.getGameProfile().getName()
                    + " 完成补给航线，推进「" + name + "」");
            return "§a货已核销，科技「" + name + "」任务槽+80";
        }
        return "§e附近没有可交付的科技货运（先投料让航线刷出来）";
    }

    public static void onAiDestroyed(ServerLevel sl, Object blackboard, Object destroyType, BlockPos pos) {
        if (sl == null || pos == null || blackboard == null) return;
        if (!TaovFactionBridge.available()) return;
        try {
            boolean friendly = (Boolean) blackboard.getClass().getField("isFriendly").get(blackboard);
            if (friendly) return;
            String type = String.valueOf(blackboard.getClass().getField("type").get(blackboard));
            if (type == null || !type.contains("ship")) return;
            String dtype = destroyType == null ? "" : String.valueOf(destroyType);
            if (!dtype.contains("NO_MASS")) return;
        } catch (Throwable t) {
            return;
        }
        WorldTechSavedData data = WorldTechSavedData.get(sl.getServer());
        boolean dirty = false;
        for (WorldTechSavedData.QuestState q : data.quests) {
            if (q.done || q.kind != TechCatalog.QuestKind.SINK) continue;
            BlockPos core = BlockPos.of(q.toIsland == 0 ? q.fromIsland : q.toIsland);
            if (core.distManhattan(pos) > (int) CompanyOps.SWEEP_RANGE) continue;
            q.progress++;
            if (q.progress >= Math.max(1, q.required)) {
                q.done = true;
                creditQuest(data, q.nodeId, 100);
            }
            dirty = true;
        }
        if (dirty) {
            data.setDirty();
            broadcast(sl.getServer(), "§b击沉已计入全服科技");
        }
    }

    public static String startLine(ServerPlayer player, String recipeId) {
        return startLine(player, recipeId, 1);
    }

    public static String startLine(ServerPlayer player, String recipeId, int qty) {
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Recipe rec = TechCatalog.recipe(data, recipeId);
        if (rec == null) return "§c没有这个配方";
        if (!recipeUnlocked(data, recipeId)) return "§e全服还没研究完对应科技";
        qty = Math.max(1, Math.min(TechCatalog.MAX_FACTORY_BATCH, qty));
        List<WorldTechSavedData.LineState> lines = data.linesOf(player.getUUID());
        WorldTechSavedData.LineState free = null;
        int capacity=com.yourname.radaraddon.industry.ParkData.lines(player.serverLevel(),player.getUUID());
        for (WorldTechSavedData.LineState line : lines.subList(0,Math.min(capacity,lines.size()))) {
            if (!line.busy && line.outputReady <= 0) {
                free = line;
                break;
            }
        }
        if (free == null) return capacity<TechCatalog.MAX_LINES ? "§e可用产线忙碌或有成品未取，扩建生产厂房可增加产线" : "§e三条产线都在忙或有成品未取";
        if (!takeRecipe(player, rec, qty)) return "§e材料不够（×" + qty + "）";
        free.recipeId = rec.id();
        free.batchQty = qty;
        int speedCost=capacity==1?2:1;
        free.ticksLeft = rec.seconds() * 20 * qty * speedCost;
        free.busy = true;
        data.setDirty();
        int sec = rec.seconds() * qty * speedCost;
        int items = rec.outputCount() * qty;
        return "§a产线开工：「" + rec.name() + "」×" + items + "  约 " + sec + " 秒";
    }

    public static String collect(ServerPlayer player) {
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        List<WorldTechSavedData.LineState> lines = data.linesOf(player.getUUID());
        int got = 0;
        for (WorldTechSavedData.LineState line : lines) {
            if (line.outputReady <= 0) continue;
            TechCatalog.Recipe rec = TechCatalog.recipe(data, line.recipeId);
            // These pre-upgrade orders have already consumed materials. Their products are
            // collectable once, but there is no recipe to start another batch.
            String output = rec == null ? TechCatalogSeed.retiredOrderOutput(line.recipeId) : rec.outputId();
            if (output == null) {
                line.outputReady = 0;
                line.batchQty = 0;
                continue;
            }
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(output));
            if (item == null) {
                line.outputReady = 0;
                line.batchQty = 0;
                continue;
            }
            int n = (rec == null ? 1 : rec.outputCount()) * line.outputReady;
            int max = Math.max(1, item.getMaxStackSize());
            int left = n;
            while (left > 0) {
                int k = Math.min(max, left);
                player.getInventory().placeItemBackInInventory(new ItemStack(item, k));
                left -= k;
            }
            got += n;
            line.outputReady = 0;
            line.batchQty = 0;
            line.recipeId = "";
        }
        data.setDirty();
        return got <= 0 ? "§e没有可取的成品" : "§a已取出成品 ×" + got;
    }

    public static String fundItems(ServerPlayer player, String nodeId) {
        if (player == null) return "§c无效玩家";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Node def = TechCatalog.node(data, nodeId);
        if (def == null) return "§c没有这条科技";
        if (!unlocked(data, nodeId)) return "§e全服阶段或前置科技尚未满足";
        WorldTechSavedData.NodeState st = data.node(nodeId);
        if (st.complete) return "§e已经研究完";
        int need = def.extraMatTotal();
        if (need <= 0) return "§e这条科技没有额外物品材料";
        int remain = Math.max(0, need - st.matPts);
        if (remain <= 0) return "§e物品材料已经投满";
        int took = takeMatching(player, def.extraMats(), remain);
        if (took <= 0) return "§e背包没有对应材料";
        st.matPts += took;
        data.setDirty();
        return "§a已向「" + def.name() + "」投入材料 " + took + " 件（" + st.matPts + "/" + need + "）";
    }

    public static String status(ServerPlayer player) {
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        var catalog=TechCatalog.merged(data);
        var phase=stages(data,catalog);
        StringBuilder sb = new StringBuilder("§b全服科技 "+phase.title(phase.current)+"  "+phase.summary(phase.current)+"\n");
        for (TechCatalog.Node def : catalog.values()) {
            WorldTechSavedData.NodeState st = data.nodes.get(def.id());
            boolean open = unlocked(data,catalog,phase,def.id());
            String mark = st != null && st.complete ? "§a完成"
                    : (!open ? "§8锁" : "§e推");
            int cheque = st == null ? 0 : st.chequePts;
            int rp = st == null ? 0 : st.rpPts;
            int time = st == null ? 0 : st.timePts;
            sb.append(mark).append(" §f").append(def.name())
                    .append(" §7券").append(cheque).append("/").append(def.chequeNeed())
                    .append(" 点").append(rp).append("/").append(def.rpNeed())
                    .append(" 时").append(TechCatalog.formatSec(time)).append("/")
                    .append(TechCatalog.formatSec(def.timeNeed()));
            if (def.questNeed() > 0) {
                int quest = st == null ? 0 : st.questPts;
                sb.append(" 任").append(quest).append("/").append(def.questNeed());
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    private static boolean started(WorldTechSavedData.NodeState st) {
        return st.chequePts > 0 || st.rpPts > 0 || st.matPts > 0;
    }

    private static boolean isDone(TechCatalog.Node def, WorldTechSavedData.NodeState st) {
        if (st.chequePts < def.chequeNeed()) return false;
        if (st.rpPts < def.rpNeed()) return false;
        if (st.timePts < def.timeNeed()) return false;
        if (st.matPts < def.extraMatTotal()) return false;
        return def.questNeed() <= 0 || st.questPts >= def.questNeed();
    }

    private static void creditQuest(WorldTechSavedData data, String nodeId, int pts) {
        WorldTechSavedData.NodeState st = data.node(nodeId);
        TechCatalog.Node def = TechCatalog.node(data, nodeId);
        if (def == null || st.complete) return;
        st.questPts = Math.min(Math.max(def.questNeed(), pts), st.questPts + pts);
    }

    private static boolean ensureQuest(MinecraftServer server, WorldTechSavedData data,
                                       TechCatalog.Node def, long now) {
        for (WorldTechSavedData.QuestState q : data.quests) {
            if (!q.done && def.id().equals(q.nodeId)
                    && (q.expiresAtMs <= 0 || q.expiresAtMs > now)) {
                return false;
            }
        }
        WorldTechSavedData.NodeState st = data.node(def.id());
        if (!started(st)) return false;
        ServerPlayer sample = null;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            sample = p;
            break;
        }
        if (sample == null) return false;
        WorldTechSavedData.QuestState q = new WorldTechSavedData.QuestState();
        q.nodeId = def.id();
        q.kind = def.quest();
        q.expiresAtMs = now + TechCatalog.QUEST_TTL_MS;
        if (def.quest() == TechCatalog.QuestKind.CARGO) {
            List<TaovFactionBridge.Contact> contacts =
                    TaovFactionBridge.listContacts(sample, TaovFactionBridge.CONTACT_RANGE);
            if (contacts.size() < 2) return false;
            Random rng = new Random(now ^ def.id().hashCode());
            TaovFactionBridge.Contact a = contacts.get(rng.nextInt(contacts.size()));
            TaovFactionBridge.Contact b = contacts.get(rng.nextInt(contacts.size()));
            if (a.islandKey() == b.islandKey()) return false;
            q.fromIsland = a.islandKey();
            q.toIsland = b.islandKey();
            q.itemId = TaovFactionBridge.pickCargoId(a);
            q.count = 1;
            q.fromName = a.name();
            q.toName = b.name();
        } else {
            List<TaovFactionBridge.Contact> contacts =
                    TaovFactionBridge.listContacts(sample, TaovFactionBridge.CONTACT_RANGE);
            if (contacts.isEmpty()) return false;
            TaovFactionBridge.Contact c = contacts.get(0);
            for (TaovFactionBridge.Contact x : contacts) {
                if (x.war()) {
                    c = x;
                    break;
                }
            }
            q.toIsland = c.islandKey();
            q.fromIsland = c.islandKey();
            q.toName = c.name();
            q.required = c.war() ? 3 : 2;
        }
        data.quests.add(q);
        broadcast(server, "§e科技任务：「" + def.name() + "」"
                + (q.kind == TechCatalog.QuestKind.CARGO
                ? (" 运货 " + q.fromName + " → " + q.toName)
                : (" 击沉「" + q.toName + "」附近敌舰")));
        return true;
    }

    private static boolean pruneQuests(WorldTechSavedData data, long now) {
        return data.quests.removeIf(q -> q.done || (q.expiresAtMs > 0 && now > q.expiresAtMs + 60_000));
    }

    private static boolean tickLines(WorldTechSavedData data) {
        boolean dirty = false;
        for (List<WorldTechSavedData.LineState> lines : data.lines.values()) {
            for (WorldTechSavedData.LineState line : lines) {
                if (!line.busy || line.ticksLeft <= 0) continue;
                line.ticksLeft = Math.max(0, line.ticksLeft - 20);
                if (line.ticksLeft <= 0) {
                    line.busy = false;
                    line.outputReady += Math.max(1, line.batchQty);
                    dirty = true;
                } else {
                    dirty = true;
                }
            }
        }
        return dirty;
    }

    private static int takeMatching(ServerPlayer player, List<TechCatalog.Cost> costs, int remain) {
        if (player == null || costs == null || remain <= 0) return 0;
        int took = 0;
        for (TechCatalog.Cost c : costs) {
            if (took >= remain) break;
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(c.itemId()));
            if (item == null) continue;
            int want = Math.min(remain - took, Math.max(1, c.count()));
            int have = player.getInventory().countItem(item);
            int n = Math.min(want, have);
            if (n <= 0) continue;
            int left = n;
            for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
                ItemStack st = player.getInventory().getItem(i);
                if (st.isEmpty() || st.getItem() != item) continue;
                int k = Math.min(left, st.getCount());
                st.shrink(k);
                left -= k;
            }
            took += n - left;
        }
        return took;
    }

    private static boolean takeRecipe(ServerPlayer player, TechCatalog.Recipe rec, int qty) {
        qty = Math.max(1, qty);
        // 同一物品可能在配方里出现多行：先合并再校验/扣除，否则逐行校验会放过总量不足
        Map<Item, Long> needs = new LinkedHashMap<>();
        for (TechCatalog.Cost c : rec.inputs()) {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(c.itemId()));
            if (item == null) return false;
            needs.merge(item, (long) Math.max(1, c.count()) * qty, Long::sum);
        }
        for (Map.Entry<Item, Long> e : needs.entrySet()) {
            if (player.getInventory().countItem(e.getKey()) < e.getValue()) return false;
        }
        for (Map.Entry<Item, Long> e : needs.entrySet()) {
            Item item = e.getKey();
            long left = e.getValue();
            for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
                ItemStack st = player.getInventory().getItem(i);
                if (st.isEmpty() || st.getItem() != item) continue;
                int n = (int) Math.min(left, st.getCount());
                st.shrink(n);
                left -= n;
            }
        }
        return true;
    }

    private static void broadcast(MinecraftServer server, String msg) {
        if (server == null) return;
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.displayClientMessage(c, false);
        }
    }
}
