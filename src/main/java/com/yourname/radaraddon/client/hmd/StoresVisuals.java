package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 挂架条 / FCR STORES：物品栏图标 + 同类聚合。
 */
public final class StoresVisuals {

    public record Group(byte kind, int ammo, int racks, boolean loaded, int selectIndex, int[] members,
                        int armingPct, int ready, int tubes, int fuelPct, int fuelTgt, String call) {
        public boolean contains(int pylonIndex) {
            for (int m : members) {
                if (m == pylonIndex) return true;
            }
            return false;
        }
    }

    private static final ItemStack[] CACHE = new ItemStack[128]; // 46..48 and fleet 60..77 fell back to the empty rack icon at 40

    private StoresVisuals() {}

    public static List<Group> group(List<AirbornePylonSnap> pylons) {
        List<Group> out = new ArrayList<>();
        if (pylons == null || pylons.isEmpty()) return out;
        Map<String, Acc> map = new LinkedHashMap<>();
        for (int i = 0; i < pylons.size(); i++) {
            AirbornePylonSnap p = pylons.get(i);
            if (p == null) continue;
            String call = p.call() == null ? "" : p.call();
            String key = (p.kind() & 0xFF) + "\0" + call;
            if (p.rail != 0) {
                key += "/" + p.pos().asLong() + "/" + p.rail;
                call = (call.isEmpty() ? typeName(p.kind()) : call) + " #" + p.rail;
            }
            Acc a = map.computeIfAbsent(key, k -> new Acc());
            a.kind = p.kind();
            a.call = call;
            a.members.add(i);
            a.racks++;
            a.arming = Math.min(a.arming, p.armingPct() & 0xFF);
            a.ready += p.readyCount() & 0xFF;
            a.tubes += p.tubeMax() & 0xFF;
            int fp = p.fuelPct() & 0xFF;
            if (fp != 255) a.fuel = Math.min(a.fuel, fp);
            a.fuelTgt = p.fuelTgt() & 0xFF;
            if (p.loaded()) {
                a.loaded = true;
                int c = p.count() & 0xFF;
                a.ammo += Math.max(1, c);
                if (a.select < 0) a.select = i;
            }
        }
        for (Acc a : map.values()) {
            int[] mem = new int[a.members.size()];
            for (int i = 0; i < mem.length; i++) mem[i] = a.members.get(i);
            int sel = a.select >= 0 ? a.select : mem[0];
            out.add(new Group(a.kind, a.ammo, a.racks, a.loaded, sel, mem,
                    a.arming, a.ready, a.tubes, a.fuel >= 1000 ? 255 : a.fuel, a.fuelTgt,
                    a.call == null ? "" : a.call));
        }
        return out;
    }

