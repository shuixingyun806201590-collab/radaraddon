package com.yourname.radaraddon.newspaper;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 读写 TAOV《大冒险日报》{@code worldStats.news}，并打开原版日报 GUI。
 * 不硬引用 taov 类。
 */
public final class TaovNewsBridge {

    public static final String ONE_SLOT = "screen.taov_core.one_slot";
    public static final String ITEM_ID = "taov_core:adventure_economy_daily";

    private TaovNewsBridge() {}

    public static boolean present() {
        try {
            return ModList.get() != null && ModList.get().isLoaded("taov_core");
        } catch (Throwable t) {
            return false;
        }
    }

    public static List<TaovDailyLine> readLines(MinecraftServer server) {
        List<TaovDailyLine> out = new ArrayList<>();
        Object world = worldData(server);
        if (world == null) return out;
        try {
            @SuppressWarnings("unchecked")
            List<Object> news = (List<Object>) world.getClass().getField("news").get(world);
            if (news == null) return out;
            Method toComponent = null;
            Method keyM = null;
            int idx = 0;
            for (Object e : news) {
                if (e == null) {
                    idx++;
                    continue;
                }
                if (keyM == null) {
                    keyM = e.getClass().getMethod("key");
                    toComponent = e.getClass().getMethod("toComponent");
                }
                TaovDailyLine line = new TaovDailyLine();
                line.key = String.valueOf(keyM.invoke(e));
                Object comp = toComponent.invoke(e);
                line.text = comp instanceof Component c ? c.getString() : String.valueOf(comp);
                line.custom = ONE_SLOT.equals(line.key) || (line.key != null && line.key.endsWith("one_slot"));
                line.origin = idx;
                if (line.text == null) line.text = "";
                if (line.text.length() > NewsPaperCatalog.MAX_DAILY_LINE) {
                    line.text = line.text.substring(0, NewsPaperCatalog.MAX_DAILY_LINE);
                }
                out.add(line);
                idx++;
                if (out.size() >= NewsPaperCatalog.MAX_DAILY_NEWS) break;
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static String writeLines(MinecraftServer server, List<TaovDailyLine> lines) {
        if (server == null) return "§c无服务器";
        if (!present()) return "§c未安装 taov_core";
        try {
            ServerLevel overworld = server.overworld();
            Class<?> storageCl = Class.forName("com.verr1.taov.foundation.data.TaovWorldStatsStorage");
            Object storage = storageCl.getMethod("get", ServerLevel.class).invoke(null, overworld);
            Object world = storageCl.getMethod("getOrCreate", long.class).invoke(storage, 0L);
            Class<?> entryCl = Class.forName("com.verr1.taov.items.economy_daily.NewsEntry");
            Method customAd = null;
            for (Method m : entryCl.getMethods()) {
                if ("customAd".equals(m.getName()) && m.getParameterCount() == 1) {
                    customAd = m;
                    break;
                }
            }
            if (customAd == null) return "§c找不到 NewsEntry.customAd";
            java.lang.reflect.Field newsF = world.getClass().getField("news");
            @SuppressWarnings("unchecked")
            List<Object> current = (List<Object>) newsF.get(world);
            List<Object> original = new ArrayList<>();
            if (current != null) original.addAll(current);
            List<Object> next = new ArrayList<>();
            int n = 0;
            if (lines != null) {
                for (TaovDailyLine line : lines) {
                    if (line == null) continue;
                    String text = line.text == null ? "" : line.text.trim();
                    if (text.isEmpty()) continue;
                    if (text.length() > NewsPaperCatalog.MAX_DAILY_LINE) {
                        text = text.substring(0, NewsPaperCatalog.MAX_DAILY_LINE);
                    }
                    Object kept = keepOriginal(original, line, text);
                    if (kept != null) {
                        next.add(kept);
                    } else {
                        next.add(customAd.invoke(null, text));
                    }
                    n++;
                    if (n >= NewsPaperCatalog.MAX_DAILY_NEWS) break;
                }
            }
            newsF.set(world, next);
            Method put = null;
            for (Method m : storageCl.getMethods()) {
                if ("put".equals(m.getName()) && m.getParameterCount() == 2
                        && m.getParameterTypes()[0] == long.class) {
                    put = m;
                    break;
                }
            }
            if (put != null) {
                put.invoke(storage, 0L, world);
            } else if (storage instanceof net.minecraft.world.level.saveddata.SavedData saved) {
                saved.setDirty();
            }
            return "§a已写入大冒险日报 " + n + " 条（世界事件仍会往头版插新新闻）";
        } catch (Throwable t) {
            Throwable c = t;
            if (t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null) {
                c = ite.getCause();
            }
            String msg = c.getMessage();
            return "§c写入失败：" + c.getClass().getSimpleName()
                    + (msg == null || msg.isBlank() ? "" : " " + msg);
        }
    }

    private static Object keepOriginal(List<Object> original, TaovDailyLine line, String text) {
        if (line == null || line.custom) return null;
        if (line.origin < 0 || line.origin >= original.size()) return null;
        Object orig = original.get(line.origin);
        if (orig == null) return null;
        try {
            Method toComponent = orig.getClass().getMethod("toComponent");
            Object comp = toComponent.invoke(orig);
            String shown = comp instanceof Component c ? c.getString() : String.valueOf(comp);
            if (shown != null && shown.trim().equals(text)) return orig;
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static JsonObject editorPayload(MinecraftServer server) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", "news");
        o.addProperty("taov", true);
        NewsPaperSavedData data = NewsPaperSavedData.get(server);
        o.addProperty("figure", data.figure == null ? "" : data.figure);
        o.addProperty("customImage", data.heroPng != null && data.heroPng.length > 8);
        JsonArray arr = new JsonArray();
        for (TaovDailyLine line : readLines(server)) arr.add(line.toJson());
        o.add("lines", arr);
        fillStats(o, server);
        return o;
    }

    public static String openVanillaDaily(ServerPlayer player) {
        if (player == null) return "§c无玩家";
        if (!present()) return "§c未安装 taov_core，没有大冒险日报";
        try {
            ServerLevel level = player.serverLevel();
            Class<?> teamUtils = Class.forName("com.verr1.taov.util.TaovTeamUtils");
            String key = String.valueOf(teamUtils.getMethod("getPlayerDataKey", ServerPlayer.class).invoke(null, player));
            Object playerData = storageGetOrCreate("com.verr1.taov.foundation.data.TaovPlayerStatsStorage", level, key);
            Object worldData = storageGetOrCreateLong("com.verr1.taov.foundation.data.TaovWorldStatsStorage", level, 0L);
            Object missions = storageGetOrCreate("com.verr1.taov.foundation.data.TaovMissionStorage", level, key);
            Object teamStats = storageGetOrCreate("com.verr1.taov.foundation.data.TaovTeamStatisticsStorage", level, key);
            Class<?> net = Class.forName("com.verr1.taov.network.TaovNetworks");
            Method open = null;
            for (Method m : net.getMethods()) {
                if (!"openEconomyDailyTo".equals(m.getName())) continue;
                if (m.getParameterCount() == 5 || m.getParameterCount() == 6) {
                    open = m;
                    if (m.getParameterCount() == 5) break;
                }
            }
            if (open == null) return "§c找不到 openEconomyDailyTo";
            if (open.getParameterCount() == 5) {
                open.invoke(null, player, missions, playerData, worldData, teamStats);
            } else {
                open.invoke(null, player, missions, playerData, worldData, List.of(), teamStats);
            }
            return "";
        } catch (Throwable t) {
            return "§c打不开大冒险日报：" + t.getClass().getSimpleName();
        }
    }

    private static Object storageGetOrCreate(String className, ServerLevel level, String key) throws Exception {
        Class<?> cl = Class.forName(className);
        Object st = cl.getMethod("get", ServerLevel.class).invoke(null, level);
        return cl.getMethod("getOrCreate", String.class).invoke(st, key);
    }

    private static Object storageGetOrCreateLong(String className, ServerLevel level, long id) throws Exception {
        Class<?> cl = Class.forName(className);
        Object st = cl.getMethod("get", ServerLevel.class).invoke(null, level);
        return cl.getMethod("getOrCreate", long.class).invoke(st, id);
    }

    public static Object worldData(MinecraftServer server) {
        if (server == null || !present()) return null;
        try {
            ServerLevel overworld = server.overworld();
            Class<?> storageCl = Class.forName("com.verr1.taov.foundation.data.TaovWorldStatsStorage");
            Object storage = storageCl.getMethod("get", ServerLevel.class).invoke(null, overworld);
            return storageCl.getMethod("getOrCreate", long.class).invoke(storage, 0L);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void fillStats(JsonObject o, MinecraftServer server) {
        Object world = worldData(server);
        if (world == null) return;
        try {
            o.addProperty("days", world.getClass().getField("days").getInt(world));
            Object status = world.getClass().getField("currentWorldStatus").get(world);
            String eventKey = "";
            if (status != null) {
                try {
                    eventKey = String.valueOf(status.getClass().getMethod("getEventKey").invoke(status));
                } catch (Throwable t) {
                    eventKey = String.valueOf(status).toLowerCase();
                }
            }
            o.addProperty("eventKey", eventKey == null ? "" : eventKey);
            Object props = world.getClass().getField("worldPeriodicalProperties").get(world);
            if (props != null) {
                o.addProperty("tension", fmt(fieldD(props, "worldTension")));
                o.addProperty("abundance", fmt(fieldD(props, "abundance")));
                o.addProperty("trade", fmt(fieldD(props, "tradeProsperity")));
            }
        } catch (Throwable ignored) {
        }
    }

    private static double fieldD(Object o, String name) {
        try {
            return o.getClass().getField(name).getDouble(o);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static String fmt(double v) {
        return String.format("%.2f", v);
    }
}
