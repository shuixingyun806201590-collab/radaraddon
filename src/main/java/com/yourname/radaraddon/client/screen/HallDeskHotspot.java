package com.yourname.radaraddon.client.screen;

/** Foreground objects win in the overlapping strips of the 16:9 drawing. */
enum HallDeskHotspot {
    TERMINAL(.03,.38,.27,.70,"研发终端  /  右键工厂","terminal"),
    FOLDER(.04,.74,.27,.94,"合同与结算","folder"),
    MAP(.26,.73,.72,.95,"战略计划","map"),
    NEWS(.74,.60,.98,.95,"每日战报","news"),
    MILU(.35,.16,.65,.72,"米露  /  对话",""),
    BOOKSHELF(.13,.15,.35,.56,"战术手册","bookshelf"),
    RADAR(.63,.11,.91,.45,"同步态势","radar");

    final double x1,y1,x2,y2;
    final String label,script;
    HallDeskHotspot(double x1,double y1,double x2,double y2,String label,String script) {
        this.x1=x1; this.y1=y1; this.x2=x2; this.y2=y2;
        this.label=label; this.script=script;
    }

    static HallDeskHotspot at(double u,double v) {
        for(var h:values()) if(u>=h.x1 && u<h.x2 && v>=h.y1 && v<h.y2) return h;
        return null;
    }
}
