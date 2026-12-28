package com.yourname.radaraddon.client.screen;

/** In picking order. The keyboard wins over the top left corner of the strategic map. */
enum HallDeskHotspot {
    FOLDER(.088,.755,.275,.915,"特殊行动","这里是合同和特殊行动，别忘了领取结算。"),
    TERMINAL(.032,.410,.295,.752,"科研终端","左键看研发进度，右键安排工厂生产。"),
    MAP(.276,.680,.762,.912,"战略计划","我把前线标在图上了。去看战略计划吧。"),
    NEWS(.765,.578,.975,.815,"后方日报","第七频道的报纸到了，头版和往期都在这儿。"),
    RADAR(.765,.088,.962,.438,"战区态势","战区态势和日报每个游戏日自动更新。"),
    MILU(.350,.075,.660,HallCanvas.DESK_Y,"米露","是找我吗？点一下就能通话。");

    final double l,t,r,b;
    final String title,hint;
    HallDeskHotspot(double l,double t,double r,double b,String title,String hint) {
        this.l=l; this.t=t; this.r=r; this.b=b; this.title=title; this.hint=hint;
    }
    private static final HallDeskHotspot[] ALL=values();
    static HallDeskHotspot at(double x,double y) {
        for(var h:ALL) if(x>=h.l && x<h.r && y>=h.t && y<h.b) return h;
        return null;
    }
}