    public static int groupIndexOf(List<Group> groups, int pylonIndex) {
        if (groups == null || groups.isEmpty()) return 0;
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).contains(pylonIndex)) return i;
        }
        return 0;
    }

    public static String typeName(byte kind) {
        String s = com.yourname.radaraddon.guidance.SeekerArchetype.labelRack(kind, 0);
        if (s == null || s.isEmpty()) s = LaserPodRackScan.zhName(kind, 0);
        return s == null || s.isEmpty() ? "武器" : s;
    }

    public static String groupName(Group g) {
        if (g != null && g.call() != null && !g.call().isEmpty()) return g.call();
        return g == null ? "武器" : typeName(g.kind());
    }

    public static String caption(Group g) {
        String name = groupName(g);
        if (g.ammo() > 1) name = name + " x" + g.ammo();
        else if (g.racks() > 1 && !g.loaded()) name = name + " x" + g.racks();
        if (!g.loaded()) name = name + "  空";
        else if (com.yourname.radaraddon.munition.MunitionLoad.isVlsKind(g.kind()) && g.fuelPct() < 100 && g.fuelPct() != 255) {
            name = name + "  油" + g.fuelPct() + "%";
        } else if (g.kind() == 21) {
            name = name + "  待发 " + g.ready() + "/" + Math.max(1, g.tubes());
        } else if (g.armingPct() < 100) {
            name = name + "  装填 " + g.armingPct() + "%";
        }
        return name;
    }

    public static ItemStack icon(byte kind) {
        int k = kind & 0xFF;
        if (k >= CACHE.length) k = 2;
        ItemStack cached = CACHE[k];
        if (cached != null && !cached.isEmpty()) return cached;
        Item item = itemOf((byte) k);
        ItemStack st = item == null ? ItemStack.EMPTY : new ItemStack(item);
        CACHE[k] = st;
        return st;
    }

    public static void blitIcon(GuiGraphics g, byte kind, int x, int y, int size, boolean dim) {
        blitIcon(g, icon(kind), x, y, size, dim);
    }

    public static void blitIcon(GuiGraphics g, ItemStack st, int x, int y, int size, boolean dim) {
        if (st == null || st.isEmpty()) return;
        g.enableScissor(x, y, x + size, y + size);
        PoseStack pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x, y, 150);
            float s = size / 16f;
            pose.scale(s, s, 1f);
            if (!com.yourname.radaraddon.client.ShaderPipelineCompat.packInUse()) {
                Lighting.setupForFlatItems();
            }
            RenderSystem.enableDepthTest();
            g.renderItem(st, 0, 0);
        } finally {
            pose.popPose();
            if (!com.yourname.radaraddon.client.ShaderPipelineCompat.packInUse()) {
                Lighting.setupFor3DItems();
            }
            RenderSystem.disableDepthTest();
            g.disableScissor();
        }
        if (dim) {
            g.fill(x, y, x + size, y + size, 0x33020810);
        }
    }

    /** 物品栏格：灰底黑边 + 弹药 3D 图标（火控 WEAPONS 行）。 */
    public static void blitSlotIcon(GuiGraphics g, ItemStack st, int x, int y, int size, boolean dim) {
        g.fill(x, y, x + size, y + size, 0xFF0A0A0A);
        g.fill(x, y, x + size - 1, y + 1, 0xFF4A4A4A);
        g.fill(x, y, x + 1, y + size - 1, 0xFF4A4A4A);
        g.fill(x + 1, y + size - 1, x + size, y + size, 0xFF050505);
        g.fill(x + size - 1, y + 1, x + size, y + size, 0xFF050505);
        g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0xFF6E6E6E);
        int inner = Math.max(8, size - 2);
        blitIcon(g, st, x + 1, y + 1, inner, dim);
    }

    public static ItemStack icon(byte kind, String hint) {
        if (hint != null && hint.contains("反坦克")) {
            try {
                Item it = MianbaosModernwarfareModItems.ANTITANKMISSILE_1.get();
                if (it != null) return new ItemStack(it);
            } catch (Throwable ignored) {
            }
        }
        return icon(kind);
    }

    public static void blitTag(GuiGraphics g, Font font, String tag, int cx, int y, int color) {
        if (tag == null || tag.isEmpty()) return;
        if (tag.length() > 8) tag = tag.substring(0, 8);
        float sc = tag.length() > 4 ? 0.55f : 0.7f;
        int w = Math.round(font.width(tag) * sc);
        HmdSymbology.textScaled(g, font, tag, cx - w / 2, y, color, sc);
    }

    @Nullable
    private static Item itemOf(byte kind) {
        if(com.yourname.radaraddon.fleet.FleetRackKinds.imported(kind))return com.yourname.radaraddon.bread.block.RackRound.byKind(kind).item();
        try {
            com.yourname.radaraddon.fleet.FleetRound fleet =
                    com.yourname.radaraddon.fleet.FleetRound.byId(com.yourname.radaraddon.fleet.FleetRackKinds.roundId(kind));
            if (fleet != null) return com.yourname.radaraddon.fleet.FleetRegistry.AMMO.get(fleet).get();
            return switch (kind) {
                case 0, 1 -> MianbaosModernwarfareModItems.LASER_GUIDED_MISSILE.get();
                case 2 -> MianbaosModernwarfareModItems.RACK.get();
                case 3 -> MianbaosModernwarfareModItems.JDAM_1.get();
                case 4 -> MianbaosModernwarfareModItems.JDAM_2.get();
                case 5 -> MianbaosModernwarfareModItems.CRUISEMISSILEITEM.get();
                case 6 -> MianbaosModernwarfareModItems.EARTHPENETRATORBOMBITEM.get();
                case 7, 9 -> MianbaosModernwarfareModItems.AGMMISSILE_1.get();
                case 8 -> MianbaosModernwarfareModItems.AGMMISSILE_2.get();
                case 10 -> MianbaosModernwarfareModItems.GROUNDMISSILE_1ITEM.get();
                case 11 -> MianbaosModernwarfareModItems.GROUNDMISSILE_2ITEM.get();
                case 12 -> MianbaosModernwarfareModItems.GROUNDMISSILE_3ITEM.get();
                case 13 -> MianbaosModernwarfareModItems.CLOSEMISSILE_1.get();
                case 14 -> MianbaosModernwarfareModItems.FAR_MISSILE_1.get();
                case 15 -> MianbaosModernwarfareModItems.ARM_MISSILE.get();
                case 16 -> MianbaosModernwarfareModItems.CLOSEMISSILE_2.get();
                case 17 -> MianbaosModernwarfareModItems.FAR_MISSILE_2.get();
                case 18 -> MianbaosModernwarfareModItems.AGMMISSILE_3.get();
                case 19 -> MianbaosModernwarfareModItems.AGMMISSILE_4.get();
                case 20 -> MianbaosModernwarfareModItems.MEDIUM_MISSILE.get();
                case 21 -> MianbaosModernwarfareModItems.PORTABLEANTIAIRMISSILE.get();
                case 22 -> MianbaosModernwarfareModItems.NUCLEARBOMBITEM.get();
                case 23, 29 -> MianbaosModernwarfareModItems.BOMBITEM.get();
                case 24 -> MianbaosModernwarfareModItems.CLUSTERBOMBITEM.get();
                case 25 -> MianbaosModernwarfareModItems.FIRE_BOMBITEM.get();
                case 45 -> MianbaosModernwarfareModItems.GASBOMBITEM.get();
                case 46 -> com.yourname.radaraddon.fleet.FleetRegistry.AMMO.get(com.yourname.radaraddon.fleet.FleetRound.KH38MT).get();
                case 47 -> com.yourname.radaraddon.fleet.FleetRegistry.AMMO.get(com.yourname.radaraddon.fleet.FleetRound.VIKHR).get();
                case 48 -> com.yourname.radaraddon.fleet.FleetRegistry.AMMO.get(com.yourname.radaraddon.fleet.FleetRound.S25O).get();
                case 36 -> MianbaosModernwarfareModItems.AIRMINE_AP_ITEM.get();
                case 37 -> MianbaosModernwarfareModItems.AIRMINE_AT_ITEM.get();
                case 38 -> MianbaosModernwarfareModItems.AIRMINE_FIRE_ITEM.get();
                case 39 -> MianbaosModernwarfareModItems.FARROCKETSEXPLOSION.get();
                case 40 -> MianbaosModernwarfareModItems.FARROCKETSFIRE.get();
                case 41 -> MianbaosModernwarfareModItems.FARROCKETSCLUSTER.get();
                case 42 -> MianbaosModernwarfareModItems.FARROCKETLASERGUIDED.get();
                case 43 -> MianbaosModernwarfareModItems.FARROCKETSWP.get();
                case 44 -> MianbaosModernwarfareModItems.LITTLEBOMBITEM.get();
                case 26 -> MianbaosModernwarfareModItems.MEDIUM_BOMBITEM.get();
                case 27 -> MianbaosModernwarfareModItems.HIGHRESISTANCEBOMB.get();
                case 28 -> MianbaosModernwarfareModItems.NUCLEARCRUISEMISSILEITEM.get();
                case 30 -> MianbaosModernwarfareModItems.GLIDEBOMBITEM.get();
                case 31, 32 -> MianbaosModernwarfareModItems.ROCKETS.get();
                case 33 -> MianbaosModernwarfareModItems.TVGUIDEDMISSILE.get();
                case 34 -> MianbaosModernwarfareModItems.COUNTERMEASUREAMMO.get();
                case 35 -> com.yourname.radaraddon.RadarAddonMod.ORDINANCE_CORE_ITEM.get();
                default -> Items.FIREWORK_ROCKET;
            };
        } catch (Throwable t) {
            return Items.FIREWORK_ROCKET;
        }
    }

    private static final class Acc {
        final List<Integer> members = new ArrayList<>();
        int ammo;
        int racks;
        boolean loaded;
        int select = -1;
        int arming = 100;
        int ready;
        int tubes;
        int fuel = 1000;
        int fuelTgt = 100;
        byte kind;
        String call = "";
    }
}
