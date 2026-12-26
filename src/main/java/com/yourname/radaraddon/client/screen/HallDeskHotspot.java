package com.yourname.radaraddon.client.screen;

enum HallDeskHotspot {
    TERMINAL(35,92,307,324,"左键看研发进度，右键安排工厂生产。"),
    FOLDER(34,339,246,463,"这里是合同和特殊行动，别忘了领取结算。"),
    MAP(265,327,695,468,"我把前线标在图上了。去看战略计划吧。"),
    NEWS(721,244,931,461,"刚收到的战地日报都放在这儿。"),
    RADAR(665,18,927,228,"点击校准雷达，同步最新态势。"),
    MILU(341,7,619,307,"是找我吗？点一下就能通话。");

    final int l,t,r,b;
    final String hint;
    HallDeskHotspot(int l,int t,int r,int b,String hint) {
        this.l=l; this.t=t; this.r=r; this.b=b; this.hint=hint;
    }
    private static final HallDeskHotspot[] ALL=values();
    static HallDeskHotspot at(double x,double y) {
        for(var h:ALL) if(x>=h.l && x<h.r && y>=h.t && y<h.b) return h;
        return null;
    }
}
