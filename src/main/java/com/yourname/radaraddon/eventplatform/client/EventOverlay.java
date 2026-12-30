package com.yourname.radaraddon.eventplatform.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import static com.yourname.radaraddon.eventplatform.client.EventStyle.*;

final class EventOverlay {
    private final int[] times = new int[5], colors = new int[5];
    private final String[] feed = new String[5];
    private int noteTicks, bannerTicks, duration, accent, wrap;
    private String banner = "", heading = "", note = "";
    private List<FormattedCharSequence> lines = List.of();

    void reset() {
        java.util.Arrays.fill(times,0);
        noteTicks=bannerTicks=0;
    }

    void banner(CompoundTag packet) {
        banner=packet.getString("text");
        if (banner.isBlank()) return;
        switch (packet.getString("level")) {
            case "alert" -> { accent=RED; heading="紧急警报"; }
            case "warn" -> { accent=GOLD; heading="重要指令"; }
            default -> { accent=CYAN; heading="战术通告"; }
        }
        wrap=0;
        duration=bannerTicks=Mth.clamp(packet.getInt("seconds"),1,30)*20;
    }

    void kill(CompoundTag packet) {
        for (int i=4; i>0; i--) {
            feed[i]=feed[i-1]; colors[i]=colors[i-1]; times[i]=times[i-1];
        }
        feed[0]=packet.getString("text");
        colors[0]=tint(packet.getString("team"));
        times[0]=110;
    }

    void note(String message) {
        note=message;
        noteTicks=70;
    }

    void tick() {
        if (noteTicks>0) noteTicks--;
        if (bannerTicks>0) bannerTicks--;
        for (int i=0;i<times.length;i++) if (times[i]>0) times[i]--;
    }

