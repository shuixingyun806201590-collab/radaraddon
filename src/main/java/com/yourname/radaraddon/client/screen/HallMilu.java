package com.yourname.radaraddon.client.screen;

/** All timing uses the same monotonic millisecond clock. */
final class HallMilu {
    private static final String IDLE="milu_idle", WIDE="milu_yandere_wide";
    private String pose=IDLE, lastLine="";
    private long glitchUntil,wideUntil,speakingUntil,nextClickBy,talkAt;
    private int clicks;

    void click(long now) {
        if(staring(now)) return;
        if(now>nextClickBy) clicks=0;
        nextClickBy=now+540;
        talkAt=nextClickBy;
        if(++clicks>=5) {
            talkAt=0;
            clicks=0;
            wideUntil=now+2140;
        }
    }
    void cancelTalk() { talkAt=nextClickBy=0; clicks=0; }
    boolean takeTalk(long now) {
        if(talkAt==0 || now<talkAt) return false;
        cancelTalk();
        return true;
    }
    boolean staring(long now) { return now<wideUntil; }

    boolean update(long now,boolean mission,boolean shortage,boolean buff,boolean counter,boolean capital) {
        String next=staring(now)?WIDE:mission?"milu_alert_smirk":shortage?"milu_shadow_serious":
                buff?"milu_yandere_frown":counter?"milu_yandere_smile":capital?"milu_yandere_gaze":IDLE;
        if(pose.equals(next)) return false;
        pose=next;
        // Entering a new alarm or a five-click event glitches once, never per render.
        glitchUntil=next.equals(IDLE) ? 0 : now+140;
        return glitchUntil!=0;
    }

    String sprite(long now,String line) {
        if(!lastLine.equals(line)) {
            lastLine=line;
            speakingUntil=now+Math.min(3200,630+line.length()*66);
        }
        if(now<glitchUntil) return "milu_glitch_yandere";
        if(!pose.equals(WIDE) && !line.isBlank() && now<speakingUntil && (speakingUntil-now)/180%2==1)
            return pose.equals(IDLE)?"milu_talk":"milu_yandere_talk";
        return pose;
    }
    int shake(long now) { return now>=glitchUntil ? 0 : ((glitchUntil-now)/28%2==0?2:-2); }
}
