package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.campaign.CampaignSiegeView;
import com.yourname.radaraddon.campaign.CampaignSite;
import com.yourname.radaraddon.campaign.NukeMission;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.List;

/** Offline campaign snapshot fixtures. No client, world, server or outbound packet. */
public final class HallFieldOrderCheck {
    private static final String DIM = "minecraft:overworld";

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static List<HallFieldOrder> orders(CompoundTag state) {
        var before = state.copy();
        var result = HallFieldOrder.fromSnapshot(state, DIM, 8);
        check(state.equals(before), "modified public campaign state");
        check(result.stream().map(HallFieldOrder::id).distinct().count() == result.size(), "dispatch identity");
        for (var order : result) check(!order.toString().contains("§"), "colour code in printed text");
        return result;
    }

    private static CompoundTag row(CompoundTag parent, String key) {
        var rows = new ListTag();
        var item = new CompoundTag();
        rows.add(item);
        parent.put(key, rows);
        return item;
    }

    public static void main(String[] args) {
        var state = new CompoundTag();
        state.putString("dimension", DIM);
        state.putLong("clock", 90000);
        var city = new CompoundTag();
        city.putInt("town", 2);
        city.putString("name", "守城 · §e北港");
        state.put("siege", city);
        check(orders(state).isEmpty(), "attack is not a counterattack");
        city.putInt("defenseLeft", 1800);
        var defense = orders(state).get(0);
        check(defense.place().equals("北港") && defense.clock().equals("30:00") &&
                defense.success().contains("32"), "defense seconds and ceasefire");
        check(HallFieldOrder.fromSnapshot(state,DIM,101).isEmpty()
                && HallFieldOrder.fromSnapshot(state,DIM,-1).isEmpty()
                && HallFieldOrder.fromSnapshot(state,"minecraft:the_end",0).isEmpty(), "stale or wrong dimension");
        city.putBoolean("paused", true);
        check(orders(state).isEmpty(), "paused defense");

        var site = row(state,"sites");
        site.putInt("id", 19);
        site.putInt("state", CampaignSite.CONTESTED);
        site.putInt("phase", CampaignSite.SIDE);
        site.putLong("sideLeft", 1201);
        var target = row(site, "side");
        target.putBoolean("alive", true);
        target.putDouble("x", -132);
        target.putDouble("z", 32);
        var mission = orders(state).get(0);
        check(mission.clock().equals("01:01") && mission.title().contains("集结点") &&
                mission.coordinates().contains("-132"), "rally point and ceiling ticks");
        site.putInt("sideKind", CampaignSite.MLRS);
        site.putInt("failures", 1);
        var mlrs = orders(state).get(0);
        check(mlrs.title().contains("火箭炮") && !mlrs.timeout().equals(mission.timeout()), "artillery escalation");
        target.putBoolean("alive",false);
        check(orders(state).isEmpty(), "destroyed target");
        var nk = new CompoundTag();
        site.put("nk",nk);
        nk.putInt("s",NukeMission.INBOUND);
        nk.putLong("t",20);
        var before = orders(state).get(0);
        check(before.clock().equals("09:59") && before.success().contains("8000"), "bomber withdrawal and shared pool");
        nk.putInt("s",NukeMission.AWAY);
        nk.putLong("impact",300);
        var after = orders(state).get(0);
        check(after.clock().equals("00:15") && after.id().equals(before.id()), "impact clock and stable selection");
        nk.putInt("s",NukeMission.DONE);
        check(orders(state).isEmpty(), "completed interception");

        site.putInt("phase", CampaignSite.WAVE);
        site.putBoolean("transport", true);
        check(orders(state).isEmpty(), "virtual carrier");
        var carrier = row(site, "inbound");
        carrier.putInt("k", CampaignSiegeView.TRANSPORT);
        carrier.putLong("u", 47);
        var flight = orders(state).get(0);
        check(flight.title().contains("CH-53") && flight.clock().equals("在途"), "real carrier");
        site.putLong("hover", 40);
        site.putLong("hoverNeed", 600);
        site.putBoolean("tEnd", true);
        site.putLong("emptyLeft", 21);
        site.putLong("grace", 1200);
        var wave = orders(state);
        check(wave.size()==2 && wave.get(0).id().equals(flight.id()) && wave.get(0).clock().equals("00:28")
                && wave.get(0).success().contains("本波") && wave.get(1).clock().equals("00:02"), "hover and return");
        site.putInt("phase", CampaignSite.REPAIR);
        check(orders(state).isEmpty(), "repair hides active orders");
        state.putString("airAlarm","北港");
        var raider = row(state,"airRaids");
        raider.putLong("id", 71);
        raider.putString("town","南港");
        check(orders(state).isEmpty(), "unrelated alarm");
        raider.putString("town","北港");
        check(orders(state).get(0).title().contains("空袭"), "confirmed raid");
        System.out.println("PASS 07-OPS field dispatches, identity, time units, consequences and read-only snapshots");
    }
}
