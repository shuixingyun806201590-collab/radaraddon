package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.industry.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

public final class ParkScreen extends Screen {
    private final Screen parent;
    private Park park=new Park(0);
    private int x,y,tab,index,slot,recipe,mode,amount=16,ticks;
    private BlockPos front;
    private net.minecraft.core.Direction direction;
    private boolean tech,local,preview,loaded;
    private String notice="正在同步";
    private static final int MINT=0xff74ffbf,INK=0xffd5f5e8,MUTED=0xff89b9a9,GOLD=0xffffce79;
    public ParkScreen(Screen parent) { super(Component.literal("工业园")); this.parent=parent; }
    static void receive(CompoundTag t) {
        var mc=Minecraft.getInstance();
        if(t.getBoolean("open") && !(mc.screen instanceof ParkScreen)) mc.setScreen(new ParkScreen(null));
        if(!(mc.screen instanceof ParkScreen s)) return;
        s.park=ParkData.decode(t);
        s.tech=t.getBoolean("tech");
        s.local=t.getBoolean("local");
        if(!s.loaded || s.index>=s.park.buildings.size()) { s.index=0; s.select(); }
        s.loaded=true;
        if(!t.getString("notice").isEmpty()) {
            s.notice=t.getString("notice");
            s.preview=t.getBoolean("preview");
            if(s.preview) {
                s.front=BlockPos.of(t.getLong("front"));
                s.direction=net.minecraft.core.Direction.from2DDataValue(t.getInt("dir"));
            }
        } else if(s.notice.equals("正在同步")) s.notice="输入 /park 可在野外管理园区";
        s.controls();
    }
    private void send(int... args) {
        CampaignNetwork.operations(new OperationRequest(BlockPos.ZERO,13,0,0,0,args,""));
    }
    @Override protected void init() {
        x=(width-310)/2; y=(height-218)/2;
        controls(); send();
    }
    @Override public boolean isPauseScreen() {return false;}
    @Override public void tick() {
        ticks++;
        if(!preview && ticks%60==0) send();
        if(preview && ticks%6==0 && minecraft.level!=null) {
            for(int z=0;z<=10;z++) for(int a=-4;a<=4;a++) if(Math.abs(a)==4 || z==0 || z==10) {
                var q=front.relative(direction,z).relative(direction.getClockWise(),a);
                minecraft.level.addParticle(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,q.getX()+.5,q.getY()+.25,q.getZ()+.5,0,0,0);
            }
        }
    }
    @Override public void onClose() { if(preview){preview=false;controls();}else minecraft.setScreen(parent); }
    private void button(int dx,int dy,int w,String text,Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(text),b->action.run()).bounds(x+dx,y+dy,w,17).build());
    }
    private Workshop current() {return park.buildings.isEmpty()?null:park.buildings.get(index);}
    private void select() {
        var w=current();
        if(w==null) return;
        recipe=w.recipe[slot]; mode=w.mode[slot]; amount=Math.max(1,w.amount[slot]);
        if(mode==0) amount=16;
    }
    private void controls() {
        clearWidgets();
        if(preview) {
            button(12,193,136,"确认施工 · 32 精料",()->send(2));
            button(160,193,136,"取消",this::onClose);
            return;
        }
        for(int i=0;i<3;i++) {
            final int k=i;
            button(10+i*79,26,75,(tab==i?"§a":"")+new String[]{"选址建设","生产规划","园区仓库"}[i],()->{tab=k;select();controls();});
        }
        button(249,26,51,"返回",this::onClose);
        if(tab==0) {
            for(int i=0;i<3;i++) {
                int k=i;
                button(227,79+i*29,71,"预览选址",()->send(1,k));
            }
        } else if(tab==1 && current()!=null) {
            var w=current();
            button(10,50,25,"<",()->{index=Math.floorMod(index-1,park.buildings.size());select();controls();});
            button(275,50,25,">",()->{index=(index+1)%park.buildings.size();select();controls();});
            if(w.type==2) return;
            for(int i=0;i<3;i++) {
                int k=i;
                button(10+98*i,73,93,(i==slot?"§a":"")+"槽 "+(i+1)+"  "+Park.MODES[w.mode[i]],()->{slot=k;select();controls();});
            }
            button(10,97,93,Park.NAMES[(w.type==0?4:8)+recipe],()->{recipe=(recipe+1)%(w.type==0?4:2);controls();});
            button(108,97,93,Park.MODES[mode],()->{mode=(mode+1)%4;controls();});
            button(206,97,24,"-",()->{amount=Math.max(1,amount-(hasShiftDown()?16:1));controls();});
            button(275,97,25,"+",()->{amount=Math.min(park.capacity(),amount+(hasShiftDown()?16:1));controls();});
            button(200,169,100,"应用至槽 "+(slot+1),()->send(5,index,slot,recipe,mode,amount));
        } else if(tab==2) {
            for(int i=0;i<10;i++) {
                int k=i;
                button(105+148*(i/5),53+i%5*22,43,"取出",()->send(4,k));
            }
            button(10,168,139,"存入原矿和精料",()->send(3,-1));
            button(157,168,143,"取出各一组",()->send(4,-1));
        }
    }
    private void line(GuiGraphics g,int dx,int dy,String s,int c) {
        g.drawString(font,font.plainSubstrByWidth(s,302-dx),x+dx,y+dy,c,false);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float pt) {
        if(!preview) {
            g.fill(0,0,width,height,0xa0000b09);
            g.fill(x,y,x+310,y+218,0xff071b19);
            g.fill(x,y,x+310,y+2,MINT);
            g.fill(x+8,y+47,x+302,y+191,0xff0c2824);
            line(g,10,10,"工业园   /   "+park.buildings.size()+" 栋    ·    大厅产线 "+park.lines()+"/3",MINT);
            line(g,243,10,local?"现场接入":"远程管理",local?MINT:MUTED);
            if(tab==0) {
                line(g,12,56,tech?"基础工程已完成  /  限已占城市辖区":"请先完成全服研究「基础工程建设」",tech?MINT:GOLD);
                for(int i=0;i<3;i++) {
                    int dy=84+i*29;
                    line(g,12,dy,Park.TYPES[i],INK);
                    line(g,70,dy,new String[]{"原矿 → 精料   3 槽","精料 → 勘探仪、矿机   3 槽","每种物资容量 +256"}[i],MUTED);
                }
                line(g,12,164,"面朝空地，前方 3 格起，宽 9 × 深 11 × 高 8",INK);
                line(g,12,178,"平整地面 · 每栋消耗背包内 32 份任意精料",GOLD);
            } else if(tab==1) {
                var w=current();
                if(w==null) line(g,15,86,"暂无厂房，请先选址建设",GOLD);
                else {
                    line(g,42,55,(index+1)+" / "+park.buildings.size()+"  "+Park.TYPES[w.type]+"  "+BlockPos.of(w.core).toShortString(),INK);
                    if(w.type==2) line(g,15,99,"自动接入园区共享仓库，每种物资容量 +256",MINT);
                    else {
                        line(g,236,102,(mode==0||mode==2)?"—":""+amount,INK);
                        int out=(w.type==0?4:8)+recipe;
                        String cost="";
                        int[] c=Workshop.cost(out);
                        boolean enough=true;
                        for(int i=0;i<8;i++) if(c[i]>0) {
                            cost+=Park.NAMES[i]+"×"+c[i]+" ";
                            if(park.stock[i]<c[i]) enough=false;
                        }
                        line(g,12,122,cost+" → "+Park.NAMES[out]+"×1 / 5秒",MINT);
                        line(g,12,138,"当前  "+Park.NAMES[w.output(slot)]+" · "+Park.MODES[w.mode[slot]]+
                            (w.mode[slot]==1?" 剩 "+w.amount[slot]:w.mode[slot]==3?" "+w.amount[slot]:""),INK);
                        line(g,12,153,"所选  "+(park.stock[out]>=park.capacity()?"已满":!enough?"缺料":"原料充足")+" · 库存 "+park.stock[out]+" / "+park.capacity(),GOLD);
                        line(g,12,174,"点击切换 · Shift ±16",MUTED);
                    }
                }
            } else {
                for(int i=0;i<10;i++) line(g,12+148*(i/5),58+i%5*22,Park.NAMES[i]+"  "+park.stock[i],INK);
                line(g,12,196,"每类上限 "+park.capacity()+" · 装卸距离 16 格",MUTED);
            }
        } else g.fill(x,y+166,x+310,y+217,0xf0071b19);
        line(g,10,preview?175:tab==2?207:199,notice,GOLD);
        super.render(g,mx,my,pt);
    }
}
