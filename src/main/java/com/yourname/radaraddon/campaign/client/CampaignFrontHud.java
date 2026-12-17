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
 * 据点波次防守 HUD（用户 10-23，任务卡 H1–H11）。数据来自战役快照的 "sites"（CampaignSiegeView）；只在争夺中据点 8 km 内显示。
 * 上方：横幅（H1/H5/H7/H9/H10）与波次条（H2）；右上：栏位面板（H3）；右侧：支线任务卡（H8）；屏幕边缘：来袭箭头（H4）；
 * 中央：运输机悬停投放环（H6）、无人警告（H7）、结果大字（H11）。
 */
public final class CampaignFrontHud {
    private CampaignFrontHud(){}
    static final String[] NAMES={"FOX2","FOX3","机炮直升机","AGM直升机","炸弹轰炸机","AGM轰炸机","反辐射轰炸机","精确制导轰炸机","运输直升机","轰炸机编队","护航战斗机"};
    static final String[] SHORT={"F2","F3","直","直A","炸","炸A","反辐","精导","攻","攻S","火直","防直","低炸","JD"};
    private static String toast="";private static int toastColor=0xffffffff;private static long toastUntil;
    private static String big="",bigSub="";private static int bigColor;private static long bigUntil;
    private static long waveFlashUntil,extendFlashUntil,blockedUntil;

