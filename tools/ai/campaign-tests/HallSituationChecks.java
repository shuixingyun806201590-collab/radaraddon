package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignSite;
import com.yourname.radaraddon.campaign.NukeMission;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Run with the mapped campaign classpath, no client, network or save. */
public final class HallSituationChecks {
    private static int checks;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("check " + (checks + 1));
        checks++;
    }
    private static CompoundTag row(CompoundTag state, String list) {
        var tag = new CompoundTag();
        var rows = new ListTag();
        rows.add(tag);
        state.put(list, rows);
        return tag;
    }
    public static void main(String[] args) {
        var s = new CompoundTag();
        String world = "minecraft:overworld";
        s.putString("dimension", world);
        check(!HallSituation.fresh(s, world, 10));
        s.putLong("clock", 47999);
        check(HallSituation.fresh(s, world, 100));
        check(!HallSituation.fresh(s, world, 101));
        check(!HallSituation.fresh(s, world, -1));
        check(!HallSituation.fresh(s, "minecraft:the_nether", 0));
        check(HallSituation.read(s,23999).bulletin() == 0 && HallSituation.read(s,23999).text().contains("1 分钟"));
        check(HallSituation.read(s,24000).bulletin() == 1 && HallSituation.read(s,24000).text().contains("20 分钟"));
        check(HallSituation.read(s).bulletin() == 1 && HallSituation.read(s).text().contains("1 分钟"));
        s.putLong("clock", 48000);
        check(HallSituation.read(s).bulletin() == 2 && HallSituation.read(s).text().contains("20 分钟"));
        var convoy = row(s, "convoys");
        convoy.putInt("alive", 0);
        check(!HallSituation.read(s).shortage() && HallSituation.read(s).alert() == 0);
        convoy.putInt("alive", 2);
        convoy.putDouble("x", -15.8);
        check(HallSituation.read(s).focus().getX() == -16);
        var depot = row(s, "nodes");
        depot.putString("type", "PAC");
        depot.putBoolean("off", true);
        check(!HallSituation.read(s).shortage());
        depot.putString("type", "DEPOT");
        check(HallSituation.read(s).shortage());
        var site = row(s, "sites");
        site.putInt("state", CampaignSite.QUEUED);
        check(HallSituation.read(s).focus() == null);
        site.putInt("state", CampaignSite.CONTESTED);
        site.putInt("phase", CampaignSite.REPAIR);
        check(HallSituation.read(s).focus() == null);
        site.putInt("phase", CampaignSite.WAVE);
        site.putInt("id", 72);
        site.putInt("wave", 3);
        check(HallSituation.read(s).marker().contains("72") && HallSituation.read(s).alert() == 1);
        site.putLong("emptyLeft", 600);
        check(HallSituation.read(s).alert() == 2);
        site.putLong("emptyLeft", -1);
        var strike = new CompoundTag();
        site.put("nk", strike);
        strike.putInt("s", NukeMission.AWAY);
        check(HallSituation.read(s).text().contains("撤离"));
        strike.putInt("s", NukeMission.DONE);
        check(HallSituation.read(s).alert() == 1);
        var siege = new CompoundTag();
        s.put("siege", siege);
        siege.putInt("town", 10);
        siege.putInt("defenseLeft", 70);
        check(HallSituation.read(s).town() == 10 && HallSituation.read(s).alert() == 2);
        check(HallSituation.read(s).shortage());
        siege.putBoolean("paused", true);
        check(HallSituation.read(s).town() == -1);
        s.putString("airAlarm", "机场");
        var raid = row(s, "airRaids");
        raid.putString("town", "机场");
        raid.putDouble("px", 1100);
        check(HallSituation.read(s).alert() == 2 && HallSituation.read(s).focus().getX() == 1100);
        System.out.println(checks + " radio situation checks passed");
    }
}
