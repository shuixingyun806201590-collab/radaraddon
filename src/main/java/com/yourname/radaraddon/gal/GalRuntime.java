package com.yourname.radaraddon.gal;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GAL 运行时：会话、旗标、条件、进节点/选项指令（含 MC 命令）。
 * 剧本仅 OP 可保存；播放时以权限 2 代玩家执行，@s 指向该玩家。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GalRuntime {

    public static final String CLOSE = "*close*";
    public static final int MAX_CMDS = 8;
    public static final int MAX_CMD_LEN = 240;

    private static final String NBT = "RadarAddonGal";
    private static final Set<String> BANNED = Set.of(
            "stop", "kick", "ban", "ban-ip", "pardon", "pardon-ip",
            "op", "deop", "whitelist", "save-off", "save-on", "publish",
            "debug", "jfr", "reload", "setidletimeout", "banlist"
    );

    private static final ConcurrentHashMap<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    public static final class Session {
        public String scriptId = "";
        public String nodeId = "";
        public long lastStepTick;
        public int jumps;
    }

    private GalRuntime() {}

    public static Session sessionOf(ServerPlayer player) {
        return player == null ? null : SESSIONS.get(player.getUUID());
    }

    public static Session begin(ServerPlayer player, String scriptId, String nodeId) {
        Session s = new Session();
        s.scriptId = scriptId == null ? "" : scriptId;
        s.nodeId = nodeId == null ? "" : nodeId;
        s.lastStepTick = player.server.getTickCount();
        SESSIONS.put(player.getUUID(), s);
        return s;
    }

    public static void end(ServerPlayer player) {
        if (player != null) SESSIONS.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) end(sp);
    }

    public static String sanitizeFlag(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (!s.matches("[a-z][a-z0-9_]{0,23}")) return "";
        return s;
    }

    public static CompoundTag galTag(ServerPlayer player) {
        CompoundTag root = player.getPersistentData();
        CompoundTag gal = root.getCompound(NBT);
        root.put(NBT, gal);
        return gal;
    }

    public static CompoundTag flagTag(ServerPlayer player) {
        CompoundTag gal = galTag(player);
        CompoundTag flags = gal.getCompound("flags");
        gal.put("flags", flags);
        return flags;
    }

    public static Set<String> flagsOf(ServerPlayer player) {
        Set<String> out = new LinkedHashSet<>();
        CompoundTag flags = flagTag(player);
        for (String k : flags.getAllKeys()) {
            if (flags.getBoolean(k)) out.add(k);
        }
        return out;
    }

    public static void setFlag(ServerPlayer player, String name, boolean on) {
        String id = sanitizeFlag(name);
        if (id.isEmpty()) return;
        CompoundTag flags = flagTag(player);
        if (on) flags.putBoolean(id, true);
        else flags.remove(id);
    }

    public static boolean hasFlag(ServerPlayer player, String name) {
        String id = sanitizeFlag(name);
        return !id.isEmpty() && flagTag(player).getBoolean(id);
    }

    public static List<String> splitCmds(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        StringBuilder cur = new StringBuilder();
        boolean quote = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '"') quote = !quote;
            if (!quote && (c == ';' || c == '\n' || c == '\r')) {
                pushCmd(out, cur);
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        pushCmd(out, cur);
        return out;
    }

    private static void pushCmd(List<String> out, StringBuilder cur) {
        String s = cur.toString().trim();
        if (s.isEmpty() || out.size() >= MAX_CMDS) return;
        if (s.length() > MAX_CMD_LEN) s = s.substring(0, MAX_CMD_LEN);
        out.add(s);
    }

    /** 客户端预测旗标（不执行 /give）。 */
    public static void applyFlagCmds(String raw, Set<String> flags) {
        if (flags == null) return;
        for (String line : splitCmds(raw)) {
            String s = stripSlash(line).toLowerCase(Locale.ROOT);
            if (s.startsWith("flag set ")) {
                String id = sanitizeFlag(s.substring(9));
                if (!id.isEmpty()) flags.add(id);
            } else if (s.startsWith("flag clear ")) {
                String id = sanitizeFlag(s.substring(11));
                if (!id.isEmpty()) flags.remove(id);
            }
        }
    }

    /**
     * 执行指令串。返回 {@link #CLOSE}、另一剧本 id、或 null。
     */
    public static String execute(ServerPlayer player, String raw) {
        if (player == null) return null;
        String jump = null;
        for (String line : splitCmds(raw)) {
            String r = execOne(player, line);
            if (CLOSE.equals(r)) return CLOSE;
            if (r != null && !r.isEmpty()) jump = r;
        }
        return jump;
    }

    private static String execOne(ServerPlayer player, String line) {
        String s = stripSlash(line);
        if (s.isEmpty()) return null;
        String low = s.toLowerCase(Locale.ROOT);
        String head = headToken(low);
        if (BANNED.contains(head)) return null;

        if (low.equals("close")) return CLOSE;
        if (low.startsWith("flag set ")) {
            setFlag(player, s.substring(9).trim(), true);
            return null;
        }
        if (low.startsWith("flag clear ")) {
            setFlag(player, s.substring(11).trim(), false);
            return null;
        }
        if (low.startsWith("play ")) {
            return GalOps.sanitizeId(s.substring(5).trim());
        }
        if (low.startsWith("take ")) {
            takeItems(player, s.substring(5).trim());
            return null;
        }
        if (low.startsWith("give ") && !low.contains("@")) {
            s = "give @s " + s.substring(5).trim();
        }
        try {
            CommandSourceStack src = player.createCommandSourceStack()
                    .withPermission(2)
                    .withSuppressedOutput();
            player.server.getCommands().performPrefixedCommand(src, s);
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String stripSlash(String line) {
        String s = line == null ? "" : line.trim();
        if (s.startsWith("/")) s = s.substring(1).trim();
        return s;
    }

    private static String headToken(String low) {
        int sp = low.indexOf(' ');
        String h = sp < 0 ? low : low.substring(0, sp);
        if (h.startsWith("minecraft:")) h = h.substring(10);
        return h;
    }

    private static void takeItems(ServerPlayer player, String spec) {
        String[] p = spec.split("\\s+");
        if (p.length == 0) return;
        ResourceLocation rl = ResourceLocation.tryParse(p[0]);
        if (rl == null) return;
        Item item = ForgeRegistries.ITEMS.getValue(rl);
        if (item == null) return;
        int need = 1;
        if (p.length > 1) {
            try {
                need = Math.max(1, Math.min(64, Integer.parseInt(p[1])));
            } catch (Exception ignored) {
            }
        }
        int left = need;
        for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (st.isEmpty() || st.getItem() != item) continue;
            int take = Math.min(left, st.getCount());
            st.shrink(take);
            left -= take;
        }
        player.containerMenu.broadcastChanges();
    }

    public static boolean matches(Player player, Set<String> flags, String cond) {
        return matches(player, flags, cond, "");
    }

    public static boolean matches(Player player, Set<String> flags, String cond, String salt) {
        if (cond == null || cond.isBlank()) return true;
        if (player == null) return false;
        String[] parts = cond.split("[&+]");
        for (String raw : parts) {
            if (!matchAtom(player, flags, raw.trim(), salt)) return false;
        }
        return true;
    }

    private static boolean matchAtom(Player player, Set<String> flags, String atom, String salt) {
        if (atom.isEmpty()) return true;
        boolean not = atom.startsWith("!") || atom.startsWith("not ");
        String a = not ? atom.replaceFirst("^!\\s*", "").replaceFirst("(?i)^not\\s+", "").trim() : atom;
        String low = a.toLowerCase(Locale.ROOT);
        boolean ok;
        if (low.equals("op")) {
            ok = player.hasPermissions(2);
        } else if (low.startsWith("flag ")) {
            String id = sanitizeFlag(a.substring(5));
            ok = !id.isEmpty() && flags != null && flags.contains(id);
        } else if (low.startsWith("tag ")) {
            String tag = a.substring(4).trim();
            ok = !tag.isEmpty() && player.getTags().contains(tag);
        } else if (low.startsWith("item ")) {
            ok = hasItem(player, a.substring(5).trim());
        } else if (low.startsWith("chance ")) {
            ok = chance(player, a.substring(7).trim(), salt);
        } else if (low.startsWith("score ")) {
            ok = score(player, a.substring(6).trim());
        } else {
            ok = false;
        }
        return not ? !ok : ok;
    }

    private static boolean hasItem(Player player, String spec) {
        String[] p = spec.split("\\s+");
        if (p.length == 0) return false;
        ResourceLocation rl = ResourceLocation.tryParse(p[0]);
        if (rl == null) return false;
        Item item = ForgeRegistries.ITEMS.getValue(rl);
        if (item == null) return false;
        int need = 1;
        if (p.length > 1) {
            try {
                need = Math.max(1, Integer.parseInt(p[1]));
            } catch (Exception ignored) {
            }
        }
        int n = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && st.getItem() == item) n += st.getCount();
            if (n >= need) return true;
        }
        return false;
    }

    private static boolean chance(Player player, String spec, String salt) {
        int pct;
        try {
            pct = Math.max(0, Math.min(100, Integer.parseInt(spec.trim())));
        } catch (Exception e) {
            return true;
        }
        int h = player.getUUID().hashCode() * 31
                + spec.hashCode() * 17
                + (salt == null ? 0 : salt.hashCode());
        return (h & 0x7fffffff) % 100 < pct;
    }

    private static boolean score(Player player, String spec) {
        // obj >= 5
        String[] p = spec.trim().split("\\s+");
        if (p.length < 3) return false;
        Scoreboard sb = player.getScoreboard();
        Objective obj = sb.getObjective(p[0]);
        if (obj == null) return false;
        int val = sb.getOrCreatePlayerScore(player.getScoreboardName(), obj).getScore();
        int rhs;
        try {
            rhs = Integer.parseInt(p[2]);
        } catch (Exception e) {
            return false;
        }
        return switch (p[1]) {
            case ">=" -> val >= rhs;
            case "<=" -> val <= rhs;
            case ">" -> val > rhs;
            case "<" -> val < rhs;
            case "=", "==" -> val == rhs;
            default -> false;
        };
    }

    public static boolean rateOk(Session session, int tick) {
        if (session == null) return false;
        if (tick - session.lastStepTick < 2) return false;
        session.lastStepTick = tick;
        return true;
    }
}
