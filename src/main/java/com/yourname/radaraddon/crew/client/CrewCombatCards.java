package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.hmd.HudLayoutPrefs;
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Crew combat HUD in the airborne HUD's language (HudStoresBar / HmdSymbology): a near-clear plate, phosphor corner
 * brackets, one-pixel glowing rules, short upper-case tags and the user's HUD palette. Indicators show discrete facts;
 * blinking marks pending motion, never a guessed timer.
 */
public final class CrewCombatCards {
    static final int ROW = 11;
    private static final String[] RADAR_STATE = {"NO ANT", "OFF", "BIND", "NO FEED", "ACT", "JAM", "WET", "FAIL"};
    private static final String[] RADAR_PHASE = {"SRCH", "ACQ", "LOCK", "LOST"};
    private static final String[] IR_STATE = {"CAP", "SRCH", "--", "NO CTL", "OWN", "FRND", "STALE", "LOST", "FOV", "WEAK", "MASK", "ACQ"};
    private static final String[] ARM_STATE = {"NO LK", "LOCK", "MEM"};
    private CrewCombatCards() {}

    private static Component tr(String key, Object... args) { return Component.translatable("crew.radaraddon." + key, args); }
    static int width(GuiGraphics g) { return Math.min(150, (g.guiWidth() - 48) / 2); }
    static int phos() { return HudLayoutPrefs.phos(); }
    static int amber() { return HudLayoutPrefs.amber(); }
    /** Unlit symbology: phosphor at low intensity (HmdSymbology.DIM reads too dark on a plate over terrain). */
    static int dim() { return a(phos(), 0.35f); }
    static int a(int argb, float alpha) { return HmdSymbology.withAlpha(argb, alpha); }
    private static String tag(String[] names, int i) { return i >= 0 && i < names.length ? names[i] : "--"; }

