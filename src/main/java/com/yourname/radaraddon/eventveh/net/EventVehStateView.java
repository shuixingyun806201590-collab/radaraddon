package com.yourname.radaraddon.eventveh.net;

import com.yourname.radaraddon.eventveh.EventVehRules;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PL-010 S2C 状态快照（radaraddon:event 协议 1）。每个玩家各自一份：非 OP 只收自己绑定的条目、不收绑定名单。
 * flags≤0x3F、冷却 0–600、超距 32–4096；所有列表/字符串有上限，解码越界抛异常（Forge 断开该包）。顶层类。
 */
public final class EventVehStateView {

    public static final int ZONE_TEXT = 64;
    public static final int HINT_TEXT = 96;

    /** 收到后打开界面：0 不开，1 管理界面（vsphys 活动页），2 玩家召唤面板。 */
    public int open;
    public boolean isOp;
    public boolean canUse;
    public boolean enabled, nonOpAllowed, captureMode;
    public int cooldownSec;
    public int leashBlocks = EventVehRules.LEASH_DEFAULT;
    /** 蓝图后端（VMod）不可用原因；空 = 可用。 */
    public String backend = "";
    public final String[] zoneText = {"", ""};
    public final boolean[] zoneSet = {false, false};
    public long anchorShipId;
    public String anchorText = "";
    public final List<EventVehEntryView> entries = new ArrayList<>();
    public long cooldownLeftMs;
    public long liveShipId;
    public UUID liveEntry = new UUID(0, 0);
    public boolean inZone;
    public String hint = "";

    public void write(FriendlyByteBuf buf) {
        buf.writeByte(open);
        int flags = (isOp ? 1 : 0) | (canUse ? 2 : 0) | (enabled ? 4 : 0) | (nonOpAllowed ? 8 : 0)
                | (captureMode ? 16 : 0) | (inZone ? 32 : 0);
        buf.writeVarInt(flags);
        buf.writeVarInt(EventVehRules.clampCooldown(cooldownSec));
        buf.writeVarInt(EventVehRules.clampLeash(leashBlocks));
        buf.writeUtf(EventVehEntryView.clip(backend, ZONE_TEXT), ZONE_TEXT);
        for (int i = 0; i < EventVehRules.FIXED_ZONES; i++) {
            buf.writeBoolean(zoneSet[i]);
            buf.writeUtf(EventVehEntryView.clip(zoneText[i], ZONE_TEXT), ZONE_TEXT);
        }
        buf.writeLong(anchorShipId);
        buf.writeUtf(EventVehEntryView.clip(anchorText, ZONE_TEXT), ZONE_TEXT);
        int n = Math.min(entries.size(), EventVehRules.MAX_ENTRIES);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) entries.get(i).write(buf);
        buf.writeVarLong(Math.max(0L, cooldownLeftMs));
        buf.writeLong(liveShipId);
        buf.writeUUID(liveEntry == null ? new UUID(0, 0) : liveEntry);
        buf.writeUtf(EventVehEntryView.clip(hint, HINT_TEXT), HINT_TEXT);
    }

    public static EventVehStateView read(FriendlyByteBuf buf) {
        EventVehStateView s = new EventVehStateView();
        s.open = buf.readByte();
        if (s.open < 0 || s.open > 2) throw new IllegalArgumentException("event: open " + s.open);
        int flags = buf.readVarInt();
        if ((flags & ~0x3F) != 0) throw new IllegalArgumentException("event: flags " + flags);
        s.isOp = (flags & 1) != 0;
        s.canUse = (flags & 2) != 0;
        s.enabled = (flags & 4) != 0;
        s.nonOpAllowed = (flags & 8) != 0;
        s.captureMode = (flags & 16) != 0;
        s.inZone = (flags & 32) != 0;
        int cd = buf.readVarInt();
        if (cd < EventVehRules.COOLDOWN_MIN || cd > EventVehRules.COOLDOWN_MAX) {
            throw new IllegalArgumentException("event: cooldown " + cd);
        }
        s.cooldownSec = cd;
        int leash = buf.readVarInt();
        if (leash < EventVehRules.LEASH_MIN || leash > EventVehRules.LEASH_MAX) {
            throw new IllegalArgumentException("event: leash " + leash);
        }
        s.leashBlocks = leash;
        s.backend = buf.readUtf(ZONE_TEXT);
        for (int i = 0; i < EventVehRules.FIXED_ZONES; i++) {
            s.zoneSet[i] = buf.readBoolean();
            s.zoneText[i] = buf.readUtf(ZONE_TEXT);
        }
        s.anchorShipId = buf.readLong();
        s.anchorText = buf.readUtf(ZONE_TEXT);
        int n = buf.readVarInt();
        if (n < 0 || n > EventVehRules.MAX_ENTRIES) throw new IllegalArgumentException("event: entries " + n);
        for (int i = 0; i < n; i++) s.entries.add(EventVehEntryView.read(buf));
        long left = buf.readVarLong();
        if (left < 0L) throw new IllegalArgumentException("event: cooldown left " + left);
        s.cooldownLeftMs = left;
        s.liveShipId = buf.readLong();
        s.liveEntry = buf.readUUID();
        s.hint = buf.readUtf(HINT_TEXT);
        return s;
    }
}
