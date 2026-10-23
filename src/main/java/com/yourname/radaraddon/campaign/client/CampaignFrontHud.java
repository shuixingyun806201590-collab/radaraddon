package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 据点 HUD（用户 10-20）：控制区收缩/占领/夺回的提示条，以及靠近据点时的坚守面板
 * （进度、是否在据点内、下一波轰炸机 / 来袭、敌方工兵补给点与工兵着陆进度）。数据来自战役快照的 "sites"。
 */
public final class CampaignFrontHud {
    private CampaignFrontHud(){}
    private static String toast="";private static int toastColor=0xffffffff;private static long toastUntil,bombFlashUntil;

    /** 新快照到达：和上一份比较，状态变化出提示条，进度被扣出红闪。 */
    public static void onSnapshot(CompoundTag old,CompoundTag next){
        var mc=Minecraft.getInstance();if(mc.level==null)return;long t=mc.level.getGameTime();
        Map<Integer,CompoundTag> before=new HashMap<>();for(Tag a:old.getList("sites",10)){CompoundTag s=(CompoundTag)a;before.put(s.getInt("id"),s);}
        if(!old.contains("sites"))return; // first snapshot after login: no "news"
        for(Tag a:next.getList("sites",10)){
            CompoundTag s=(CompoundTag)a;CompoundTag was=before.get(s.getInt("id"));int st=s.getInt("state");
            if(was==null&&st==0)show("控制区收缩 · "+(s.getInt("zone")+1)+" 区出现据点 #"+s.getInt("id"),0xffffc94a,t);
            else if(was!=null&&was.getInt("state")!=st){
                if(st==1)show("据点 #"+s.getInt("id")+" 已占领 · 控制区进一步收缩",0xff58b7ff,t);
                else if(st==2&&was.getInt("state")==1)show("据点 #"+s.getInt("id")+" 被敌方工兵夺回 · 控制区恢复",0xffff6a5a,t);
                else if(st==2)show("据点 #"+s.getInt("id")+" 无人坚守 · 控制区恢复",0xffb0b6bd,t);
            }
            else if(was!=null&&st==0&&s.getLong("hold")<was.getLong("hold"))bombFlashUntil=t+30;
            if(was!=null&&st==1&&!was.getBoolean("depot")&&s.getBoolean("depot"))show("敌方建立了工兵补给点 · 准备夺回据点 #"+s.getInt("id"),0xffff6a5a,t);
        }
    }
    private static void show(String text,int color,long t){toast=text;toastColor=color;toastUntil=t+120;}

    /** Lowest GUI y drawn this frame (0 = nothing): the kill notice stacks below the stronghold panel. */
    static int bottom;
    public static void render(GuiGraphics g,int w,int h){
        bottom=0;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.options.hideGui)return;
        if(!CampaignClient.state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        long t=mc.level.getGameTime();Font font=mc.font;int y=34;
        if(t<toastUntil&&!toast.isEmpty()){int tw=font.width(toast)+16;g.fill(w/2-tw/2,y,w/2+tw/2,y+14,0xcc0b1218);g.fill(w/2-tw/2,y+13,w/2+tw/2,y+14,toastColor);g.drawCenteredString(font,toast,w/2,y+3,toastColor);y+=20;bottom=y;}
        if(ContestHud.active())return; // the contest wave bar (H2) replaces this panel
        CompoundTag site=nearest(mc.player.getX(),mc.player.getZ());if(site==null)return;
        double range=CampaignClient.state.getDouble("captureRadius"),dist=Math.hypot(mc.player.getX()-site.getDouble("x"),mc.player.getZ()-site.getDouble("z"));
        long elapsed=Math.max(0,t-CampaignClient.received);int st=site.getInt("state");boolean inside=dist<=range;
        int pw=232,x=w/2-pw/2,lines=st==0?3:2+(site.getBoolean("engineer")?1:0);
        boolean flash=t<bombFlashUntil&&(t/4)%2==0;
        g.fill(x,y,x+pw,y+15+lines*11+(st==0?8:0),flash?0xcc4a0d0d:0xb80b1218);bottom=y+15+lines*11+(st==0?8:0);
        int head=st==0?0xffffc94a:0xff58b7ff;
        g.drawString(font,"据点 #"+site.getInt("id")+" · "+(st==0?"争夺中":"已占领")+(site.getBoolean("fast")?" [测试]":""),x+6,y+4,head,false);
        String where=inside?"§a在据点内":"§7距据点 "+(int)Math.max(0,dist-range)+" 格";g.drawString(font,where,x+pw-6-font.width(where),y+4,0xffffffff,false);
        int ly=y+16;
        if(st==0){
            long hold=site.getLong("hold")+(inside?elapsed:0),need=Math.max(1,site.getLong("need"));double f=Math.min(1,hold/(double)need);
            g.fill(x+6,ly,x+pw-6,ly+6,0xff1d2a33);g.fill(x+6,ly,x+6+(int)((pw-12)*f),ly+6,flash?0xffff5a4a:0xffffc94a);ly+=9;
            g.drawString(font,"坚守 "+time(hold)+" / "+time(need)+(inside?"":"  §7（无人坚守，进度暂停）"),x+6,ly,0xffe1e8e9,false);ly+=11;
            String wave=site.getBoolean("waveUp")?"§c敌方轰炸机编队来袭！升空拦截":"§7下一波轰炸机 "+time(Math.max(0,site.getLong("wave")-elapsed));
            g.drawString(font,wave,x+6,ly,0xffffffff,false);
        }else{
            long due=site.getLong("depotDue");
            String depot=site.getBoolean("depot")?"§c敌方工兵补给点已建立（摧毁它可阻止夺回）":due>=0?"§e敌方工兵补给点 "+time(Math.max(0,due-elapsed))+" 后建立":"§7本区没有敌方工兵补给点";
            g.drawString(font,depot,x+6,ly,0xffffffff,false);ly+=11;
            if(site.getBoolean("engineer")){long landing=site.getLong("landing"),landNeed=Math.max(1,site.getLong("landNeed"));
                g.drawString(font,landing>0?"§c敌方工兵正在着陆 "+time(landing)+" / "+time(landNeed)+" — 回到据点阻止":"§c敌方工兵直升机来袭 — 击落它或守在据点内",x+6,ly,0xffffffff,false);ly+=11;}
            g.drawString(font,"§7有人在据点内时工兵无法着陆夺回",x+6,ly,0xffffffff,false);
        }
    }
    /** 最近的活动据点（玩家在坚守半径外 1000 格内才显示面板）。 */
    private static CompoundTag nearest(double px,double pz){
        CompoundTag best=null;double bestD=Double.MAX_VALUE,range=CampaignClient.state.getDouble("captureRadius")+1000;
        for(Tag a:CampaignClient.state.getList("sites",10)){CompoundTag s=(CompoundTag)a;if(s.getInt("state")>1)continue;double dd=Math.hypot(px-s.getDouble("x"),pz-s.getDouble("z"));if(dd<=range&&dd<bestD){bestD=dd;best=s;}}
        return best;
    }
    private static String time(long ticks){long s=Math.max(0,ticks/20);return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
}
