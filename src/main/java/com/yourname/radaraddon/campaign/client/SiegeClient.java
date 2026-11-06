package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeSpans;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * PL-016 S2: the client's copy of the town siege from the campaign snapshot (key {@code siege}, CampaignCitySiege.view). The
 * sector outlines come only once per town, so they are kept here (with their fill spans) while later snapshots update holders and
 * progress; a sector changing hands raises the HUD banner. Client only; top-level (render path).
 */
public final class SiegeClient {
    /** The latest siege view, or null when no siege is running. */
    public static CompoundTag siege;
    /** The town whose outlines are cached, its sectors' outline loops (x0,z0,x1,z1,...) and fill spans. */
    static int town = -1;
    static List<List<int[]>> loops;
    static SiegeSpans[] spans;
    private static byte[] lastHolder;
    /** The banner: text, colour, when it ends (System.currentTimeMillis). */
    static String banner = "";
    static int bannerColor;
    static long bannerUntil;
    static final long BANNER_MS = 3000;

    private SiegeClient() {}

    public static void clear() {
        siege = null;
        town = -1;
        loops = null;
        spans = null;
        lastHolder = null;
        banner = "";
        bannerUntil = 0;
    }

    /** Called for every accepted campaign snapshot (CampaignClient.accept). */
    public static void onSnapshot(CompoundTag n) {
        if (!n.contains("siege", Tag.TAG_COMPOUND)) { siege = null; lastHolder = null; return; }
        CompoundTag t = n.getCompound("siege");
        int tw = t.getInt("town");
        if (tw != town) { town = tw; loops = null; spans = null; lastHolder = null; }
        if (t.contains("shapes", Tag.TAG_LIST)) {
            ListTag shapes = t.getList("shapes", Tag.TAG_LIST);
            List<List<int[]>> all = new ArrayList<>();
            SiegeSpans[] fill = new SiegeSpans[shapes.size()];
            for (int i = 0; i < shapes.size(); i++) {
                ListTag ls = shapes.getList(i);
                List<int[]> sector = new ArrayList<>();
                for (int k = 0; k < ls.size(); k++) sector.add(ls.getIntArray(k));
                all.add(sector);
                fill[i] = SiegeSpans.of(sector);
            }
            loops = all;
            spans = fill;
        }
        ListTag rows = t.getList("sectors", Tag.TAG_COMPOUND);
        byte[] holder = new byte[rows.size()];
        for (int i = 0; i < rows.size(); i++) holder[i] = rows.getCompound(i).getByte("holder");
        if (lastHolder != null && lastHolder.length == holder.length) {
            for (int i = 0; i < holder.length; i++) {
                if (holder[i] == lastHolder[i]) continue;
                CompoundTag r = rows.getCompound(i);
                if (holder[i] == SiegeCapture.OURS) show("区块拿下 · " + SiegeHud.sectorName(r), SiegeHud.OURS);
                else if (holder[i] == SiegeCapture.FOE && lastHolder[i] != SiegeCapture.FOE) show(SiegeHud.sectorName(r) + " 失守", SiegeHud.FOE);
            }
        }
        lastHolder = holder;
        siege = t;
    }

    private static void show(String text, int color) {
        banner = text;
        bannerColor = color;
        bannerUntil = System.currentTimeMillis() + BANNER_MS;
    }
}