    /** 新快照到达：和上一份比较出横幅、闪烁与结果画面。 */
    public static void onSnapshot(CompoundTag old,CompoundTag next){
        var mc=Minecraft.getInstance();if(mc.level==null)return;long t=mc.level.getGameTime();
        if(!old.contains("sites")){contestSync(next);return;} // first snapshot after login: no "news"
        Map<Integer,CompoundTag> before=new HashMap<>();for(Tag a:old.getList("sites",10)){CompoundTag s=(CompoundTag)a;before.put(s.getInt("id"),s);}
        for(Tag a:next.getList("sites",10)){
            CompoundTag s=(CompoundTag)a,was=before.get(s.getInt("id"));int st=s.getInt("state"),ph=s.getInt("phase");String tag="据点 #"+s.getInt("id");
            boolean hud=mc.player!=null&&Math.hypot(mc.player.getX()-s.getDouble("x"),mc.player.getZ()-s.getDouble("z"))<=HUD_RANGE; // the contest HUD and its cut-ins only near the site (toasts go to everyone)
            if(st==0&&(was==null||was.getInt("state")!=0)){show(tag+" 争夺开始 · 第 1 波",0xffffc94a,t,60);waveFlashUntil=t+60;
                if(hud){ContestHud.open(s.getInt("id"),sec(s.getLong("waveLeft")));ContestHud.frontline();ContestVoice.say(ContestVoice.OPEN);}continue;} // H1 banner, then the first wave's cut-in
            if(was==null)continue;int wst=was.getInt("state"),wph=was.getInt("phase");
            NukeIntercept.onSite(was,s,hud); // CZ-1: the nuke-intercept cut-ins and siren on its state changes
            if(st==1&&wst==0){show("据点占领 · "+tag+" · "+Math.max(1,s.getInt("waves"))+" 波全部守住"+pay(s),0xff58b7ff,t,140);if(hud){ContestHud.close();ContestHud.won(s.contains("pay")?s.getInt("pay"):0);ContestVoice.say(ContestVoice.WON);}continue;} // the contest-won cut-in in place of the big title
            if(st!=0||wst!=0)continue;
            boolean nuked=s.contains("nk")&&s.getCompound("nk").getInt("s")==NukeIntercept.FAILED;
            if(ph==2&&wph!=2&&nuked){show("核打击 · "+tag+" 争夺失败 · 敌方 PAC 系统 "+time(s.getLong("repairLeft"))+" 后重建",0xffff5a4a,t,160);if(hud)ContestHud.close();continue;} // NukeInterceptCut plays the failure
            if(ph==2&&wph!=2){show("据点失守 · "+tag+" · 敌方节点武器修复后无敌 10:00",0xffff5a4a,t,140);if(hud){ContestHud.close();ContestHud.lost();ContestVoice.say(ContestVoice.LOST);}continue;}
            // A failed side mission and the next wave arrive in one snapshot: the budget cut-in goes first, then the wave's.
            boolean failed=s.getInt("failures")>was.getInt("failures");
            if(failed){show("支线失败 · "+s.getString("penalty"),0xffff5a4a,t,100);
                if(hud)ContestVoice.say(ContestVoice.WAVE2); // "开始第二波或者支线失败"
                if(hud)ContestHud.budget(Math.max(0,s.getInt("airCap")-was.getInt("airCap")),Math.max(0,s.getInt("bomberCap")-was.getInt("bomberCap")));}
            if(s.getInt("wave")>was.getInt("wave")){show(tag+" 第 "+s.getInt("wave")+" 波开始 · 回到节点",0xffff8a5a,t,80);waveFlashUntil=t+60;
                int wave=s.getInt("wave");if(hud){ContestHud.resume(s.getInt("id"),wave,sec(s.getLong("waveLeft"))); // THREAT LEVEL n, then the wave's cut-in
                if(wave==2)ContestHud.strike();else if(wave==3)ContestHud.arm();else if(wave>=5)ContestHud.nuclear();
                // The voice: the wave's own line ("战局烈度升级（下一波）" was said when the last wave was held); after a failed side mission
                // its "第二波或支线失败" line already said wave 2.
                if(!(failed&&wave==2))ContestVoice.say(wave>=5?ContestVoice.WAVE5:wave==4?ContestVoice.WAVE4:wave==3?ContestVoice.WAVE3:ContestVoice.WAVE2);}}
            if(ph==1&&wph==0){show("第 "+was.getInt("wave")+" 波守住"+pay(s)+(s.contains("nk")?" · 支线：拦截敌方核弹机":s.getList("side",10).isEmpty()?"":mlrs(s)?" · 支线：摧毁敌方火箭炮":" · 支线开始"),s.contains("nk")?0xffff5a4a:0xff7ee07e,t,100);
                if(hud)ContestVoice.say(ContestVoice.LEVEL_UP); // a wave held: "战局烈度升级（下一波）" (user 10-24: after a round, not at the next wave's start)
                if(hud&&!s.getList("side",10).isEmpty()){if(mlrs(s))ContestHud.mlrs(s.getList("side",10).size(),sec(s.getLong("sideLeft"))); // the Smerch battery (user 10-26)
                    else ContestHud.warZone(s.getList("side",10).size(),sec(s.getLong("sideLeft")));}} // the rally point = the side mission's air-defence zones
            if(ph==1&&!was.getList("side",10).isEmpty()&&s.getList("side",10).isEmpty()){show(mlrs(was)?"支线完成 · 敌方火箭炮营全部摧毁":"支线完成 · 轰炸战区全部摧毁",0xff7ee07e,t,80);if(hud)ContestHud.setback();}
            if(s.getLong("waveLeft")>was.getLong("waveLeft")+40&&was.getLong("waveLeft")>=0){show("编队投弹成功 · 本波 +"+time(s.getLong("extend")),0xffff5a4a,t,50);extendFlashUntil=t+40;
                if(hud){ContestHud.extend(sec(s.getLong("extend")));ContestHud.raid();}} // H5: the bombers over the site
            if(hud&&ph==0&&s.getLong("emptyLeft")>=0&&was.getLong("emptyLeft")<0)ContestVoice.say(ContestVoice.NODE_EMPTY); // nobody left in the node: the grace countdown starts
            if(hud&&ph==0)dispatch(was,s); // a new unit heading for the site
            if(was.getBoolean("transport")&&!s.getBoolean("transport")&&ph!=2){if(was.getLong("hover")>0)blockedUntil=t+40;show("运输直升机被击落 · 投放阻止",0xff7ee07e,t,60);}
        }
        contestSync(next);
    }
    /**
     * The contest HUD (ContestHud: wave clock, threat level, cut-ins) follows the contested site nearest the player: on in its wave phase
     * (back on without the banner after a side mission or a login mid-contest), off in the side mission and repair; the clock put right
     * when it drifts.
     */
    private static void contestSync(CompoundTag next){
        var p=Minecraft.getInstance().player;if(p==null)return;
        CompoundTag s=pick(next.getList("sites",10),p.getX(),p.getZ());
        NukeIntercept.follow(s); // the nuke-intercept HUD follows the same site, in the side mission and the repair too
        if(s==null||s.getInt("phase")!=0){ContestHud.close();return;}
        long left=s.getLong("waveLeft");
        ContestHud.endTransport(left<0); // the end transport is out: --:-- (its own bar below says so)
        if(!ContestHud.active())ContestHud.resume(s.getInt("id"),Math.max(1,s.getInt("wave")),sec(left));
        else if(left>=0)ContestHud.syncClock(sec(left));
        incoming(s);
    }
    /** Inbound groups by ContestIncoming kind: last count and centroid, for the show window and a velocity estimate. */
    private static final int[] IN_COUNT=new int[4];
    private static final double[][] IN_LAST=new double[4][];
    private static double showUntil=-99,nextShow=-99;
    static final double SHOW_NEW=6,SHOW_AGAIN=5,SHOW_EVERY=120;
    /**
     * H4 inbound markers through ContestHud's edge markers (caret, silhouette, lock brackets, code ×n, distance, type), one per kind with its
     * count, instead of a label per aircraft that piled up into an unreadable heap (user 10-24: "美化一下，不要一直显示，过几分钟显示几秒"):
     * shown SHOW_NEW s when a new group appears, then SHOW_AGAIN s every SHOW_EVERY s while anything is inbound.
     */
    private static void incoming(CompoundTag s){
        double now=ContestHud.now();int[] n=new int[4];double[][] c=new double[4][3];
        if(s.getInt("phase")==0)for(Tag a:s.getList("inbound",10)){CompoundTag r=(CompoundTag)a;int k=kindOf(r.getInt("k"));if(k<0)continue;
            n[k]++;c[k][0]+=r.getDouble("px");c[k][1]+=r.getDouble("pz");}
        boolean fresh=false,any=false;
        for(int k=0;k<4;k++){if(n[k]>IN_COUNT[k])fresh=true;if(n[k]>0)any=true;}
        if(fresh){showUntil=now+SHOW_NEW;nextShow=now+SHOW_EVERY;}
        else if(any&&now>=nextShow){showUntil=now+SHOW_AGAIN;nextShow=now+SHOW_EVERY;}
        for(int k=0;k<4;k++){
            if(n[k]==0){if(IN_COUNT[k]>0)ContestHud.incomingGone(k);IN_COUNT[k]=0;IN_LAST[k]=null;continue;} // CZ-3: nothing real of this kind any more: the arrow goes at once
            double x=c[k][0]/n[k],z=c[k][1]/n[k],vx=0,vz=0;double[] p=IN_LAST[k];
            if(p!=null&&now-p[2]>.2&&now-p[2]<5){vx=(x-p[0])/(now-p[2]);vz=(z-p[1])/(now-p[2]);}
            IN_LAST[k]=new double[]{x,z,now};IN_COUNT[k]=n[k];
            if(now<showUntil)ContestHud.incoming(k,n[k],x,z,vx,vz,Math.max(1.5,showUntil-now));
        }
    }
    /**
     * Snapshot inbound code -> ContestIncoming kind: slot fighters, the attack jets (8, 9, 12, 13: jets whatever slot they take) and escorts;
     * helicopters; slot bombers and the formation; the transport. The nuke bomber (103) has its own marker (NukeInterceptHud).
     */
    static int kindOf(int code){return code==0||code==1||code==8||code==9||code==12||code==13||code==102?ContestIncoming.FIGHTER:code==2||code==3||code==10||code==11?ContestIncoming.HELI
            :code>=4&&code<=7||code==101?ContestIncoming.BOMBER:code==100?ContestIncoming.TRANSPORT:-1;}
    /** Voice kind of an inbound code: 0 air (fighters, attack jets, escorts), 1 helicopters (slot helicopters, the transport), 2 tactical (slot bombers, the formation). */
    static int voiceKind(int k){return k==0||k==1||k==8||k==9||k==12||k==13||k==102?0:k==2||k==3||k==10||k==11||k==100?1:k>=4&&k<=7||k==101?2:-1;}
    /** Units already announced (snapshot row "u" = the unit's contact number). */
    private static final java.util.Set<Long> ANNOUNCED=new java.util.HashSet<>();
    /**
     * The dispatch line once per unit that newly heads for the site. It used to compare counts per kind: an escort whose task flips
     * ENGAGE/PATROL drops off the inbound list and comes back, and "派遣空中单位" was said again every 45 s with nothing new coming (10-24).
     */
    private static void dispatch(CompoundTag was,CompoundTag s){
        java.util.Set<Long> before=new java.util.HashSet<>();for(Tag a:was.getList("inbound",10))before.add(((CompoundTag)a).getLong("u"));
        boolean[] fresh=new boolean[3];
        for(Tag a:s.getList("inbound",10)){CompoundTag r=(CompoundTag)a;int k=voiceKind(r.getInt("k"));long id=r.getLong("u");
            if(k<0||!ANNOUNCED.add(id)||before.contains(id))continue;fresh[k]=true;}
        if(ANNOUNCED.size()>512)ANNOUNCED.clear();
        for(int k=0;k<3;k++)if(fresh[k])ContestVoice.say(k==0?ContestVoice.AIR:k==1?ContestVoice.HELI:ContestVoice.TACTICAL);
    }
    private static int sec(long ticks){return (int)Math.max(0,ticks/20);}
    private static String pay(CompoundTag s){return s.contains("pay")?" · 你分得 "+s.getInt("pay")+" 券":"";}
    private static void show(String text,int color,long t,int ticks){toast=text;toastColor=color;toastUntil=t+ticks;}
    private static void big(String text,String sub,int color,long t){big=text;bigSub=sub;bigColor=color;bigUntil=t+100;}

