package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 本机已发射、尚未爆炸的 MITL 弹药花名册。
 * 出膛包 / 本地实体 / 爆炸包共同维护；切弹只改选中项。
 */
public final class MitlFlightRoster {

    private static final int MAX_SLOTS = 12;
    private static final long MAX_AGE_MS = 4L * 60L * 1000L;
    private static final Minecraft mc = Minecraft.getInstance();

    private static final List<MitlFlightSlot> SLOTS = new ArrayList<>();
    private static int selected = -1;

    private MitlFlightRoster() {}

    public static void reset() {
        SLOTS.clear();
        selected = -1;
    }

    public static int size() {
        return SLOTS.size();
    }

    public static int selectedIndex() {
        return selected;
    }

    @Nullable
    public static MitlFlightSlot selectedSlot() {
        if (selected < 0 || selected >= SLOTS.size()) return null;
        return SLOTS.get(selected);
    }

    public static void noteSpawn(int entityId, UUID uuid, @Nullable String label) {
        noteSpawn(entityId, uuid, label, true);
    }

    public static void noteSpawn(int entityId, UUID uuid, @Nullable String label, boolean selectNow) {
        if (uuid == null || entityId < 0) return;
        long now = System.currentTimeMillis();
        for (int i = 0; i < SLOTS.size(); i++) {
            MitlFlightSlot s = SLOTS.get(i);
            if (uuid.equals(s.uuid)) {
                s.entityId = entityId;
                if (label != null && !label.isEmpty()) s.label = label;
                if (selectNow && !MissileChaseCamController.isActive()) selected = i;
                return;
            }
        }
        while (SLOTS.size() >= MAX_SLOTS) {
            SLOTS.remove(0);
            if (selected > 0) selected--;
        }
        SLOTS.add(new MitlFlightSlot(entityId, uuid, label, now));
        if (selected < 0) selected = SLOTS.size() - 1;
        else if (selectNow && !MissileChaseCamController.isActive()) selected = SLOTS.size() - 1;
    }

    public static void noteGone(@Nullable UUID uuid) {
        if (uuid == null) return;
        int gone = -1;
        for (int i = 0; i < SLOTS.size(); i++) {
            if (uuid.equals(SLOTS.get(i).uuid)) {
                gone = i;
                break;
            }
        }
        if (gone < 0) return;
        SLOTS.remove(gone);
        if (SLOTS.isEmpty()) {
            selected = -1;
            return;
        }
        if (selected > gone) selected--;
        else if (selected == gone) selected = Math.min(gone, SLOTS.size() - 1);
        if (selected < 0) selected = 0;
    }

    public static void selectUuid(@Nullable UUID uuid) {
        if (uuid == null) return;
        for (int i = 0; i < SLOTS.size(); i++) {
            if (uuid.equals(SLOTS.get(i).uuid)) {
                selected = i;
                return;
            }
        }
    }

    public static void selectIndex(int index) {
        if (index < 0 || index >= SLOTS.size()) return;
        selected = index;
    }

    @Nullable
    public static MitlFlightSlot slotAt(int index) {
        if (index < 0 || index >= SLOTS.size()) return null;
        return SLOTS.get(index);
    }

    /**
     * @param dir +1 下一枚，-1 上一枚
     * @param skip 当前正在看的 uuid（切到别的）
     */
    @Nullable
    public static MitlFlightSlot cycle(int dir, @Nullable UUID skip) {
        prune();
        if (SLOTS.isEmpty()) return null;
        if (dir == 0) dir = 1;
        int n = SLOTS.size();
        int start = selected;
        if (start < 0) start = dir > 0 ? -1 : 0;
        for (int k = 0; k < n; k++) {
            start = Math.floorMod(start + (dir > 0 ? 1 : -1), n);
            MitlFlightSlot s = SLOTS.get(start);
            if (skip != null && skip.equals(s.uuid) && n > 1) continue;
            selected = start;
            return s;
        }
        selected = Math.floorMod(start, n);
        return SLOTS.get(selected);
    }