    void draw(GuiGraphics g, Minecraft mc) {
        if (!EventClient.active() && bannerTicks<=0 && noteTicks<=0 && EventClient.redeploy<=0 && EventClient.service<=0) return;
        // Chat and the hotbar can leave depth even after their last batch has been submitted.
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0,0,410);
        try {
            content(g,mc);
            g.flush();
        } finally { g.pose().popPose(); }
    }

    private void content(GuiGraphics g, Minecraft mc) {
        int w=g.guiWidth(), h=g.guiHeight();
        Font f=mc.font;
        int scoreWidth=Mth.clamp(w/4,94,142);
        if (EventClient.active() && mc.screen==null) {
            int x=w-8-scoreWidth;
            box(g,x,8,scoreWidth,20,DARK,EDGE);
            g.fill(x+3,11,x+5,25,RED);
            g.fill(w-13,11,w-11,25,BLUE);
            int mid=x+scoreWidth/2;
            text(g,f,"红",x+9,14,RED);
            right(g,f,Integer.toString(EventClient.state().getInt("rscore")),mid-6,14,TEXT);
            g.fill(mid,13,mid+1,23,EDGE);
            text(g,f,Integer.toString(EventClient.state().getInt("bscore")),mid+6,14,TEXT);
            right(g,f,"蓝",w-17,14,BLUE);
            if (bannerTicks<=0 || w>=570) {
                for (int i=0;i<times.length;i++) if (times[i]>0) {
                    String s=fit(f,feed[i],Math.min(w/2-10,198));
                    int left=w-20-f.width(s), y=30+i*14;
                    int opacity=Math.min(255,15*times[i]);
                    g.fill(left,y,w-8,y+13,alpha(WELL,opacity*3/4));
                    g.fill(left,y,left+2,y+13,alpha(colors[i],opacity));
                    text(g,f,s,left+6,y+3,alpha(TEXT,opacity));
                }
            }
            if (EventClient.team().isEmpty() && EventClient.playerMode()) {
                String key=mc.options.keyPlayerList.getTranslatedKeyMessage().getString();
                String s="按 "+key+" 选择阵营";
                int sw=Math.min(w-12,f.width(s)+30), sy=sw+2*(scoreWidth+10)>w ? 34 : 9;
                if (sy>9 && bannerTicks>0) sy=Math.min(h-78,60+lines.size()*11);
                panel(g,(w-sw)/2,sy,sw,20);
                center(g,f,fit(f,s,sw-10),w/2,sy+6,TEXT);
            }
            EventClient.preview.hud(g,f,w,h);
        }
        top(g,f,w,h);
    }

    // The menu's title rail is reserved for messages. Never layer them over actions or edits.
    boolean hasHeader() { return bannerTicks>0 || noteTicks>0 || EventClient.redeploy>0 || EventClient.service>0; }

    boolean header(GuiGraphics g, Font f, int end) {
        if (EventClient.redeploy>0 || EventClient.service>0) {
            boolean re=EventClient.redeploy>0;
            int ticks=re ? EventClient.redeploy : EventClient.service, max=re ? 100 : 200;
            int tenths=Math.max(0,(max-ticks+1)/2);
            text(g,f,(re?"重部署":"返航整备")+"  "+tenths/10+"."+tenths%10+" 秒",11,15,re?GOLD:CYAN);
            progress(g,101,17,30,(double)ticks/max,re?GOLD:CYAN);
        }
        if (bannerTicks<=0 && noteTicks<=0) return false;
        boolean both=bannerTicks>0 && noteTicks>0;
        int x=141;
        if (bannerTicks>0) {
            int y=both ? 4 : 9;
            g.fill(x,y-1,x+2,y+9,accent);
            text(g,f,heading,x+7,y,accent);
            int bx=x+13+f.width(heading);
            text(g,f,fit(f,TacticalUiKit.readable(banner),end-bx),bx,y,TEXT);
        }
        if (noteTicks>0) {
            int y=both ? 15 : 9;
            g.fill(x,y-1,x+2,y+9,GOLD);
            text(g,f,fit(f,TacticalUiKit.readable(note),end-x-7),x+7,y,GOLD);
        }
        return true;
    }

    private void top(GuiGraphics g,Font f,int w,int h) {
        int elapsed=duration-bannerTicks;
        if (bannerTicks>0) {
            int width=Math.min(340,w-24);
            if (wrap!=width) {
                wrap=width;
                lines=f.split(Component.literal(banner),width-22);
            }
            int left=(w-width)/2, bh=23+lines.size()*11;
            int y=32-(int)(20*Math.pow(Math.max(0,1-elapsed/5f),2));
            int strength=(int)(255*Math.min(1,bannerTicks/10f));
            int pulse=accent==RED ? (int)(strength*(.78+.22*Math.sin(elapsed*.68))) : strength;
            g.pose().pushPose();
            g.pose().translate(0,0,320);
            box(g,left,y,width,bh,alpha(DARK,strength*9/10),alpha(accent,pulse));
            g.fill(left+3,y+3,left+6,y+bh-3,alpha(accent,pulse));
            center(g,f,heading,w/2,y+5,alpha(accent,strength));
            int top=y+17;
            for (var line:lines) {
                g.drawString(f,line,(w-f.width(line))/2,top,alpha(TEXT,strength),true);
                top+=11;
            }
            g.fill(left,y+bh-2,left+width*bannerTicks/duration,y+bh,alpha(accent,pulse));
            g.pose().popPose();
        }
        if (EventClient.redeploy>0 || EventClient.service>0) {
            boolean re=EventClient.redeploy>0;
            int ticks=re ? EventClient.redeploy : EventClient.service, max=re ? 100 : 200;
            int tenths=Math.max(0,(max-ticks+1)/2);
            String s=(re ? "重部署中" : "返航整备中  补弹与维修")+"  "+(tenths/10)+"."+(tenths%10)+" 秒"+(re ? "" : "  请保持静止");
            int bw=Math.min(w-24,f.width(s)+22), x=(w-bw)/2;
            int y=EventLayout.hudTop(h)-(EventClient.preview.active()?25:0);
            box(g,x,y,bw,21,DARK,EDGE);
            center(g,f,fit(f,s,bw-6),w/2,y+5,TEXT);
            progress(g,x+3,y+16,bw-6,(double)ticks/max,re ? GOLD : CYAN);
        }
        if (noteTicks>0) {
            String s=fit(f,note,w-26);
            int sw=f.width(s)+16, y=EventLayout.hudTop(h)+34;
            box(g,(w-sw)/2,y,sw,15,DARK,EDGE);
            center(g,f,s,w/2,y+4,GOLD);
        }
    }
}
