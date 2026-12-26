package com.yourname.radaraddon.client.screen;

import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fax reader. Only a server receipt changes the stamp; the displayed issue number is the click target. */
public final class FieldDispatchScreen extends Screen {
    private static final int PAPER=0xffd8d5c7, INK=0xff1c2321, SEAL=0xff993b31, GREEN=0xff274239;
    private static final int RULE=0xff888a7e, NIGHT=0xff04100c;
    private final Screen parent;
    private final FieldDispatchPlate plate=new FieldDispatchPlate();
    private final Map<Long,Long> waiting=new HashMap<>();
    private float scale, left, top;
    private int wing, page, count, timer;
    private long selected, receivedAt;
    private boolean signed;

    public FieldDispatchScreen(Screen parent) {
        super(Component.literal("第七频道战地简报"));
        this.parent=parent;
    }

    @Override protected void init() {
        scale=Math.min(width/1000f,height/744f);
        left=(width-808*scale)/2;
        top=(height-652*scale)/2;
        wing=Math.min(198,Math.round(left/scale)-52);
        retry();
    }

    private void retry() {
        receivedAt=Util.getMillis();
        timer=0;
        FieldDispatchClient.refresh();
    }

    @Override public void tick() {
        if (timer==90 && archive().isEmpty() && parent instanceof CompanyHallScreen hall) hall.dispatchTimeout();
        if (++timer>=100) {
            timer=0;
            FieldDispatchClient.refresh();
        }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void removed() { plate.close(); super.removed(); }

    private static ListTag archive() {
        return FieldDispatchClient.latest().getList("issues",Tag.TAG_COMPOUND);
    }

    private int index(ListTag list) {
        for (int i=0;i<list.size();i++) if (list.getCompound(i).getLong("no")==selected) return i;
        return Math.min(page,Math.max(0,list.size()-1));
    }

    private void turn(int step) {
        var list=archive();
        int next=index(list)+step;
        if(next>=0 && next<list.size()) {
            selected=list.getCompound(next).getLong("no");
            signed=list.getCompound(next).getBoolean("claimed");
            HallAudio.FOLDER.play();
        }
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (key==GLFW.GLFW_KEY_LEFT || key==GLFW.GLFW_KEY_PAGE_UP) { turn(1); return true; }
        if (key==GLFW.GLFW_KEY_RIGHT || key==GLFW.GLFW_KEY_PAGE_DOWN) { turn(-1); return true; }
        if (key==GLFW.GLFW_KEY_R && Util.getMillis()-receivedAt>=1000) { retry(); return true; }
        return super.keyPressed(key,scan,modifiers);
    }

    private boolean arrow(double x,double y,boolean older) {
        return Math.abs(x-(older?-wing:808+wing))<=42 && y>=588 && y<=681;
    }

    private static boolean receipt(double x,double y) {
        return x>=316 && x<=519 && y>=549 && y<=631;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (button!=0) return super.mouseClicked(mx,my,button);
        double x=(mx-left)/scale,y=(my-top)/scale;
        if (arrow(x,y,true)) { turn(1); return true; }
        if (arrow(x,y,false)) { turn(-1); return true; }
        if (!receipt(x,y) || count==0 || signed) return false;
        long now=Util.getMillis();
        waiting.values().removeIf(until->until<=now);
        if(waiting.putIfAbsent(selected,now+1800)==null) FieldDispatchClient.claim(selected);
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        var list=archive();
        count=list.size();
        page=index(list);
        var issue=list.getCompound(page);
        if (count>0) selected=issue.getLong("no");
        signed=issue.getBoolean("claimed");
        double x=(mx-left)/scale,y=(my-top)/scale;
        g.fill(0,0,width,height,NIGHT);
        var p=g.pose();
        p.pushPose();
        try {
            p.translate(left,top,0);
            p.scale(scale,scale,1f);
            g.drawManaged(()->{
                backdrop(g);
                pageButton(g,true,arrow(x,y,true),page+1<count);
                pageButton(g,false,arrow(x,y,false),page>0);
                paper(g);
                masthead(g,issue);
            });
            if (count==0) {
                boolean slow=Util.getMillis()-receivedAt>4500;
                center(g,slow?"未收到简报，请按 R 重试":"正在接收七号频道传真…",404,329,22,600,INK);
                center(g,"ESC  /  返回指挥室",404,380,15,300,GREEN);
                return;
            }
            String category=issue.getString("category");
            plate.blit(g,category,58,253,224,126);
            g.drawManaged(()->{
                headline(g,issue);
                wires(g,issue,receipt(x,y));
                board(g,issue.getCompound("board"));
            });
        } finally { p.popPose(); }
    }

    private void backdrop(GuiGraphics g) {
        int far=(int)Math.ceil(left/scale), rise=(int)Math.ceil(top/scale);
        for(int x=404-((404+far)/84)*84;x<808+far;x+=84) g.fill(x,-rise,x+1,653+rise,0xff10251d);
        for(int y=326-((326+rise)/84)*84;y<652+rise;y+=84) g.fill(-far,y,808+far,y+1,0xff10251d);
        g.fill(-far,325,808+far,327,0xff203c31);
        var p=g.pose();
        p.pushPose();
        p.translate(404,326,0);
        for(int i=0;i<180;i++) {
            int length=i%5==0?11:4;
            g.fill(496-length,0,496,1,0xff315245);
            g.fill(504,-9,506,10,0xff203a31);
            g.fill(456,-9,457,10,0xff1a3229);
            p.mulPose(Axis.ZP.rotationDegrees(2));
        }
        p.popPose();
        for(int sign:new int[]{-1,1}) {
            int x=404+sign*(404+far-23);
            g.fill(x,180,x+2,472,0xff315245);
            for(int i=-10;i<=10;i++)
                g.fill(x,326+i*13,x-sign*(i%5==0?14:5),327+i*13,0xff476357);
        }
        if(count>0) center(g,(count-page)+"  /  "+count,404,663,14,210,0xff9cad9e);
    }

    private void pageButton(GuiGraphics g,boolean older,boolean hot,boolean enabled) {
        int x=older?-wing:808+wing;
        int c=enabled?hot?0xfffaf4d9:PAPER:0xff526259;
        g.fill(x-28,600,x+28,654,enabled && hot?0xff375548:0xff142820);
        g.renderOutline(x-28,600,56,54,enabled?0xff779184:0xff32443c);
        for(int i=-13;i<=13;i++) {
            int l=2*Math.abs(i)-14;
            g.fill(older?x+l:x-10,627+i,older?x+10:x-l,628+i,c);
        }
        center(g,older?"PREV / 上一页":"NEXT / 下一页",x,662,12,88,c);
    }

    private static void paper(GuiGraphics g) {
        g.fill(-6,7,814,661,0x76000000);
        g.fillGradient(0,0,808,652,0xffe1ded0,PAPER);
        for(int x:new int[]{16,792}) {
            for(int y=17;y<652;y+=31) {
                for(int k=-5;k<=5;k++) {
                    int r=(int)Math.sqrt(30-k*k);
                    g.fill(x-r,y+k,x+r+1,y+k+1,NIGHT);
                }
            }
            int perforation=x==16?31:777;
            for(int y=0;y<652;y+=6) g.fill(perforation,y,perforation+1,y+4,0x50706b5d);
        }
        for(int i=1;i<=150;i++) {
            int x=32+i*701%741,y=(i*613*i+37)%652;
            g.fill(x,y,x+1+i%3,y+1,0x21665544);
        }
    }

    private void masthead(GuiGraphics g,CompoundTag t) {
        String number=String.valueOf(t.getLong("no"));
        while(number.length()<3) number="0"+number;
        String first=count==0?"NO. ---":"NO."+number+"  |  第 "+t.getLong("day")+" 日";
        text(g,first,52,20,20,320,INK);
        text(g,t.getString("time"),52,43,11,120,INK);
        right(g,"OKB-07 指挥室传真",756,22,15,280,INK);
        right(g,"FAX-ID   #07-FIELD",756,42,11,280,INK);
        g.fill(52,58,756,60,INK);
        center(g,"§l第七频道战地简报",404,78,50,422,INK);
        center(g,"CHANNEL 07  ·  FIELD DISPATCH",404,135,18,330,INK);
        for(int x:new int[]{52,420}) {
            g.fill(x,165,x+336,169,INK);
            g.fill(x,173,x+336,174,INK);
        }
        center(g,"★",404,159,22,24,INK);
        var p=g.pose();
        p.pushPose();
        p.translate(696,127,0);
        p.mulPose(Axis.ZP.rotationDegrees(-13));
        for(int i=0;i<=4;i+=2) g.renderOutline(-68+i,-32+i,136-i*2,64-i*2,SEAL);
        center(g,t.getBoolean("urgent")?"§l加急号外":"§l机密战报",0,-23,26,116,SEAL);
        center(g,"TOP SECRET",0,6,17,114,SEAL);
        p.popPose();
    }

    private void headline(GuiGraphics g,CompoundTag t) {
        center(g,"§l"+t.getString("headline"),404,193,35,700,INK);
        for(int x:new int[]{52,286}) for(int y:new int[]{246,386}) {
            g.fill(x,y,x+(x==52?19:-19),y+2,INK);
            g.fill(x,y,x+2,y+(y==246?18:-18),INK);
        }
        String label=switch(t.getString("category")) {
            case "air" -> "战术航空"; case "sea" -> "近海舰队"; case "land" -> "装甲前线";
            case "nuclear" -> "战略威慑"; case "industry" -> "工业设施"; default -> "战区态势";
        };
        center(g,"【资料图  /  "+label+"】",169,391,11,229,INK);
        paragraph(g,List.of(t.getString("body")),52,410,234,85,14,false);
        g.renderOutline(52,510,235,120,INK);
        g.fill(63,502,149,521,PAPER);
        text(g,"§l军工简讯",67,502,16,78,INK);
        paragraph(g,entries(t,"briefs"),59,524,221,100,13,true);
    }

    private void wires(GuiGraphics g,CompoundTag t,boolean hot) {
        for(int x:new int[]{301,534}) for(int y=246;y<630;y+=5) g.fill(x,y,x+1,y+2,RULE);
        band(g,"前线电讯",316);
        paragraph(g,entries(t,"bulletins"),320,298,195,236,16,true);
        boolean space=!signed && selected==FieldDispatchClient.latest().getLong("needsSpace");
        boolean pending=!space && !signed && Util.getMillis()<waiting.getOrDefault(selected,0L);
        int c=signed?0xff556c5e:pending?0xff4b584c:hot?0xff375b4c:GREEN;
        for(int x=316;x<519;x+=9) {
            g.fill(x,548,x+6,550,signed?c:SEAL);
            g.fill(x,628,x+6,630,signed?c:SEAL);
        }
        for(int y=548;y<628;y+=9) {
            g.fill(316,y,318,y+6,signed?c:SEAL);
            g.fill(517,y,519,y+6,signed?c:SEAL);
        }
        g.fill(329,559,506,620,c);
        g.renderOutline(332,562,171,55,PAPER);
        if (signed) center(g,"§l已 签 收",417,579,21,148,PAPER);
        else {
            var p=g.pose();
            p.pushPose();
            p.translate(359,589,0);
            p.mulPose(Axis.ZP.rotationDegrees(-47));
            g.fill(-16,-9,16,9,PAPER);
            for(int i=-8;i<9;i+=4) g.fill(-6,i,-5,i+2,c);
            g.fill(-16,-2,-13,2,c);g.fill(13,-2,16,2,c);
            p.popPose();
            center(g,space?"请腾出背包":pending?"确认中…":"§l签收简报",435,569,19,105,PAPER);
            center(g,"+20 券",435,594,17,96,PAPER);
        }
    }

    private void band(GuiGraphics g,String s,int x) {
        g.fill(x,246,x+204,247,INK);
        g.fill(x,250,x+204,279,INK);
        g.fill(x,282,x+204,283,INK);
        center(g,"★  §l"+s+"§r  ★",x+102,255,19,188,PAPER);
    }

    private void board(GuiGraphics g,CompoundTag b) {
        g.renderOutline(548,246,208,384,INK);
        band(g,"战局看板",550);
        int total=b.getInt("total"),cities=b.getInt("cities");
        row(g,"解放进度",cities+" / "+total+" 城",294);
        bar(g,319,cities,total);
        row(g,"首都总攻",total<=1?"待规划":b.getBoolean("unlocked")?"已解锁":"差 "+b.getInt("remaining")+" 城",344);
        row(g,"战争心跳",page==0?FieldDispatchClient.pulse(b):b.getString("pulse"),381);
        row(g,"敌军状态",b.getString("enemy"),418);
        row(g,"击沉敌舰",String.valueOf(b.getInt("ships")),455);
        row(g,"击落敌机",String.valueOf(b.getInt("planes")),492);
        row(g,"摧毁装甲",String.valueOf(b.getInt("armor")),529);
        row(g,"特殊行动",b.getInt("special")+" 次",566);
        text(g,"在研  "+b.getString("research"),558,597,13,138,INK);
        right(g,b.getInt("progress")+"%",746,597,14,46,INK);
        bar(g,616,b.getInt("progress"),100);
    }

    private void row(GuiGraphics g,String title,String value,int y) {
        text(g,title,558,y,16,79,INK);
        right(g,"§l"+value,746,y,16,105,INK);
        if(y>300) g.fill(558,y-10,746,y-9,RULE);
    }

    private static void bar(GuiGraphics g,int y,int value,int max) {
        int amount=max>0?Math.min(16,Math.round(16f*value/max)):0;
        for(int i=0;i<16;i++) {
            int x=558+12*i;
            if(i<amount) g.fill(x,y,x+9,y+9,INK);
            else g.renderOutline(x,y,9,9,INK);
        }
    }

    private static List<String> entries(CompoundTag t,String key) {
        var list=t.getList(key,Tag.TAG_STRING);
        var strings=new ArrayList<String>();
        for(int i=0;i<list.size();i++) strings.add(list.getString(i));
        return strings;
    }

    private void paragraph(GuiGraphics g,List<String> strings,int x,int y,int w,int h,int size,boolean bullets) {
        if(strings.isEmpty()) return;
        int inset=bullets?10:0;
        List<List<String>> blocks=new ArrayList<>();
        int lines;
        do {
            blocks.clear();
            lines=0;
            for(String text:strings) {
                var block=new ArrayList<String>();
                for(String rest=text;!rest.isBlank();) {
                    String part=font.plainSubstrByWidth(rest,(w-inset)*9/size);
                    if(part.isEmpty()) break;
                    if(part.length()>1 && part.length()<rest.length() && "，。！？、）】」".indexOf(rest.charAt(part.length()))>=0)
                        part=part.substring(0,part.offsetByCodePoints(part.length(),-1));
                    block.add(part);
                    rest=rest.substring(part.length()).stripLeading();
                }
                lines+=block.size();
                blocks.add(block);
            }
            if(lines*(size+3)+4*(blocks.size()-1)<=h || size<=9) break;
            size--;
        } while(true);
        int limit=y+h;
        int gap=blocks.size()>1?Math.min(17,Math.max(3,(h-lines*(size+3))/(blocks.size()-1))):0;
        for(var block:blocks) {
            if(bullets) g.fill(x,y+size/2,x+4,y+size/2+4,INK);
            for(String line:block) {
                if(y+size>limit) return;
                text(g,line,x+inset,y,size,w-inset,INK);
                y+=size+3;
            }
            y+=gap;
        }
    }

    private void text(GuiGraphics g,String s,int x,int y,int size,int max,int color) {
        draw(g,s,x,y,size,max,color,0);
    }
    private void center(GuiGraphics g,String s,int x,int y,int size,int max,int color) {
        draw(g,s,x,y,size,max,color,.5f);
    }
    private void right(GuiGraphics g,String s,int x,int y,int size,int max,int color) {
        draw(g,s,x,y,size,max,color,1);
    }
    private void draw(GuiGraphics g,String s,int x,int y,int size,int max,int color,float align) {
        int length=font.width(s);
        if(length==0) return;
        float factor=Math.min(size/9f,max/(float)length);
        var p=g.pose();
        p.pushPose();
        p.translate(x-align*factor*length,y+(size-factor*9)/2,0);
        p.scale(factor,factor,1);
        g.drawString(font,s,0,0,color,false);
        p.popPose();
    }
}
