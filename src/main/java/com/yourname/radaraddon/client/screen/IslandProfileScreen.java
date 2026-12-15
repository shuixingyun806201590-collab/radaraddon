package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.network.IslandProfilePacket;
import com.yourname.radaraddon.vs2.IslandProfileRow;
import com.yourname.radaraddon.vs2.IslandRanking;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.*;

public final class IslandProfileScreen extends Screen {
    private static final String[] MODES={"单次最慢","平均耗时","施力耗时"};
    private static final String[] VIEWS={"趋势","地图","明细","来源"};
    private static final int PALE=0xff90b69b, HOT=0xffffbf45;
    private IslandProfilePacket data;
    private List<IslandProfileRow> rows;
    private final Map<Long,Vec3> points=new HashMap<>();
    private final Map<Long,String> costs=new HashMap<>();
    private long pinned, mapHover;
    private int sourceOffset,zoom,mode,view,offset,age,x,y,w,h,split,rowH,start,end,mx,my;
    private Button locate,highlight,heat;
    private boolean showingHeat;
    private String tip;
    private IslandProfileScreen(IslandProfilePacket p) {
        super(Component.literal("物理诊断 · 结构耗时"));
        update(p);
    }
    public static void accept(IslandProfilePacket p) {
        Minecraft mc=Minecraft.getInstance();
        if(mc.screen instanceof IslandProfileScreen screen) screen.update(p);
        else if(p.open()) mc.setScreen(new IslandProfileScreen(p));
    }
    private void update(IslandProfilePacket p) {
        if(p.open() && p!=data) pinned=p.focus();
        data=p;
        rows=IslandRanking.sorted(p.rows(),mode);
        points.clear();
        costs.clear();
        for(var r:rows) {
            costs.put(r.id(),ms(value(r)));
            // Dimension and rounded XYZ are supplied by the existing profile packet.
            String[] fields=r.location().split("\\s+");
            if(fields.length==4) try {
                points.put(r.id(),new Vec3(Integer.parseInt(fields[1]),Integer.parseInt(fields[2]),Integer.parseInt(fields[3])));
            } catch(NumberFormatException ignored) { /* location unavailable */ }
        }
    }
    private float value(IslandProfileRow r) { return IslandRanking.value(r,mode); }
    private static String ms(float v) {
        return v<0?"无数据":v>0 && v<0.001f?"<0.001 ms":String.format(Locale.ROOT,"%.3f ms",v);
    }
    private IslandProfileRow leader() { return rows.isEmpty() || value(rows.get(0))<0 ? null : rows.get(0); }
    private IslandProfileRow current() {
        if(pinned==0) return leader();
        for(var r:rows) if(r.id()==pinned) return r;
        return null;
    }
    private boolean shared(IslandProfileRow r) {
        return mode!=2 && r.samples()>0 && (mode==0 ? !r.membership().startsWith("独立岛") : r.solo()<r.samples());
    }
    private String kind(IslandProfileRow r) {
        if(value(r)<0) return "待测";
        return mode==2?"施力":shared(r)?"整组":"单船";
    }
    private static String identity(IslandProfileRow r) { return "#"+r.id()+"  "+r.name(); }
    private static String location(IslandProfileRow r) {
        return r.location().replace("overworld  ","主世界  ").replace("the_nether  ","下界  ").replace("the_end  ","末地  ");
    }
    private void run(String command) {
        if(minecraft!=null && minecraft.player!=null) minecraft.player.connection.sendCommand("vsphys "+command);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if(++age%60==0) run("profile watch"); }
    private void follow() { if(view==3) view=0; pinned=0; offset=0; zoom=0; }
    private void sort(int i) {
        mode=i;
        update(data);
        offset=0;
    }
    @Override protected void init() {
        w=Math.min(550,width-8); h=Math.min(302,height-8);
        x=(width-w)/2; y=(height-h)/2;
        split=x+w*44/100;
        start=y+96; end=y+h-43;
        rowH=h<254?22:25;
        int unit=(w-16)/5;
        for(int i=0;i<3;i++) {
            int n=i;
            addRenderableWidget(new SelectableButton(x+8+i*unit,y+23,unit-2,16,Component.literal(MODES[i]),
                    b->sort(n),()->mode==n));
        }
        addRenderableWidget(new SelectableButton(x+8+3*unit,y+23,unit-2,16,Component.literal(w<360?"跟随":"跟随第一"),
                b->follow(),()->pinned==0));
        addRenderableWidget(new StyledButton(x+8+4*unit,y+23,w-16-4*unit,16,Component.literal("诊断台"),b->run("gui")));
        int right=split+3,tab=(x+w-8-right)/VIEWS.length;
        for(int i=0;i<VIEWS.length;i++) {
            int n=i;
            addRenderableWidget(new SelectableButton(right+i*tab,y+78,tab-2,15,Component.literal(VIEWS[i]),
                    b->openView(n),()->view==n));
        }
        int u=(w-16)/7;
        showingHeat=IslandHeatOverlay.active();
        String[] names={"整船高亮",heatLabel(),"传送","导出","调度开","调度关","退出"};
        if(w<370) names[0]="整船";
        for(int i=0;i<names.length;i++) {
            int n=i;
            Button.OnPress press=b->action(n);
            int bx=x+8+i*u,by=y+h-23;
            if(i==1) {
                heat=addRenderableWidget(new SelectableButton(bx,by,u-2,16,Component.literal(names[i]),press,
                        IslandHeatOverlay::active));
                continue;
            }
            Button btn=i==0 || i==6 ? new PrimaryButton(bx,by,u-2,16,Component.literal(names[i]),press)
                    :new StyledButton(bx,by,u-2,16,Component.literal(names[i]),press);
            addRenderableWidget(btn);
            if(i==0) highlight=btn;
            if(i==2) locate=btn;
        }
    }
    private String heatLabel() {
        return showingHeat?"关热点":w<370?"热点":"方块热点";
    }
    private void openView(int n) {
        sourceOffset=0;
        view=n;
        if(n!=3) return;
        var r=current();
        if(r!=null) {
            pinned=r.id();
            run("profile trace "+pinned);
        }
    }
    private void action(int n) {
        var r=current();
        switch(n) {
            case 0 -> { if(r!=null){ IslandHighlight.show(r,rows,leader()); onClose(); } }
            case 2 -> { if(r!=null){ run("locate "+r.id()); onClose(); } }
            case 3 -> run("export");
            case 4 -> run("lod on");
            case 5 -> run("lod off");
            case 6 -> onClose();
            case 1 -> {
                if(IslandHeatOverlay.active()) IslandHeatOverlay.clear();
                else if(r!=null) {
                    run("profile heat "+r.id()+" "+IslandHeatOverlay.begin(r.id()));
                    onClose();
                }
            }
        }
    }
    private boolean in(int l,int t,int width,int height) { return mx>=l && mx<l+width && my>=t && my<t+height; }
    private void line(GuiGraphics g,String s,int l,int t,int span,int color) {
        if(span<8) return;
        if(font.width(s)>span) {
            if(in(l,t-1,span,11)) tip=s;
            s=font.plainSubstrByWidth(s,span-font.width("…"))+"…";
        }
        g.drawString(font,s,l,t,color,false);
    }
    private int visible() { return Math.max(1,(end-start)/rowH); }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float pt) {
        mx=mouseX; my=mouseY; tip=null; mapHover=0;
        renderBackground(g);
        drawWindow(g,x,y,w,h);
        int cx=x+8;
        cx+=drawChip(g,font,"耗时",cx,y+4,C_GREEN)+4;
        cx+=drawChip(g,font,"榜内 "+rows.size(),cx,y+4,C_GREEN)+5;
        String brand="PHYS DIAG";
        int bx=x+w-8-font.width(brand);
        line(g,data.summary(),cx,y+6,bx-cx-5,C_TEXT);
        g.drawString(font,brand,bx,y+6,C_MUTED,false);
        if(in(x,y,w,20)) tip=data.summary()+"\n"+data.policy();
        var first=leader();
        var r=current();
        locate.active=highlight.active=r!=null;
        if(showingHeat!=IslandHeatOverlay.active()) {
            showingHeat=IslandHeatOverlay.active();
            heat.setMessage(Component.literal(heatLabel()));
        }
        heat.active=showingHeat || r!=null;
        banner(g,first);
        ranking(g,first,r);
        int left=split+3,span=x+w-8-left;
        drawInsetPanel(g,left,start-2,span,end-start+4);
        if(r!=null) detail(g,r,left+5,span-10);
        else line(g,pinned==0?"等待有效采样…":"#"+pinned+" 已离榜，点跟随",left+6,start+7,span-12,C_AMBER);
        String help=view==3?"滚轮看来源 · 方块更新影响 TPS，施力影响物理帧":view==1?"上北下南 · 滚轮缩放 · 点标记选船":mode==2?"每 5 tick 合计 · 仅统计这艘船的施力回调":
                r!=null && shared(r)?"整组共同计算，不能只算在一艘船上":"选船点方块热点 · §c红重 §e黄中 §a绿轻§r · 显示 20 秒";
        if(!data.experiment().isBlank()) help=data.experiment();
        line(g,help,x+9,y+h-37,w-18,C_TEXT);
        if(in(x+8,y+h-24,w-16,18)) {
            int n=(mx-x-8)/((w-16)/7);
            if(n==1) tip=showingHeat?"关闭方块热点":("采样选中船 100 tick，按方块更新耗时标记 20 秒\n"
                    +"§c红 ≥ 榜首 70% 或 0.25 ms/t\n§e黄 ≥ 25% 或 0.05 ms/t\n§a绿 ≥ 5%  ·  低于 0.005 ms/t 一律隐藏\n"
                    +"最多 48 块。仅统计服务器方块更新，不含物理岛求解。");
            if(n==4 || n==5) tip=data.policy();
            if((n==0 || n==2) && r!=null) tip=(n==0?"标出已加载的船，青色为选中目标":"将你传送至目标")+"\n"+identity(r)+"\n"+location(r);
        }
        super.render(g,mx,my,pt);
        if(tip!=null) {
            var lines=new ArrayList<net.minecraft.util.FormattedCharSequence>();
            for(String s:tip.split("\n")) lines.addAll(font.split(Component.literal(s),Math.min(280,width-36)));
            g.renderTooltip(font,lines,mx,my);
        }
    }
    private void banner(GuiGraphics g,IslandProfileRow r) {
        int l=x+8,t=y+42;
        drawInsetPanel(g,l,t,w-16,33);
        if(r==null) {
            line(g,mode==2?"尚未测到施力回调":"等待物理采样…",l+8,t+6,w-32,C_TEXT);
            line(g,"暂无可比较的耗时",l+8,t+18,w-32,PALE);
            return;
        }
        g.fill(l,t,l+3,t+33,HOT);
        g.fillGradient(l+3,t,l+w-19,t+33,0x33e8a830,0x08e8a830);
        String cost=costs.get(r.id());
        int num=x+w-16-(int)Math.ceil(font.width(cost)*1.5);
        g.pose().pushPose();
        g.pose().translate(num,t+10,0);
        g.pose().scale(1.5f,1.5f,1);
        g.drawString(font,cost,0,0,HOT,false);
        g.pose().popPose();
        boolean tie=rows.size()>1 && value(rows.get(1))==value(r);
        int label=drawChip(g,font,tie?"并列最高":"耗时最高",l+6,t+4,HOT);
        line(g,kind(r)+"  "+identity(r),l+11+label,t+6,num-l-label-15,0xffffffff);
        String gap="";
        if(!tie && rows.size()>1 && value(rows.get(1))>=0 && !shared(r))
            gap="   比第二名多 "+ms(value(r)-value(rows.get(1)));
        line(g,shared(r)?"整组计时 · 不能单独归因给 #"+r.id():location(r)+(font.width(location(r)+gap)<=num-l-12?gap:""),l+8,t+20,num-l-12,C_TEXT);
        if(in(l,t,w-16,33)) tip=MODES[mode]+"  "+cost+"\n"+identity(r)+"\n"+location(r)+gap+"\n点击跟随第一名";
    }
    private void ranking(GuiGraphics g,IslandProfileRow first,IslandProfileRow active) {
        int l=x+8,span=split-l-4;
        drawSectionLabel(g,font,span>175?"耗时排名  ·  条越长越慢":"耗时排名",l,y+80,span);
        drawInsetPanel(g,l,start-2,span,end-start+4);
        offset=Mth.clamp(offset,0,Math.max(0,rows.size()-visible()));
        int inner=span-12;
        for(int i=0;i<visible() && i+offset<rows.size();i++) {
            int rank=i+offset;
            var r=rows.get(rank);
            int t=start+i*rowH;
            boolean over=in(l,t,span,rowH);
            boolean top=first!=null && value(r)==value(first);
            int color=top?HOT:value(r)<0?C_MUTED:C_GREEN;
            drawListRow(g,l+2,t,span-8,rowH-1,active==r,over,color);
            int a=l+6;
            line(g,""+(rank+1),a,t+2,14,color);
            line(g,identity(r),a+16,t+2,inner-17,top?HOT:C_TEXT);
            int bar=a+22,stop=a+inner-58,base=t+rowH-8;
            String cost=costs.get(r.id());
            stop=Math.min(stop,a+inner-font.width(cost)-5);
            line(g,kind(r),a,base-4,21,shared(r)?HOT:PALE);
            if(stop>bar) {
                g.fill(bar,base-2,stop,base+2,C_BORDER);
                if(first!=null && value(r)>0)
                    g.fill(bar,base-2,bar+Math.max(1,Math.round((stop-bar)*value(r)/value(first))),base+2,color);
            }
            line(g,cost,a+inner-font.width(cost)-1,base-4,font.width(cost)+1,color);
            if(over) tip=identity(r)+"\n"+location(r)+"\n"+kind(r)+" · "+MODES[mode]+" "+cost+"\n点选锁定，滚轮翻页";
        }
        drawScrollbar(g,l+span-5,start,end-start,offset,rows.size(),visible());
    }
    private void detail(GuiGraphics g,IslandProfileRow r,int l,int span) {
        int t=start+3;
        line(g,(pinned==0?"跟随  ":"锁定  ")+identity(r),l,t,span,C_GREEN);
        line(g,location(r),l,t+12,span,C_TEXT);
        int a=t+26;
        if(view==1) { map(g,r,l,a,span,end-a-3); return; }
        if(view==3) {
            String report=data.traceId()==r.id()?data.trace():"等待服务器采样，点来源重试";
            String[] lines=report.split("\n");
            int step=11, count=Math.max(1,(end-a)/step);
            sourceOffset=Mth.clamp(sourceOffset,0,Math.max(0,lines.length-count));
            for(int j=0;j<count && j+sourceOffset<lines.length;j++) {
                int i=j+sourceOffset;
                String s=lines[i];
                boolean title=s.startsWith("物理线程") || s.startsWith("服务器");
                boolean first=i>0 && (lines[i-1].startsWith("物理线程") || lines[i-1].startsWith("服务器"));
                int top=a+j*step;
                if(title) g.fill(l,top-1,l+span-4,top+9,C_BTN_SELECTED);
                line(g,s,l,top,span-6,title?C_GREEN:s.startsWith("  ")?PALE:first||i==0?HOT:C_TEXT);
            }
            drawScrollbar(g,l+span-2,a,end-a,sourceOffset,lines.length,count);
            return;
        }
        if(view==2) {
            String[] info={r.structure(),r.membership(),"峰值同组 "+Arrays.toString(r.group()),r.change(),
                    "施力 "+ms(r.javaMs())+" / 5 tick · 回调 "+r.calls(),"力 "+r.forces()+" 次 · 力矩 "+r.torques()+" 次",
                    "最慢施力器  "+r.controller(),data.policy()};
            int step=Math.min(15,(end-a)/info.length);
            for(int i=0;i<info.length && a+i*Math.max(10,step)+9<end;i++)
                line(g,info[i],l,a+i*Math.max(10,step),span,i==6?HOT:C_TEXT);
            if(in(l,a,span,end-a)) tip=String.join("\n",info);
            return;
        }
        String note=r.samples()==0?"物理耗时尚未测到":r.solo()==r.samples()?"独立计算 · "+r.samples()+" 次采样":
                "含共同计算 · 峰值成员 "+Arrays.toString(r.group());
        line(g,note,l,a,span,r.solo()==r.samples()?C_TEXT:HOT);
        int b=a+13;
        if(end-b>=86) {
            line(g,"平均 "+ms(r.samples()>0?r.meanMs():-1)+"   最慢 "+ms(r.samples()>0?r.peakMs():-1),l,b,span,C_TEXT);
            line(g,"施力 "+ms(r.calls()>0?r.javaMs():-1)+" / 5 tick",l,b+12,span,PALE);
            b+=26;
        }
        float max=-1;
        for(float f:r.history()) max=Math.max(max,f);
        line(g,span<158?"物理峰值":"物理峰值 · 近12秒",l,b,span-60,C_GREEN);
        String label=ms(max);
        line(g,label,l+span-font.width(label),b,font.width(label)+1,HOT);
        int top=b+12,base=end-14,high=base-top;
        if(high<6) return;
        g.fill(l,top,l+span,base,C_BG);
        for(int j=0;j<=4;j++) {
            int yy=top+high*j/4;
            g.fill(l,yy,l+span,yy+1,C_BORDER_SOFT);
        }
        float[] values=r.history();
        for(int i=0;i<values.length;i++) {
            int left=l+i*span/values.length,right=l+(i+1)*span/values.length;
            float v=values[i];
            boolean over=in(left,top,right-left,high);
            if(v>=0) {
                int height=Math.max(1,Math.round(high*v/Math.max(max,0.000001f)));
                int color=v==max?HOT:C_GREEN;
                g.fill(left,base-height,Math.max(left+1,right-1),base,over?0xffffffff:color);
            }
            if(over) tip="约 "+(values.length-1-i)*0.25+" 秒前\n物理峰值  "+ms(v);
        }
        line(g,"12秒前",l,base+3,46,PALE);
        line(g,"现在",l+span-19,base+3,20,PALE);
    }
    private void map(GuiGraphics g,IslandProfileRow r,int l,int t,int span,int height) {
        var center=points.get(r.id());
        if(center==null || height<20) { line(g,"位置未知",l,t,span,PALE); return; }
        String dim=r.location().split(" ",2)[0];
        double scale=Math.min(span,height)/32.0;
        for(var item:rows) {
            Vec3 p=points.get(item.id());
            if(p==null || !item.location().startsWith(dim+" ")) continue;
            scale=Math.min(scale,Math.min((span-18)*0.5/Math.max(1,Math.abs(p.x-center.x)),
                    (height-18)*0.5/Math.max(1,Math.abs(p.z-center.z))));
        }
        int cx=l+span/2,cy=t+height/2;
        scale*=1<<zoom;
        g.fill(l,t,l+span,t+height,C_BG);
        for(int i=-4;i<=4;i++) {
            int dx=i*span/8,dz=i*height/8;
            g.fill(cx+dx,t,cx+dx+1,t+height,i==0?C_BORDER:C_GRID);
            g.fill(l,cy+dz,l+span,cy+dz+1,i==0?C_BORDER:C_GRID);
        }
        line(g,"北",l+2,t+2,12,PALE);
        line(g,"中心 #"+r.id()+"   ×"+(1<<zoom),l+2,t+height-11,span-4,PALE);
        double best=36;
        for(int i=rows.size()-1;i>=0;i--) {
            var item=rows.get(i);
            var p=points.get(item.id());
            if(p==null || !item.location().startsWith(dim+" ")) continue;
            int u=cx+(int)Math.round((p.x-center.x)*scale),v=cy+(int)Math.round((p.z-center.z)*scale);
            if(u<l+5 || u>=l+span-5 || v<t+5 || v>=t+height-5) continue;
            boolean top=item==leader();
            int size=top?4:2;
            g.fill(u-size,v-size,u+size+1,v+size+1,top?HOT:C_GREEN);
            if(top) {
                String id="#"+item.id();
                int label=u+6+font.width(id)<=l+span ? u+6 : u-6-font.width(id);
                line(g,id,label,v-4,font.width(id)+1,HOT);
            }
            double dist=(mx-u)*(mx-u)+(my-v)*(my-v);
            if(dist<best) {
                best=dist; mapHover=item.id();
                tip=identity(item)+"\n"+location(item)+"\n"+costs.get(item.id())+" · 距中心 "+Math.round(Math.hypot(p.x-center.x,p.z-center.z))+" 格";
            }
        }
        drawCornerBox(g,cx,cy,13,3,1,0xffffffff);
    }
    @Override public boolean mouseScrolled(double mouseX,double mouseY,double delta) {
        if(view==3 && mouseX>=split && mouseX<x+w-8 && mouseY>=start && mouseY<end) {
            sourceOffset=Math.max(0,sourceOffset+(delta>0?-1:1));
            return true;
        }
        if(view==1 && mouseX>=split && mouseX<x+w-8 && mouseY>=start && mouseY<end) {
            zoom=Mth.clamp(zoom+(delta>0?1:-1),0,12);
            mapHover=0;
            return true;
        }
        offset=Mth.clamp(offset+(delta<0?1:-1),0,Math.max(0,rows.size()-visible()));
        return true;
    }
    @Override public boolean mouseClicked(double mouseX,double mouseY,int b) {
        if(b==0) {
            if(mouseY>=y+42 && mouseY<y+75 && mouseX>=x+8 && mouseX<x+w-8) {follow();return true;}
            if(mouseX>=x+8 && mouseX<split-4 && mouseY>=start && mouseY<start+visible()*rowH) {
                int i=offset+(int)(mouseY-start)/rowH;
                if(i<rows.size()) { pinned=rows.get(i).id(); if(view==3) openView(3); }
                return true;
            }
            if(view==1 && mapHover!=0 && mouseX>=split && mouseY>=start && mouseY<end) {
                pinned=mapHover;
                return true;
            }
        }
        return super.mouseClicked(mouseX,mouseY,b);
    }
}
