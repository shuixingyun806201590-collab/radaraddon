package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.MitlFlightRoster;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Read-only weapon video tile, top right. Same symbology as the pod: white outlined corners and text, a small
 * boresight cross on the picture, the state in words under it. A small view never takes steering authority.
 */
public final class EoSeekerPreview {
    private EoSeekerPreview() {}

    public static void draw(GuiGraphics g, int width, int height) {
        var slot = MitlFlightRoster.selectedSlot();
        if (slot == null && !RackSeekerTile.active()) return;
        EoTgpPanels p = EoTgpPanels.of(EoTgpLayout.of(width, height), true);
        if (!p.preview) return;
        if (slot == null) {
            // Nothing in flight: the selected rack's seeker, slaved to the pod's line of sight.
            RackSeekerTile.draw(g, p.previewX, p.previewY, p.previewSize);
            return;
        }
        var mc = Minecraft.getInstance();
        MissileChaseFeedCapture.requestSelected(slot);
        int x = p.previewX, y = p.previewY, size = p.previewSize;
        boolean video = MissileChaseFeedCapture.selectedFrame(slot.uuid);
        boolean rail = MissileChaseFeedCapture.railHold();

        // Label row: which weapon of how many.
        String head = "WPN " + (MitlFlightRoster.selectedIndex() + 1) + "/" + MitlFlightRoster.size() + "  " + slot.label;
        if (mc.font.width(head) > size) head = mc.font.plainSubstrByWidth(head, size);
        EoTgpHud.text(g, mc.font, head, x, y - 11, EoTgpHud.SYM);

        if (video && !rail) {
            g.blit(MissileChaseFeedCapture.textureLocation(), x, y, size, size, 0f, 320f, 320, -320, 320, 320);
            int cx = x + size / 2, cy = y + size / 2;
            EoTgpHud.hLine(g, cx - 6, cx - 2, cy, EoTgpHud.SYM);
            EoTgpHud.hLine(g, cx + 2, cx + 6, cy, EoTgpHud.SYM);
            EoTgpHud.vLine(g, cx, cy - 6, cy - 2, EoTgpHud.SYM);
            EoTgpHud.vLine(g, cx, cy + 2, cy + 6, EoTgpHud.SYM);
        } else {
            g.fill(x, y, x + size, y + size, 0xC0060B0D);
            String a = rail ? "ON RAIL" : "NO VIDEO";
            String b = rail ? "离架中" : "远距可按 V 连接";
            EoTgpHud.centered(g, mc.font, a, x + size / 2, y + size / 2 - 10, rail ? EoTgpHud.SYM : EoTgpHud.CAUTION);
            EoTgpHud.centered(g, mc.font, b, x + size / 2, y + size / 2 + 2, EoTgpHud.SYM_DIM);
        }
        EoTgpHud.brackets(g, x + size / 2, y + size / 2, size / 2, Math.max(8, size / 6), EoTgpHud.SYM);

        String state = rail ? "RAIL" : video ? "VIDEO" : "LINK";
        EoTgpHud.text(g, mc.font, state, x, y + size + 3, video && !rail ? EoTgpHud.SYM : EoTgpHud.SYM_DIM);
        String keys = EoTgpHud.key(EoKeys.PREVIOUS) + EoTgpHud.key(EoKeys.NEXT) + " 切换  " + EoTgpHud.key(EoKeys.SEEKER) + " 接管";
        EoTgpHud.text(g, mc.font, keys, x + size - mc.font.width(keys), y + size + 13, EoTgpHud.SYM_DIM);
    }
}
