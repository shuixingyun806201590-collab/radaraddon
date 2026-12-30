package com.yourname.radaraddon.eventplatform.client;

/** Physical mouse coordinates and server placement requests are independent of GUI scale. */
final class EventLayout {
    private EventLayout() {}

    static float scale(int width,int height) {
        return Math.min(1.25f, Math.min((width-6f)/460,(height-6f)/302));
    }

    static String joinReason(boolean active,boolean participant,String current,String side,
                             int own,int other,int limit,boolean balance) {
        if (!active) return "等待活动开始";
        if (!participant) return "请先进入玩家体验模式";
        if (current.equals(side)) return "已加入";
        if (own>=limit) return "阵营已满";
        // On a switch the server removes this player from the other side before testing balance.
        if (!current.isEmpty()) other--;
        if (balance && own>other) return "人数均衡锁定";
        return "";
    }

    static int hudTop(int height) {
        return Math.max(height/2+13,height-112);
    }

    static int rotate(int yaw,boolean fine) { return (yaw+(fine?15:90))%360; }

    static boolean current(double px,double py,double pz,int heading,
                           double requestX,double requestY,double requestZ,int requestedHeading) {
        return px==requestX && py==requestY && pz==requestZ && heading==requestedHeading;
    }

    static int slot(double x, double y, int left, int top, int cell, int rows) {
        if (x<left || x>=left+9*cell || y<top || y>=top+rows*cell) return -1;
        return (int)(x-left)/cell+(int)(y-top)/cell*9;
    }
}
