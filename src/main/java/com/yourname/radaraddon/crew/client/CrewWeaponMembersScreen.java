package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import java.util.*;
import static com.yourname.radaraddon.crew.CrewWeaponMember.*;

/** The page owns its short-lived snapshot; late replies never reopen a dismissed screen. */
public final class CrewWeaponMembersScreen extends Screen {
    private final long ship,epoch;
    private final Level world;
    private CrewWeaponMemberPagePacket data;
    private long received;
    private int left,top,w,ticks,page;
    private final Map<Button,CrewWeaponMember> controls=new HashMap<>();
    public CrewWeaponMembersScreen(long ship,long epoch) {
        super(Component.translatable("crew.radaraddon.weapon_members"));this.ship=ship;this.epoch=epoch;world=Minecraft.getInstance().level;
    }
    private boolean context() {
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        return world!=null && mc.level==world && CrewWeaponsClient.ship()==ship && status!=null && status.weaponEpoch==epoch;
    }
    private boolean fresh() { return context() && data!=null && world.getGameTime()>=received && world.getGameTime()-received<=20; }
    private void request(int action,String id,int requestedPage) {
        if(!context())return;
        if(action!=CrewWeaponMemberPacket.QUERY && (!fresh() || data.entries().stream().noneMatch(m->m.id().equals(id)&&m.has(CONTROL))))return;
        CrewNetwork.sendToServer(new CrewWeaponMemberPacket(ship,epoch,action,id,requestedPage));
    }
    public static void receive(CrewWeaponMemberPagePacket packet) {
        if(!(Minecraft.getInstance().screen instanceof CrewWeaponMembersScreen screen) || !screen.context()
            || packet.ship()!=screen.ship || packet.epoch()!=screen.epoch)return;
        screen.data=packet;screen.page=packet.page();screen.received=screen.world.getGameTime();screen.rebuild();
    }
    @Override protected void init() { rebuild();request(CrewWeaponMemberPacket.QUERY,"",page); }
    private void action(CrewWeaponMember m,int action) { request(action,m.id(),page); }
    private void button(CrewWeaponMember m,Component label,int action,int x,int y,int width) {
        var b=addRenderableWidget(Button.builder(label,ignored->action(m,action)).bounds(x,y,width,18).build());
        b.setTooltip(Tooltip.create(m.name()));controls.put(b,m);
    }
    private void refresh() { for(var e:controls.entrySet())e.getKey().active=fresh()&&e.getValue().has(CONTROL); }
    private void rebuild() {
        clearWidgets();controls.clear();w=Math.min(490,width-16);left=(width-w)/2;top=Math.max(1,(height-238)/2);
        if(data!=null)for(int i=0;i<data.entries().size();i++) {
            var m=data.entries().get(i);var s=m.sensor();int y=top+27+i*39,x=left+w-115;
            if(s.family()==CrewWeaponSensorState.IR)button(m,Component.translatable(s.enabled()?"crew.radaraddon.member_ir_off":"crew.radaraddon.member_ir_on"),CrewWeaponMemberPacket.IR,x,y,108);
            else if(s.family()==CrewWeaponSensorState.ARM) {
                button(m,Component.translatable("crew.radaraddon.member_cycle"),CrewWeaponMemberPacket.ARM_CYCLE,x,y,65);
                button(m,Component.translatable("crew.radaraddon.member_clear"),CrewWeaponMemberPacket.ARM_CLEAR,x+68,y,40);
            }
        }
        var previous=addRenderableWidget(Button.builder(Component.literal("<"),b->request(CrewWeaponMemberPacket.QUERY,"",page-1)).bounds(left+7,top+188,24,18).build());
        previous.active=page>0;
        var next=addRenderableWidget(Button.builder(Component.literal(">"),b->request(CrewWeaponMemberPacket.QUERY,"",page+1)).bounds(left+w-31,top+188,24,18).build());
        next.active=data!=null&&page<CrewWeaponMemberPagePacket.page(Integer.MAX_VALUE,data.total());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(left+7,top+213,w-14,18).build());refresh();
    }
    private Component status(CrewWeaponMember m) {
        var state=Component.translatable(m.has(PENDING)?"crew.radaraddon.member_pending":m.has(READY)?"crew.radaraddon.member_ready":
            m.reason()==0?"crew.radaraddon.member_unknown":"crew.radaraddon.gun_why."+m.reason());
        var s=m.sensor();
        if(s.family()!=CrewWeaponSensorState.NONE)state.append(" · ").append(Component.translatable(!s.enabled()?"crew.radaraddon.off":
            s.family()==CrewWeaponSensorState.IR?"crew.radaraddon.ir_state."+s.state():"crew.radaraddon.arm_state."+s.state()));
        if(s.enabled()&&s.family()==CrewWeaponSensorState.ARM)state.append(" · ").append(Component.translatable("crew.radaraddon.arm_count",s.contacts()));
        return state;
    }
    private Component ammo(CrewWeaponMember m) {
        var line=!m.has(ROUNDS)?Component.translatable("crew.radaraddon.member_ammo_unknown"):
            m.has(SIMPLE)?Component.translatable("crew.radaraddon.member_ammo",(long)m.ap()+m.he()):
                Component.translatable("crew.radaraddon.member_ammo_types",m.ap(),m.he(),m.cartridges());
        if(m.has(SHARED))line.append(" · ").append(Component.translatable("crew.radaraddon.member_shared"));
        if(m.has(AMMO_LOCKED))line.append(" · ").append(Component.translatable("crew.radaraddon.ammo_locked_short"));
        return line;
    }
    @Override public void tick() {
        if(!context()){minecraft.setScreen(null);return;}
        if(++ticks%10==0)request(CrewWeaponMemberPacket.QUERY,"",page);refresh();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(context()?new CrewWeaponScreen(ship):null);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);g.fill(left,top,left+w,top+238,0xF0202826);g.drawCenteredString(font,title,width/2,top+8,0xD7E3D8);
        if(!fresh())g.drawCenteredString(font,Component.translatable("crew.radaraddon.weapon_wait"),width/2,top+95,0xA5ADA9);
        else if(data.entries().isEmpty())g.drawCenteredString(font,Component.translatable("crew.radaraddon.weapon_none"),width/2,top+95,0xA5ADA9);
        else for(int i=0;i<data.entries().size();i++) {
            var m=data.entries().get(i);int y=top+27+i*39;
            g.drawString(font,font.plainSubstrByWidth((page*CrewWeaponMemberPagePacket.PAGE_SIZE+i+1)+". "+m.name().getString(),w-130),left+7,y,0xD7E3D8,false);
            g.drawString(font,font.plainSubstrByWidth(status(m).getString(),w-130),left+7,y+11,m.has(READY)?0x91D6A1:0xD8CC9F,false);
            g.drawString(font,font.plainSubstrByWidth(ammo(m).getString(),w-14),left+7,y+24,0xA5ADA9,false);
        }
        if(data!=null)g.drawCenteredString(font,Component.translatable("crew.radaraddon.weapon_page",page+1,CrewWeaponMemberPagePacket.page(Integer.MAX_VALUE,data.total())+1,data.total()),width/2,top+193,0xA5ADA9);
        super.render(g,mx,my,partial);
    }
}