    /** The airborne stores-bar plate: 8 % dark green fill and phosphor corners at 45 %. */
    private static void plate(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, a(0xFF08140C, 0.45f));
        HmdSymbology.corners(g, x, y, w, h, 6, a(phos(), 0.55f));
    }
    private static void rule(GuiGraphics g, int x0, int x1, int y) { g.fill(x0, y, x1, y + 1, a(phos(), 0.25f)); }
    private static String clip(String s, int width) {
        var font = Minecraft.getInstance().font;
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
    }
    private static int text(GuiGraphics g, String s, int x, int y, int width, int color) {
        String t = clip(s, width);
        g.drawString(Minecraft.getInstance().font, t, x, y, color, false);
        return Minecraft.getInstance().font.width(t);
    }
    private static int textRight(GuiGraphics g, String s, int right, int y, int color) {
        int w = Minecraft.getInstance().font.width(s);
        g.drawString(Minecraft.getInstance().font, s, right - w, y, color, false);
        return w;
    }
    /** A key hint: the bound key in square brackets, dim, as the airborne HUD's hint strip. */
    private static int key(GuiGraphics g, Component label, int right, int y) {
        return textRight(g, "[" + clip(label.getString(), 18) + "]", right, y, a(phos(), 0.65f));
    }
    /** An item picture as the airborne stores bar shows its stores; the pixel glyph only when the item is not installed. */
    private static void icon(GuiGraphics g, String id, int glyph, int x, int y, int color) {
        int colon = id.indexOf(':');
        var key = new ResourceLocation(id.substring(0, colon), id.substring(colon + 1));
        // The item registry is defaulted: an unknown id would come back as air, so ask whether it is there.
        if (ForgeRegistries.ITEMS.containsKey(key)) g.renderItem(new ItemStack(ForgeRegistries.ITEMS.getValue(key)), x, y);
        else CrewHudIcons.draw(g, glyph, x, y, 2, color);
    }
    private static boolean flag(CrewGunStatusPacket s, int flag) { return (s.flags & flag) != 0; }
    private static boolean ready(CrewGunStatusPacket s) {
        return CrewDesignateRules.holds(s.state) && flag(s, CrewGunStatusPacket.F_LAID) && flag(s, CrewGunStatusPacket.F_LOADED)
            && s.reason == 0 && (s.controls & CrewGunStatusPacket.C_FIRE_PENDING) == 0;
    }
    /** Panel facts carry the panel palette; on the HUD they become phosphor (good), amber (wait) or dim. */
    private static int hudColor(int panelColor) {
        if (panelColor == CrewCombatPanel.GOOD) return phos();
        if (panelColor == CrewCombatPanel.WAIT) return amber();
        if (panelColor == CrewCombatPanel.TEXT) return a(phos(), 0.9f);
        return a(phos(), 0.55f);
    }

    public static void waiting(GuiGraphics g, Component hint) {
        int w = width(g); if (w < 90 || g.guiHeight() < 70) return;
        int x = 6, y = 6, h = 4 + ROW * 2 + 3;
        plate(g, x, y, w, h);
        text(g, "WPN  " + tr("weapon_wait").getString(), x + 5, y + 4, w - 10, amber());
        text(g, hint.getString(), x + 5, y + 4 + ROW, w - 10, a(phos(), 0.55f));
    }

    public static void weapon(GuiGraphics g, CrewGunStatusPacket s, CrewWeaponListPacket list, long tick) {
        int w = width(g), x = 6, y = 6; if (w < 90 || g.guiHeight() < 200) return;
        int in = x + 5, right = x + w - 5, h = 4 + ROW * 2 + 4 + ROW + ROW + 4 + 2 * ROW - 1 + 4;
        plate(g, x, y, w, h);
        int cy = y + 4;
        // Title row: group or weapon name, mode tag on the right.
        var info = list.groupInfo();
        String mode = !list.grouped() ? "SGL" : (info.sequential() ? "SEQ " : "SAL ") + info.available() + "/" + info.members();
        int modeW = textRight(g, mode, right, cy, phos());
        boolean guided = list.tools().supports(CrewWeaponTools.IR) || list.tools().supports(CrewWeaponTools.ARM)
            || list.tools().supports(CrewWeaponTools.GPS) || list.tools().supports(CrewWeaponTools.PROFILE);
        icon(g, guided ? "radaraddon:antitankmissile_1" : s.ammoSelection ? "createbigcannons:steel_quickfiring_breech" : "createbigcannons:cannon_mount",
            guided ? CrewHudIcons.MISSILE : CrewHudIcons.GUN, in, cy + 2, phos());
        Component title = list.grouped() ? CrewWeaponsClient.groupName(info) : list.selectedName();
        text(g, title.getString(), in + 20, cy, w - 36 - modeW, phos());
        cy += ROW;
        text(g, (list.grouped() ? list.selectedName() : tr("combat.control." + s.state)).getString(), in + 20, cy, w - 30, a(phos(), 0.55f));
        cy += ROW + 2;
        rule(g, in, right, cy); cy += 3;
        // Stage tags: LOAD / LAY / CYC / RDY, lit only on the actual flags.
        boolean pending = (s.controls & CrewGunStatusPacket.C_FIRE_PENDING) != 0;
        String[] stage = {"LOAD", "LAY", "CYC", "RDY"};
        boolean[] on = {flag(s, CrewGunStatusPacket.F_LOADED), flag(s, CrewGunStatusPacket.F_LAID), pending, ready(s)};
        int slot = (right - in) / 4;
        for (int i = 0; i < 4; i++) {
            int color = !on[i] ? dim() : i == 2 ? (tick % 12 < 6 ? amber() : a(amber(), 0.45f)) : i == 3 ? HmdSymbology.WHITE : phos();
            int sx = in + i * slot;
            g.drawString(Minecraft.getInstance().font, stage[i], sx, cy, color, false);
            if (on[i] && i != 2) g.fill(sx, cy + 9, sx + Minecraft.getInstance().font.width(stage[i]), cy + 10, a(color, 0.6f));
        }
        cy += ROW + 1;
        // Status caption: the same fact line the text panel shows (reason, pending, ready).
        var facts = CrewCombatPanel.weapon(s, list, Component.literal(""));
        var state = facts.get(list.grouped() ? 3 : 2);
        int sc = hudColor(state.color());
        g.fill(in, cy + 3, in + 2, cy + 6, sc);
        text(g, state.text().getString(), in + 5, cy, w - 15, sc);
        cy += ROW + 2;
        rule(g, in, right, cy); cy += 3;
        // Ammunition: tag over count; the next round carries white brackets, a rammed (locked) round amber with LK.
        boolean simple = (s.controls & CrewGunStatusPacket.C_AMMO_COUNT) != 0;
        if (simple) {
            icon(g, guided ? "radaraddon:antitankmissile_1" : "createbigcannons:he_shell", CrewHudIcons.AMMO, in, cy + 2, phos());
            g.drawString(Minecraft.getInstance().font, "RND", in + 19, cy, a(phos(), 0.7f), false);
            g.drawString(Minecraft.getInstance().font, Integer.toString(Math.max(0, s.ap)), in + 19, cy + ROW, s.ap > 0 ? phos() : amber(), false);
        } else {
            boolean locked = s.ammoSelection && flag(s, CrewGunStatusPacket.F_AMMO_LOCKED);
            int selected = flag(s, locked && flag(s, CrewGunStatusPacket.F_SHOT_KNOWN) ? CrewGunStatusPacket.F_SHOT_HE : CrewGunStatusPacket.F_HE) ? 1 : 0;
            String[] names = {"AP", "HE", "CHG"};
            String[] items = {"createbigcannons:ap_shot", "createbigcannons:he_shell", "createbigcannons:big_cartridge"};
            int[] counts = {s.ap, s.he, s.carts};
            int cell = (right - in) / 3;
            for (int i = 0; i < 3; i++) {
                int cx = in + i * cell, n = Math.max(0, counts[i]);
                boolean sel = i == selected && s.ammoSelection;
                int color = n == 0 ? (sel ? amber() : dim()) : sel ? (locked ? amber() : HmdSymbology.WHITE) : phos();
                if (sel) HmdSymbology.corners(g, cx - 2, cy - 2, cell - 3, 2 * ROW + 2, 3, locked ? amber() : HmdSymbology.WHITE);
                icon(g, items[i], CrewHudIcons.AMMO, cx, cy + 2, color);
                int tx = cx + 18;
                text(g, names[i], tx, cy, cell - 21, color);
                if (i < 2 && s.ammoSelection) {
                    // Above the item picture (items draw at z 150+), as the hotbar draws its counts.
                    g.pose().pushPose(); g.pose().translate(0, 0, 200);
                    g.drawString(Minecraft.getInstance().font, clip(Minecraft.getInstance().options.keyHotbarSlots[i].getTranslatedKeyMessage().getString(), 6), cx - 1, cy - 1, a(phos(), 0.75f), true);
                    g.pose().popPose();
                }
                g.drawString(Minecraft.getInstance().font, Integer.toString(n), tx, cy + ROW, color, false);
                if (sel && locked) textRight(g, "LK", cx + cell - 5, cy + ROW, amber());
            }
        }
        // Key hints under the plate, as the airborne HUD's own hint strip.
        int ky = y + h + 3, kr = x + w - 2;
        kr -= textRight(g, "NEXT", kr, ky, a(phos(), 0.65f)) + 2;
        kr -= key(g, CrewGunKeys.NEXT_WEAPON.getTranslatedKeyMessage(), kr, ky) + 8;
        kr -= textRight(g, "WPN", kr, ky, a(phos(), 0.65f)) + 2;
        key(g, CrewGunKeys.WEAPONS.getTranslatedKeyMessage(), kr, ky);
    }

    public static void sensors(GuiGraphics g, CrewGunStatusPacket s, CrewWeaponListPacket list, CrewRadarFramePacket radar, CrewIrStatePacket ir, CrewArmStatePacket arm) {
        int w = Math.min(130, width(g)), x = g.guiWidth() - 6 - w, y = 6; if (w < 90 || g.guiHeight() < 200) return;
        boolean hasRadar = (s.controls & CrewGunStatusPacket.C_RADAR) != 0;
        boolean hasIr = list.tools().supports(CrewWeaponTools.IR), hasArm = list.tools().supports(CrewWeaponTools.ARM);
        int rows = (hasRadar ? 2 : 0) + (hasIr ? 2 : 0) + (hasArm ? 2 : 0);
        if (rows == 0) return;
        int h = 4 + rows * ROW + 3;
        plate(g, x, y, w, h);
        int in = x + 24, right = x + w - 5, cy = y + 4, tagW = 24, keyRight = right;
        if (hasRadar) {
            boolean power = (s.controls & CrewGunStatusPacket.C_RADAR_ON) != 0;
            boolean known = power && radar != null && radar.ship() == s.shipId;
            boolean active = known && radar.state() == CrewRadarFramePacket.ACTIVE;
            int color = active ? phos() : power ? amber() : dim();
            icon(g, "radaraddon:radar_antenna", CrewHudIcons.RADAR, x + 5, cy + 3, color);
            g.drawString(Minecraft.getInstance().font, "RDR", in, cy, phos(), false);
            int kw = key(g, CrewGunKeys.RADAR.getTranslatedKeyMessage(), keyRight, cy);
            text(g, !power ? "OFF" : !known ? "WAIT" : tag(RADAR_STATE, radar.state()), in + tagW, cy, right - kw - in - tagW - 3, color);
            cy += ROW;
            if (known) {
                int pc = radar.phase() == 2 ? HmdSymbology.WHITE : radar.phase() == 3 ? amber() : a(phos(), 0.8f);
                text(g, tag(RADAR_PHASE, radar.phase()), in + tagW, cy, 40, pc);
                textRight(g, "TRK " + Math.max(0, radar.total()), right, cy, a(phos(), 0.8f));
            } else text(g, "--", in + tagW, cy, 40, dim());
            cy += ROW;
        }
        if (hasIr) {
            if (ir != null && (ir.ship() != s.shipId || ir.epoch() != s.weaponEpoch)) ir = null;
            boolean captured = ir != null && ir.enabled() && ir.code() == IrCaptureRules.CAPTURED;
            int color = captured ? phos() : ir != null && ir.enabled() ? amber() : dim();
            CrewHudIcons.draw(g, CrewHudIcons.IR, x + 5, cy + 3, 2, color);
            g.drawString(Minecraft.getInstance().font, "IR", in, cy, phos(), false);
            int kw = key(g, CrewGunKeys.IR_SEARCH.getTranslatedKeyMessage(), keyRight, cy);
            text(g, ir == null ? "WAIT" : !ir.enabled() ? "OFF" : tag(IR_STATE, ir.code()), in + tagW, cy, right - kw - in - tagW - 3, color);
            cy += ROW;
            // Signal ladder: ten ticks on one rule, the measured signal only.
            float signal = ir != null && ir.enabled() && Float.isFinite(ir.signal()) ? Math.max(0, Math.min(1, ir.signal())) : 0;
            int bx = in + tagW, bw = right - bx;
            g.fill(bx, cy + 6, right, cy + 7, a(dim(), 0.9f));
            for (int i = 0; i < 10; i++) {
                int tx = bx + i * bw / 10, tw = Math.max(2, bw / 10 - 2);
                boolean lit = signal > i / 10f;
                g.fill(tx, lit ? cy + 2 : cy + 5, tx + tw, cy + 6, lit ? color : a(dim(), 0.7f));
            }
            g.drawString(Minecraft.getInstance().font, "SIG", in, cy, a(phos(), 0.55f), false);
            cy += ROW;
        }
        if (hasArm) {
            if (arm != null && (arm.ship() != s.shipId || arm.epoch() != s.weaponEpoch)) arm = null;
            int color = arm != null && arm.state() == 1 ? phos() : arm != null ? amber() : dim();
            icon(g, "radaraddon:arm_missile", CrewHudIcons.ARM, x + 5, cy + 3, color);
            g.drawString(Minecraft.getInstance().font, "ARM", in, cy, phos(), false);
            int kw = key(g, CrewGunKeys.ARM_NEXT.getTranslatedKeyMessage(), keyRight, cy);
            text(g, arm == null ? "WAIT" : tag(ARM_STATE, arm.state()), in + tagW, cy, right - kw - in - tagW - 3, color);
            cy += ROW;
            g.drawString(Minecraft.getInstance().font, "SRC", in, cy, a(phos(), 0.55f), false);
            text(g, arm == null ? "--" : Integer.toString(Math.max(0, arm.contacts().size())), in + tagW, cy, 40, a(phos(), 0.8f));
        }
    }
}
