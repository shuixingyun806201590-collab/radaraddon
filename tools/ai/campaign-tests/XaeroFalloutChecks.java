package com.yourname.radaraddon.campaign.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Uses the real map canvas recorder. Does not require a game world, OpenGL or a connection. */
public final class XaeroFalloutChecks {
    private static final XaeroViewport MAP=new XaeroViewport(320,240,0,0,1,1);

    private static void check(boolean pass,String why) {
        if (!pass) throw new AssertionError(why);
    }

    private static ListTag zone(double x,double z,double radius,boolean active) {
        var list=new ListTag();
        var row=new CompoundTag();
        row.putDouble("x",x);
        row.putDouble("z",z);
        row.putDouble("r",radius);
        row.putBoolean("active",active);
        list.add(row);
        return list;
    }

    private static ThreatRecording draw(XaeroFallout layer,XaeroViewport view) {
        var c=ThreatCanvas.recorder(.25f);
        layer.draw(c,view);
        var recording=c.recording();
        for (int j=0;j<recording.n;j++) {
            float x=recording.xy[j*2], y=recording.xy[j*2+1];
            check(x>=-16 && y>=-16 && x<=view.w()+16 && y<=view.h()+16,"visible chords only");
            check((recording.argb[j]>>>24)<255,"opaque fallout obscures the map");
        }
        return recording;
    }

    private static int color(ThreatRecording r,int rgb) {
        int count=0;
        for (int i=0;i<r.n;i++) if ((r.argb[i]&0xFFFFFF)==rgb) count++;
        return count;
    }

    public static void main(String[] args) {
        var layer=new XaeroFallout();
        var active=zone(0,0,60,true);
        layer.update(active);
        var before=draw(layer,MAP);
        check(color(before,0x8B814D)>30 && color(before,0xB5A254)>30 && color(before,0xDAC468)>30,"warm hatching and dashes");
        check(color(before,0x8296A9)==0 && color(before,0xABC1D3)==0,"no cold strokes while active");
        for (int i=0;i<before.n;i++)
            check(Math.hypot(before.xy[2*i]-160,before.xy[2*i+1]-120)<=61.2,"stroke outside circle");
        layer.update(active.copy());
        check(draw(layer,MAP).n==before.n,"identical delta");
        active.getCompound(0).putBoolean("active",false);
        layer.update(active);
        var after=draw(layer,MAP);
        check(color(after,0x6F8395)>30 && color(after,0x8296A9)>30 && color(after,0xABC1D3)>30,"cold hatching and dashes");
        check(color(after,0xB5A254)==0 && color(after,0xDAC468)==0,"expired radiation must disappear");
        check(draw(layer,new XaeroViewport(320,240,5000,5000,1,1)).n==0,"off screen");
        var full=draw(layer,new XaeroViewport(320,240,0,0,1e7,1));
        check(full.n>30 && full.n<512 && color(full,0xABC1D3)==0,"zoomed disc covers whole screen");
        var rim=draw(layer,new XaeroViewport(320,240,60,0,1e7,1));
        check(color(rim,0xABC1D3)>30 && rim.n<1024,"extreme zoom only dashes the visible arc");
        layer.update(zone(0,0,Double.NaN,true));
        check(draw(layer,MAP).n==0,"bad radius");
        layer.update(active);
        layer.clear();
        check(draw(layer,MAP).n==0,"logout or clear");

        var disc=new XaeroFalloutDisc(0,0,60,true);
        check(disc.timer(216000).equals("核辐射 3:00:00"),"full time");
        check(disc.timer(21).equals("核辐射 0:02") && disc.timer(21)==disc.timer(22),"round up and reuse");
        check(disc.timer(1).equals("核辐射 0:01"),"last tick");
        check(disc.timer(0).equals("核辐射 · 待同步"),"missing heartbeat must not signal safe");
        System.out.println("PASS Xaero fallout phases, clipping, zoom, clear, countdown and cache");
    }
}
