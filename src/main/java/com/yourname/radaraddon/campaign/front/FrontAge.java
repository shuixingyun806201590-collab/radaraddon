package com.yourname.radaraddon.campaign.front;

public final class FrontAge {
    private FrontAge() {}
    public static final long HOUR=20L*60*60;
    public static int stage(long now,long since) {
        if (since<0 || now<since) return 0;
        long age=(now-since)/HOUR;
        return age>=168?4:age>=36?3:age>=10?2:1;
    }
    public static String name(int stage) {
        return switch (stage) {
            case 1 -> "简易战壕";
            case 2 -> "堑壕线";
            case 3 -> "木制碉堡";
            case 4 -> "砖石要塞群";
            default -> "尚未筑壕";
        };
    }
    public static long remaining(long now,long since) {
        if(since<0 || now<since)return since<0?0:since-now;
        int hours=switch (stage(now,since)) { case 1 -> 10; case 2 -> 36; default -> 168;};
        return Math.max(0,hours*HOUR-Math.max(0,now-since));
    }
}
