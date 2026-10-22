package com.yourname.radaraddon.campaign.client;

/** One kill notice on screen (top-level: render-path data). Times in ms from Util.getMillis(). */
final class CampaignKillEntry {
    final int visual, side, streak, money, rp;
    final boolean assist;
    final String title, name;
    final long start;
    final double hitT, seed;
    long end;
    float y = Float.NaN, sc = 1;

    CampaignKillEntry(int visual, boolean assist, String name, int money, int rp, int streak, long start, int side, double seed) {
        this.visual = visual; this.assist = assist; this.name = name; this.money = money; this.rp = rp; this.streak = streak;
        this.start = start; this.side = side; this.seed = seed;
        this.title = assist ? "协助摧毁" : "摧毁敌方单位";
        this.hitT = KillFx.hitT(visual);
        this.end = start + (long) (KillFx.life(visual) * 1000);
    }
}