    public static void prune() {
        if (mc.level == null) {
            SLOTS.clear();
            selected = -1;
            return;
        }
        long now = System.currentTimeMillis();
        UUID selectedId=selectedSlot()==null?null:selectedSlot().uuid;
        for (int i = SLOTS.size() - 1; i >= 0; i--) {
            MitlFlightSlot s = SLOTS.get(i);
            if (now - s.bornMs > MAX_AGE_MS) {
                SLOTS.remove(i);
                continue;
            }
            Entity e = findLive(s);
            if (e == null && MitlRosterRules.vanishedNearby(s, mc.player != null,
                    mc.player == null ? 0 : mc.player.getX(), mc.player == null ? 0 : mc.player.getY(),
                    mc.player == null ? 0 : mc.player.getZ(), now)) {
                // It was in client range and disappeared while still close: it exploded, not flew away.
                SLOTS.remove(i);
                continue;
            }
            if (e != null) {
                s.entityId = e.getId();
                s.seenMs = now;
                s.seenX = e.getX(); s.seenY = e.getY(); s.seenZ = e.getZ();
                String lab = MissileChaseCamController.munitionLabel(e);
                if (lab != null && !lab.isEmpty()) s.label = lab;
                if (!e.isAlive() || e.isRemoved()) {
                    SLOTS.remove(i);
                }
            }
        }
        if (selected >= SLOTS.size()) selected = SLOTS.size() - 1;
        if (SLOTS.isEmpty()) selected = -1;
        else if (selected < 0) selected = SLOTS.size() - 1;
        selectUuid(selectedId);
    }

    /** 把本机附近、属于自己的在途弹补进花名册（FCR / 炮射等没有吊舱出膛包的）。 */
    public static void harvestLocal() {
        if (mc.level == null || mc.player == null) return;
        AABB box = mc.player.getBoundingBox().inflate(384.0);
        for (Entity e : mc.level.getEntities(mc.player, box, MissileChaseCamController::isChaseable)) {
            if (!ownedByLocal(e)) continue;
            noteSpawn(e.getId(), e.getUUID(), MissileChaseCamController.munitionLabel(e), false);
        }
    }

    public static boolean ownedByLocal(Entity e) {
        if (e == null || mc.player == null) return false;
        if (e instanceof Projectile p) {
            Entity o = p.getOwner();
            return o != null && o.getUUID().equals(mc.player.getUUID());
        }
        return false;
    }

    @Nullable
    public static Entity findLive(MitlFlightSlot slot) {
        if (slot == null || mc.level == null) return null;
        if (slot.entityId >= 0) {
            Entity byId = mc.level.getEntity(slot.entityId);
            if (byId != null && slot.uuid.equals(byId.getUUID())
                    && MissileChaseCamController.isChaseable(byId)) {
                return byId;
            }
        }
        return MissileChaseCamController.findByUuid(slot.uuid);
    }

    public static void drawStrip(GuiGraphics g, Font font, int x, int y, int colSel, int colDim,
                                @Nullable UUID watching) {
        prune();
        if (SLOTS.isEmpty()) return;
        int hi = selected;
        if (watching != null) {
            for (int i = 0; i < SLOTS.size(); i++) {
                if (watching.equals(SLOTS.get(i).uuid)) {
                    hi = i;
                    break;
                }
            }
        }
        g.drawString(font, "INFLT " + (hi + 1) + "/" + SLOTS.size(), x, y, colDim, false);
        int px = x;
        int py = y + 10;
        int window = 8;
        int start = Math.max(0, hi - window / 2);
        int end = Math.min(SLOTS.size(), start + window);
        start = Math.max(0, end - window);
        for (int i = start; i < end; i++) {
            boolean on = i == hi;
            String bit = (on ? ">" : " ") + (i + 1);
            int tw = font.width(bit) + 6;
            if (on) {
                g.fill(px - 1, py - 1, px + tw - 2, py + 9, 0x66000000);
            }
            g.drawString(font, bit, px, py, on ? colSel : colDim, false);
            px += tw;
        }
        MitlFlightSlot cur = (hi >= 0 && hi < SLOTS.size()) ? SLOTS.get(hi) : selectedSlot();
        if (cur != null) {
            g.drawString(font, cur.label, x, py + 11, colSel, false);
        }
    }

    public static void drawStrip(GuiGraphics g, Font font, int x, int y, int colSel, int colDim) {
        drawStrip(g, font, x, y, colSel, colDim, null);
    }

    public static List<MitlFlightSlot> snapshot() {
        prune();
        return List.copyOf(SLOTS);
    }
}
