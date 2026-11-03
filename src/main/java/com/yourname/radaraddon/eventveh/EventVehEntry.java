package com.yourname.radaraddon.eventveh;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PL-010 活动库条目元数据（蓝图本体是 VMod .vschem 字节，存服务器文件 {@code <world>/radaraddon/event_vehicles/<id>.vschem}）。
 * 顶层类。
 */
public final class EventVehEntry {

    public UUID id;
    public String name = "";
    /** VMod 蓝图里的船数（主船 + 相连的船）。 */
    public int ships;
    /** VMod 半尺寸（放置中心到边）。 */
    public double hx, hy, hz;
    /** 采集时船 +X 轴方向角与 OP 视线方向角（召唤朝向用，见 EventVehRules.spawnYaw）。 */
    public double shipYaw, opYaw;
    public String createdBy = "";
    public long createdAt;
    /** 绑定玩家名（小写，≤16 个）。 */
    public final List<String> bound = new ArrayList<>();

    public boolean isBound(String playerLower) {
        return playerLower != null && bound.contains(playerLower);
    }

    public int sizeX() { return (int) Math.ceil(hx * 2.0); }
    public int sizeY() { return (int) Math.ceil(hy * 2.0); }
    public int sizeZ() { return (int) Math.ceil(hz * 2.0); }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putString("Name", name == null ? "" : name);
        t.putInt("Ships", ships);
        t.putDouble("HX", hx);
        t.putDouble("HY", hy);
        t.putDouble("HZ", hz);
        t.putDouble("ShipYaw", shipYaw);
        t.putDouble("OpYaw", opYaw);
        t.putString("By", createdBy == null ? "" : createdBy);
        t.putLong("At", createdAt);
        ListTag l = new ListTag();
        for (String s : bound) l.add(StringTag.valueOf(s));
        t.put("Bound", l);
        return t;
    }

    public static EventVehEntry load(CompoundTag t) {
        if (t == null || !t.hasUUID("Id")) return null;
        EventVehEntry e = new EventVehEntry();
        e.id = t.getUUID("Id");
        String n = EventVehRules.sanitizeName(t.getString("Name"));
        e.name = n == null ? "?" : n;
        e.ships = Math.max(0, t.getInt("Ships"));
        e.hx = finite(t.getDouble("HX"));
        e.hy = finite(t.getDouble("HY"));
        e.hz = finite(t.getDouble("HZ"));
        e.shipYaw = finite(t.getDouble("ShipYaw"));
        e.opYaw = finite(t.getDouble("OpYaw"));
        e.createdBy = t.getString("By");
        e.createdAt = t.getLong("At");
        ListTag l = t.getList("Bound", Tag.TAG_STRING);
        for (int i = 0; i < l.size() && e.bound.size() < EventVehRules.MAX_BINDS; i++) {
            String p = EventVehRules.normPlayer(l.getString(i));
            if (p != null && !e.bound.contains(p)) e.bound.add(p);
        }
        return e;
    }

    private static double finite(double v) {
        return Double.isFinite(v) ? Math.abs(v) > 1e7 ? 0.0 : v : 0.0;
    }
}
