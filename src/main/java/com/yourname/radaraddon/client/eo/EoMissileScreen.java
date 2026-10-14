package com.yourname.radaraddon.client.eo;

import java.util.List;
import java.util.UUID;
import com.yourname.radaraddon.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Selection uses UUIDs: destruction/reordering cannot redirect a pending click to another missile. */
public final class EoMissileScreen extends EoPanelScreen {
    private UUID selected;
    private int page;
    private List<MitlFlightSlot> rows=List.of();
    private String message="电视弹可遥控；成像和激光弹仅观察，不改写自主目标。";
    public EoMissileScreen() {
        super(Component.literal("在途导弹"));
        var slot=MitlFlightRoster.selectedSlot();selected=slot==null?null:slot.uuid;
    }
    @Override protected void init() {
        rows=MitlFlightRoster.snapshot();page=Math.min(page,Math.max(0,(rows.size()-1)/6));
        int x=width/2-158,y=Math.max(12,height/2-119);
        for(int i=page*6;i<Math.min(rows.size(),page*6+6);i++) {
            var slot=rows.get(i);int row=i-page*6;
            String label=(slot.uuid.equals(selected)?"▶ ":"  ")+(i+1)+"  "+slot.label+"  · "+modeName(slot.uuid);
            addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(label,302)),b->{
                selected=slot.uuid;MitlFlightRoster.selectUuid(selected);rebuildWidgets();
            }).bounds(x,y+26+row*23,316,20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("上一页"),b->{page=Math.max(0,page-1);rebuildWidgets();}).bounds(x,y+167,76,20).build());
        addRenderableWidget(Button.builder(Component.literal("下一页"),b->{page=Math.min(Math.max(0,(rows.size()-1)/6),page+1);rebuildWidgets();}).bounds(x+80,y+167,76,20).build());
        addRenderableWidget(Button.builder(Component.literal("进入选中导引头"),b->enter()).bounds(x+160,y+167,156,20).build());
        addRenderableWidget(Button.builder(Component.literal("返回控制面板"),b->minecraft.setScreen(new EoControlScreen())).bounds(x,y+212,154,20).build());
        addRenderableWidget(Button.builder(Component.literal("返回吊舱 / 显示小窗"),b->onClose()).bounds(x+162,y+212,154,20).build());
    }
    public static String modeName(UUID id) {
        return switch(EoClientSession.flightMode(id)) {
            case 0->"可见光自导";case 1->"红外自导";case 2->"激光";case 3->"电视遥控";case 4->"GPS";default->"传统导引头";
        };
    }
    private void enter() {
        MitlFlightRoster.prune();
        var slot=MitlFlightRoster.snapshot().stream().filter(s->s.uuid.equals(selected)).findFirst().orElse(null);
        if(slot==null){message="该弹已终止或不再可用";rebuildWidgets();return;}
        MitlFlightRoster.selectUuid(slot.uuid);
        LaserPodClientController.resumeAfterControlPanel();
        minecraft.setScreen(null);MissileChaseCamController.enterSlot(slot,true);
    }
    @Override public void onClose() {
        LaserPodClientController.resumeAfterControlPanel();
        if(minecraft!=null){minecraft.setScreen(null);minecraft.mouseHandler.grabMouse();}
    }
    @Override public void tick() {
        var current=MitlFlightRoster.snapshot();
        if(!current.stream().map(s->s.uuid).toList().equals(rows.stream().map(s->s.uuid).toList()))rebuildWidgets();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float pt) {
        int x=width/2-158,y=Math.max(12,height/2-119);
        g.fill(x-9,y-8,x+325,y+239,0xEF0B1921);
        g.drawString(font,"在途导弹  "+rows.size()+" 枚 · 点击选中",x,y+4,0xFFE9F6F2,false);
        if(rows.isEmpty())g.drawString(font,"当前没有可选择的导弹",x+30,y+80,0xFFABBEB7,false);
        g.drawWordWrap(font,Component.literal(message),x,y+190,316,0xFFADD3C3);
        super.render(g,mx,my,pt);
    }
}
