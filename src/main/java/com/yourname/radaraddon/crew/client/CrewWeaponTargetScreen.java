package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Server-confirmed GPS coordinates for the selected physical weapon; typing never steers or fires the vehicle. */
public final class CrewWeaponTargetScreen extends Screen {
    private final long ship,epoch;
    private final Component weapon;
    private CrewWeaponTarget confirmed;
    private EditBox x,y,z;
    private Button apply,clear;
    private int left,top,panelWidth,ticks;
    public CrewWeaponTargetScreen(long ship,long epoch,Component weapon) {
        super(Component.translatable("crew.radaraddon.gps_title"));this.ship=ship;this.epoch=epoch;this.weapon=weapon;
    }
    @Override protected void init() {
        panelWidth=Math.min(360,width-16);left=(width-panelWidth)/2;top=Math.max(2,(height-224)/2);
        x=field("X",48);y=field("Y",76);z=field("Z",104);
        int half=(panelWidth-24)/2;
        apply=addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.gps_apply"),b->send(CrewWeaponTargetPacket.SET,input())).bounds(left+8,top+140,half,20).build());
        clear=addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.gps_clear"),b->send(CrewWeaponTargetPacket.CLEAR,null)).bounds(left+16+half,top+140,half,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(left+8,top+196,panelWidth-16,20).build());
        if(confirmed!=null && confirmed.point()!=null) fill(confirmed.point());
        refresh();send(CrewWeaponTargetPacket.QUERY,null);
    }
    private EditBox field(String label,int offset) {
        var box=new EditBox(font,left+28,top+offset,panelWidth-36,20,Component.literal(label));box.setMaxLength(32);addRenderableWidget(box);return box;
    }
    private void fill(Vec3 p) { x.setValue(Double.toString(p.x));y.setValue(Double.toString(p.y));z.setValue(Double.toString(p.z)); }
    private Vec3 input() {
        try { var p=new Vec3(Double.parseDouble(x.getValue().trim()),Double.parseDouble(y.getValue().trim()),Double.parseDouble(z.getValue().trim()));return CrewWeaponTarget.valid(p)?p:null; }
        catch(NumberFormatException ex) { return null; }
    }
    private void send(int action,Vec3 point) {
        if(action==CrewWeaponTargetPacket.SET && point==null) return;
        CrewNetwork.sendToServer(new CrewWeaponTargetPacket(ship,epoch,action,point));
    }
    public static void receive(CrewWeaponTargetStatePacket packet) {
        if(Minecraft.getInstance().screen instanceof CrewWeaponTargetScreen screen && packet.ship()==screen.ship && packet.epoch()==screen.epoch) {
            boolean first=screen.confirmed==null;screen.confirmed=packet.target();
            if(first && packet.target().point()!=null && screen.x!=null) screen.fill(packet.target().point());
            screen.refresh();
        }
    }
    private void refresh() {
        if(apply==null) return;
        var status=CrewGunView.status();
        boolean allowed=confirmed!=null && confirmed.supported() && !confirmed.locked() && status!=null && status.weaponEpoch==epoch && CrewDesignateRules.holds(status.state);
        apply.active=allowed && input()!=null;clear.active=allowed && confirmed.point()!=null;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        var status=CrewGunView.status();
        if(CrewWeaponsClient.ship()!=ship || status==null || status.weaponEpoch!=epoch) { minecraft.setScreen(null);return; }
        x.tick();y.tick();z.tick();refresh();if(++ticks%20==0) send(CrewWeaponTargetPacket.QUERY,null);
    }
    @Override public void onClose() { minecraft.setScreen(CrewWeaponsClient.ship()==ship?new CrewWeaponToolsScreen(ship):null); }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);g.fill(left,top,left+panelWidth,top+224,0xF0202826);
        g.drawCenteredString(font,title,width/2,top+8,0xD7E3D8);
        g.drawCenteredString(font,font.plainSubstrByWidth(weapon.getString(),panelWidth-16),width/2,top+28,0xB6C9BB);
        g.drawString(font,"X",left+10,top+54,0xD7E3D8);g.drawString(font,"Y",left+10,top+82,0xD7E3D8);g.drawString(font,"Z",left+10,top+110,0xD7E3D8);
        Component state=Component.translatable(confirmed==null?"crew.radaraddon.gps_wait":!confirmed.supported()?"crew.radaraddon.gps_unavailable":confirmed.locked()?"crew.radaraddon.gps_locked":confirmed.point()==null?"crew.radaraddon.gps_none":"crew.radaraddon.gps_current",
            confirmed==null || confirmed.point()==null?"":String.format(java.util.Locale.ROOT,"%.1f / %.1f / %.1f",confirmed.point().x,confirmed.point().y,confirmed.point().z));
        g.drawCenteredString(font,font.plainSubstrByWidth(state.getString(),panelWidth-16),width/2,top+168,0xB6C9BB);
        g.drawCenteredString(font,Component.translatable("crew.radaraddon.weapon_tools_primary"),width/2,top+182,0x8DA396);
        super.render(g,mx,my,partial);
    }
}