    /** Lowest GUI y drawn this frame (0 = nothing): the kill notice stacks below. */
    static int bottom;
    public static void render(GuiGraphics g,int w,int h){
        bottom=0;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.options.hideGui)return;
        if(!CampaignClient.state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        long t=mc.level.getGameTime();Font font=mc.font;int y=AirOverlay.hud(g,w);
        CompoundTag site=current(mc.player.getX(),mc.player.getZ());
        long elapsed=Math.max(0,t-CampaignClient.received);
        if(ContestHud.active())y=34; // the contest wave clock and threat stars sit on top (ContestHud)
        if(NukeIntercept.showing())y=Math.max(y,(int)(NukeInterceptHud.PANEL_Y+NukeInterceptHud.PANEL_H)+6); // toasts below the nuke-intercept panel
        if(site!=null){if((!ContestHud.active()||site.getLong("waveLeft")<0)&&!NukeIntercept.showing())y=waveBar(g,font,site,w,y,t,elapsed); // its own bar: side mission, repair, the end transport out (the nuke panel has the top centre)
            slotPanel(g,font,site,w,t,elapsed);sideCard(g,font,site,w,h,mc.player.getX(),mc.player.getZ(),elapsed);
            centre(g,font,site,w,h,t,elapsed,mc.player.getX(),mc.player.getZ());}
        if(t<toastUntil&&!toast.isEmpty()){int tw=font.width(toast)+16;g.fill(w/2-tw/2,y,w/2+tw/2,y+14,0xcc0b1218);g.fill(w/2-tw/2,y+13,w/2+tw/2,y+14,toastColor);g.drawCenteredString(font,toast,w/2,y+3,toastColor);y+=18;}
        bottom=y;
        if(t<bigUntil){float a=Math.min(1,(bigUntil-t)/20f);int alpha=((int)(a*255)<<24);
            g.pose().pushPose();g.pose().translate(w/2f,h*.32f,0);g.pose().scale(3,3,1);g.drawCenteredString(font,big,0,0,(bigColor&0xffffff)|alpha);g.pose().popPose();
            g.drawCenteredString(font,bigSub,w/2,(int)(h*.32f)+30,0xffffff|alpha);}
    }

