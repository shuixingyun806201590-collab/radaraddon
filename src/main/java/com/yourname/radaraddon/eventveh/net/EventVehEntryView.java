package com.yourname.radaraddon.eventveh.net;

import com.yourname.radaraddon.eventveh.EventVehRules;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PL-010 状态包里的一行库条目（只有元数据，不含蓝图）。顶层类。
 */
public final class EventVehEntryView {

    public static final int MAX_SIZE = 1 << 20;

    public UUID id = new UUID(0, 0);
    public String name = "";
    /** VMod 蓝图船数。 */
    public int ships;
    public int sizeX, sizeY, sizeZ;
    /** 绑定给当前查看者。 */
    public boolean mine;
    /** 查看者当前在场的就是这辆。 */
    public boolean live;
    /** 绑定名单：只发给 OP，其他人为空。 */
    public final List<String> bound = new ArrayList<>();

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeUtf(clip(name, EventVehRules.MAX_NAME), EventVehRules.MAX_NAME);
        buf.writeVarInt(clampSize(ships));
        buf.writeVarInt(clampSize(sizeX));
        buf.writeVarInt(clampSize(sizeY));
        buf.writeVarInt(clampSize(sizeZ));
        buf.writeBoolean(mine);
        buf.writeBoolean(live);
        int n = Math.min(bound.size(), EventVehRules.MAX_BINDS);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            buf.writeUtf(clip(bound.get(i), EventVehRules.MAX_PLAYER_NAME), EventVehRules.MAX_PLAYER_NAME);
        }
    }

    public static EventVehEntryView read(FriendlyByteBuf buf) {
        EventVehEntryView v = new EventVehEntryView();
        v.id = buf.readUUID();
        v.name = buf.readUtf(EventVehRules.MAX_NAME);
        v.ships = checkSize(buf.readVarInt());
        v.sizeX = checkSize(buf.readVarInt());
        v.sizeY = checkSize(buf.readVarInt());
        v.sizeZ = checkSize(buf.readVarInt());
        v.mine = buf.readBoolean();
        v.live = buf.readBoolean();
        int n = buf.readVarInt();
        if (n < 0 || n > EventVehRules.MAX_BINDS) throw new IllegalArgumentException("event: bound count " + n);
        for (int i = 0; i < n; i++) v.bound.add(buf.readUtf(EventVehRules.MAX_PLAYER_NAME));
        return v;
    }

    static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static int clampSize(int v) {
        return Math.max(0, Math.min(MAX_SIZE, v));
    }

    private static int checkSize(int v) {
        if (v < 0 || v > MAX_SIZE) throw new IllegalArgumentException("event: size " + v);
        return v;
    }
}