    /** H2：5 格等级 + 本波剩余（或支线/修复），升波闪烁、延长时数字跳动。半透明，压在屏幕顶边不挡准星。 */
    private static int waveBar(GuiGraphics g,Font font,CompoundTag s,int w,int y,long t,long elapsed){
        int waves=Math.max(1,s.getInt("waves")),wave=s.getInt("wave"),ph=s.getInt("phase"),cell=14,gap=3,bw=waves*cell+(waves-1)*gap,x0=w/2-bw/2;
        boolean flash=t<waveFlashUntil&&(t/5)%2==0;
        for(int i=0;i<waves;i++){int x=x0+i*(cell+gap),col=i<wave-1?0xff7ee07e:i==wave-1?(flash?0xffffffff:0xffff8a5a):0x553a4650;g.fill(x,y,x+cell,y+5,col);}
        String text;
        if(ph==2){text="§c据点失守 · 节点 "+time(Math.max(0,s.getLong("repairLeft")-elapsed))+" 后修复";}
        else if(ph==1){text="§e第 "+wave+" 波已守住 · 支线 "+time(Math.max(0,s.getLong("sideLeft")-elapsed));}
        else{long left=s.getLong("waveLeft");text="§f第 "+wave+"/"+waves+" 波 · "+(left<0?"§c结尾运输机已出动":"结尾运输机 "+time(Math.max(0,left-elapsed)));}
        int ty=y+8;boolean bump=t<extendFlashUntil;
        g.pose().pushPose();float k=bump?1.15f:1f;g.pose().translate(w/2f,ty,0);g.pose().scale(k,k,1);
        int tw=font.width(text);g.fill(-tw/2-4,-2,tw/2+4,10,0x880b1218);g.drawString(font,text,-tw/2,0,0xffffffff,false);g.pose().popPose();
        return ty+16;
    }
    /** H3：空中/轰炸机栏位（在场机种或冷却），支线失败加出来的栏位标红边。 */
    private static void slotPanel(GuiGraphics g,Font font,CompoundTag s,int w,long t,long elapsed){
        if(s.getInt("phase")!=0)return;
        int air=s.getInt("airCap"),bomb=s.getInt("bomberCap"),fails=s.getInt("failures"),x=w-118,y=6;
        g.fill(x-4,y-3,w-4,y+30,0x880b1218);
        row(g,font,s,false,air,fails>0?air-2:0,x,y,elapsed);row(g,font,s,true,bomb,fails>0?bomb-1:0,x,y+15,elapsed);
    }
    private static void row(GuiGraphics g,Font font,CompoundTag s,boolean bomber,int cap,int extra,int x,int y,long elapsed){
        g.drawString(font,bomber?"轰炸":"空中",x,y+3,0xffb0b6bd,false);int cx=x+26;
        java.util.List<String> flying=new java.util.ArrayList<>();for(Tag a:s.getList("slots",10)){CompoundTag r=(CompoundTag)a;if(r.getBoolean("b")==bomber)flying.add(SHORT[Math.max(0,Math.min(SHORT.length-1,r.getInt("k")))]);}
        long next=-1;for(Tag a:s.getList("cds",10)){CompoundTag r=(CompoundTag)a;if(r.getBoolean("b")!=bomber)continue;long left=Math.max(0,r.getLong("left")-elapsed);if(next<0||left<next)next=left;}
        for(int i=0;i<Math.min(cap,6);i++){int bx=cx+i*15;boolean red=i>=cap-extra;
            g.fill(bx,y,bx+13,y+12,red?0xffaa3a2a:0xff3a4650);g.fill(bx+1,y+1,bx+12,y+11,0xff141c22);
            if(i<flying.size())g.drawCenteredString(font,flying.get(i),bx+7,y+2,0xffff7864);
            else if(next>0){double f=1-Math.min(1,next/(20*360.0));g.fill(bx+1,y+11-(int)(10*f),bx+12,y+11,0x6658b7ff);}}
        if(next>0&&flying.size()<cap)g.drawString(font,time(next),cx+Math.min(cap,6)*15+2,y+3,0xff8a9aa5,false);
    }
    /** The side mission in the snapshot is the MLRS battery (sideKind 1, CampaignMlrs), not the rally point's zones. */
    static boolean mlrs(CompoundTag s){return s.getInt("sideKind")==1;}
    /** H8：支线任务卡（倒计时 + 每个战区/每辆火箭炮：道尔标注、距离、已摧毁打勾）。 */
    private static void sideCard(GuiGraphics g,Font font,CompoundTag s,int w,int h,double px,double pz,long elapsed){
        if(s.getInt("phase")!=1||s.getList("side",10).isEmpty())return;
        int x=w-150,y=h/3,n=s.getList("side",10).size();g.fill(x-4,y-4,w-4,y+16+n*11,0xb80b1218);
        boolean mlrs=mlrs(s);
        g.drawString(font,(mlrs?"§c支线 · 摧毁敌方火箭炮  §f":"§e支线 · 摧毁轰炸战区  §f")+time(Math.max(0,s.getLong("sideLeft")-elapsed)),x,y,0xffffffff,false);int ly=y+13;
        int k=0;for(Tag a:s.getList("side",10)){CompoundTag r=(CompoundTag)a;boolean done=!r.getBoolean("alive");double dist=Math.hypot(px-r.getDouble("x"),pz-r.getDouble("z"));k++;
            float hp=r.contains("hp")?r.getFloat("hp"):-1f; // 10-25: hits now show as the zone's HP going down
            g.drawString(font,(done?"§a✔ ":"§c□ ")+(mlrs?"龙卷风 ":"战区 ")+k+(done?"":"  §7"+String.format(Locale.ROOT,"%.1f km",dist/1000)+(hp>=0?"  §6"+Math.round(hp*100)+"%":"")),x,ly,0xffffffff,false);ly+=11;}
    }
    /** H6 运输机悬停投放环、H7 节点无人警告、W5 失守后的修复/无敌提示。 */
    private static void centre(GuiGraphics g,Font font,CompoundTag s,int w,int h,long t,long elapsed,double px,double pz){
        long hover=s.getLong("hover"),need=Math.max(1,s.getLong("hoverNeed"));
        if(s.getBoolean("transport")&&hover>0){double f=Math.min(1,(hover+Math.min(elapsed,20))/(double)need);ring(g,w/2,(int)(h*.62),18,f,0xffffd23a);
            g.drawCenteredString(font,"§e物资投放中 "+time(Math.max(0,need-hover-elapsed))+" — 击落运输直升机",w/2,(int)(h*.62)+24,0xffffffff);}
        else if(t<blockedUntil){g.drawCenteredString(font,"§a投放阻止",w/2,(int)(h*.62),0xffffffff);}
        long empty=s.getLong("emptyLeft"),grace=s.getLong("grace");
        if(empty>=0){long left=Math.max(0,empty-elapsed);
            if(left<=grace){if((t/6)%2==0){int c=0x88ff3a2a;g.fill(0,0,w,3,c);g.fill(0,h-3,w,h,c);g.fill(0,0,3,h,c);g.fill(w-3,0,w,h,c);}
                g.drawCenteredString(font,"§c节点内无人！返回据点 "+time(left),w/2,(int)(h*.70),0xffffffff);}
            else g.drawCenteredString(font,"§7返回节点坚守（"+time(left-grace)+" 后开始计时）",w/2,(int)(h*.70),0xffffffff);}
    }
    private static void ring(GuiGraphics g,int cx,int cy,int r,double f,int col){
        int n=48;for(int i=0;i<n;i++){double a=-Math.PI/2+2*Math.PI*i/n;int x=cx+(int)Math.round(Math.cos(a)*r),y=cy+(int)Math.round(Math.sin(a)*r);g.fill(x-1,y-1,x+2,y+2,i<f*n?col:0x553a4650);}
    }
    /** 争夺中、8 km 内最近的据点。 */
    private static CompoundTag current(double px,double pz){return pick(CampaignClient.state.getList("sites",10),px,pz);}
    static final double HUD_RANGE=8000;
    /** The contested site this player's HUD follows: the nearest within HUD_RANGE, one still fighting before one under repair (a lost site's 5-minute repair must not hide the queued site that opened next to it). */
    private static CompoundTag pick(net.minecraft.nbt.ListTag sites,double px,double pz){
        CompoundTag best=null;double bestD=0;
        for(Tag a:sites){CompoundTag s=(CompoundTag)a;if(s.getInt("state")!=0)continue;double dd=Math.hypot(px-s.getDouble("x"),pz-s.getDouble("z"));if(dd>HUD_RANGE)continue;
            boolean rep=s.getInt("phase")==2,bestRep=best!=null&&best.getInt("phase")==2;
            if(best==null||bestRep&&!rep||rep==bestRep&&dd<bestD){best=s;bestD=dd;}}
        return best;
    }
    static String time(long ticks){long s=Math.max(0,ticks/20);return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
}
