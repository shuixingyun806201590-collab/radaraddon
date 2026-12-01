package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Graphical combat cards. Indicators show discrete facts; animation denotes pending motion, never a guessed timer. */
public final class CrewCombatCards {
    private static final int BG=0xE51B2222,EDGE=0xFF62766D,INSET=0xFF101818,OFF=0xFF4A5953;
    private CrewCombatCards() {}
    private static Component tr(String key,Object... args){return Component.translatable("crew.radaraddon."+key,args);}
    static int width(GuiGraphics g){return Math.min(200,(g.guiWidth()-48)/2);}
    private static void frame(GuiGraphics g,int x,int y,int w,int h) {
        g.fill(x+2,y,x+w-2,y+h,BG);g.fill(x,y+2,x+w,y+h-2,BG);
        g.fill(x+2,y,x+w-2,y+1,EDGE);g.fill(x,y+2,x+1,y+h-2,EDGE);
        g.fill(x+2,y+h-2,x+w-2,y+h,0xFF101817);g.fill(x+w-2,y+2,x+w,y+h-2,0xFF101817);
    }
    private static String clip(String s,int width) {
        var font=Minecraft.getInstance().font;
        return font.width(s)<=width?s:font.plainSubstrByWidth(s,Math.max(0,width-font.width("…")))+"…";
    }
    private static void text(GuiGraphics g,Component s,int x,int y,int width,int color) {
        g.drawString(Minecraft.getInstance().font,clip(s.getString(),width),x,y,color,false);
    }
    private static void number(GuiGraphics g,int n,int x,int y,int color) {
        g.drawString(Minecraft.getInstance().font,Integer.toString(Math.max(0,n)),x,y,color,false);
    }
    private static void key(GuiGraphics g,Component label,int x,int y) {
        g.fill(x,y,x+15,y+12,0xFF38463F);g.fill(x+1,y+1,x+14,y+10,0xFF19231F);
        text(g,label,x+3,y+1,10,CrewCombatPanel.TEXT);
    }
    private static boolean flag(CrewGunStatusPacket s,int flag){return (s.flags&flag)!=0;}
    private static boolean ready(CrewGunStatusPacket s){return CrewDesignateRules.holds(s.state)&&flag(s,CrewGunStatusPacket.F_LAID)&&flag(s,CrewGunStatusPacket.F_LOADED)&&s.reason==0&&(s.controls&CrewGunStatusPacket.C_FIRE_PENDING)==0;}
    public static void waiting(GuiGraphics g,Component hint) {
        int w=width(g);if(w<90||g.guiHeight()<70)return;frame(g,6,7,w,43);
        CrewHudIcons.draw(g,CrewHudIcons.WAIT,13,15,2,CrewCombatPanel.WAIT);
        text(g,tr("weapon_wait"),36,15,w-35,CrewCombatPanel.WAIT);text(g,hint,13,34,w-14,CrewCombatPanel.DIM);
    }
    public static void weapon(GuiGraphics g,CrewGunStatusPacket s,CrewWeaponListPacket list,long tick) {
        int w=width(g),x=6,y=7;if(w<90||g.guiHeight()<200)return;
        var mc=Minecraft.getInstance();frame(g,x,y,w,166);
        boolean guided=list.tools().supports(CrewWeaponTools.IR)||list.tools().supports(CrewWeaponTools.ARM)||list.tools().supports(CrewWeaponTools.GPS)||list.tools().supports(CrewWeaponTools.PROFILE);
        int kind=s.ammoSelection?CrewHudIcons.GUN:guided?CrewHudIcons.MISSILE:CrewHudIcons.AMMO;
        g.fill(x+6,y+6,x+35,y+34,INSET);CrewHudIcons.draw(g,kind,x+8,y+8,3,CrewCombatPanel.TEXT);
        Component title=list.grouped()?CrewWeaponsClient.groupName(list.groupInfo()):list.selectedName();
        text(g,title,x+42,y+6,w-48,CrewCombatPanel.TEXT);
        text(g,list.grouped()?list.selectedName():tr("combat.control."+s.state),x+42,y+20,w-48,CrewCombatPanel.DIM);
        var info=list.groupInfo();int mode=list.grouped()&&!info.sequential()?CrewHudIcons.SALVO:CrewHudIcons.SEQUENCE;
        CrewHudIcons.draw(g,mode,x+8,y+38,1,CrewCombatPanel.DIM);
        var meta=list.grouped()?tr(info.sequential()?"visual.sequence":"visual.salvo",info.available(),info.members()):tr("visual.single");
        text(g,meta,x+21,y+37,w-63,CrewCombatPanel.DIM);
        key(g,CrewGunKeys.WEAPONS.getTranslatedKeyMessage(),x+w-37,y+36);key(g,CrewGunKeys.NEXT_WEAPON.getTranslatedKeyMessage(),x+w-20,y+36);
        boolean pending=(s.controls&CrewGunStatusPacket.C_FIRE_PENDING)!=0;
        int[] icons={CrewHudIcons.LOAD,CrewHudIcons.AIM,CrewHudIcons.MOTION,CrewHudIcons.READY};
        boolean[] states={flag(s,CrewGunStatusPacket.F_LOADED),flag(s,CrewGunStatusPacket.F_LAID),pending,ready(s)};
        String[] labels={"visual.loaded","visual.aimed","visual.motion","visual.ready"};
        int slot=(w-12)/4;
        for(int i=0;i<4;i++) {
            int left=x+6+i*slot;g.fill(left,y+53,left+slot-2,y+79,INSET);
            int color=states[i]?(i==2?CrewCombatPanel.WAIT:CrewCombatPanel.GOOD):OFF;
            if(i==2&&pending&&tick%12<6)color=0xFFF0D893;
            CrewHudIcons.draw(g,icons[i],left+(slot-8)/2,y+56,1,color);
            text(g,tr(labels[i]),left+3,y+67,slot-6,states[i]?CrewCombatPanel.TEXT:CrewCombatPanel.DIM);
        }
        var facts=CrewCombatPanel.weapon(s,list,Component.literal(""));var state=facts.get(list.grouped()?3:2);
        g.fill(x+6,y+84,x+w-6,y+100,INSET);CrewHudIcons.draw(g,pending?CrewHudIcons.MOTION:ready(s)?CrewHudIcons.READY:CrewHudIcons.WAIT,x+10,y+88,1,state.color());
        text(g,state.text(),x+23,y+87,w-30,state.color());
        text(g,tr(list.grouped()?"visual.primary_ammo":"visual.ammo"),x+8,y+105,w-16,CrewCombatPanel.DIM);
        boolean simple=(s.controls&CrewGunStatusPacket.C_AMMO_COUNT)!=0;
        if(simple) {
            g.fill(x+6,y+117,x+w-6,y+158,INSET);CrewHudIcons.draw(g,CrewHudIcons.AMMO,x+15,y+125,3,CrewCombatPanel.TEXT);
            number(g,s.ap,x+52,y+129,CrewCombatPanel.TEXT);
        } else {
            int cell=(w-16)/3;boolean locked=s.ammoSelection&&flag(s,CrewGunStatusPacket.F_AMMO_LOCKED);
            int selected=flag(s,locked&&flag(s,CrewGunStatusPacket.F_SHOT_KNOWN)?CrewGunStatusPacket.F_SHOT_HE:CrewGunStatusPacket.F_HE)?1:0;
            for(int i=0;i<3;i++) {
                int left=x+6+i*(cell+2),color=i==selected&&s.ammoSelection?(locked?CrewCombatPanel.WAIT:CrewCombatPanel.GOOD):OFF;
                g.fill(left,y+117,left+cell,y+160,color);g.fill(left+1,y+118,left+cell-1,y+159,INSET);
                if(i<2&&s.ammoSelection)text(g,mc.options.keyHotbarSlots[i].getTranslatedKeyMessage(),left+3,y+120,10,color);
                var item=ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons",i==0?"ap_shot":i==1?"he_shell":"big_cartridge"));
                if(item!=null)g.renderItem(new ItemStack(item),left+(cell-16)/2,y+126);else CrewHudIcons.round(g,i,left+(cell-16)/2,y+126);
                int count=i==0?s.ap:i==1?s.he:s.carts;String n=Integer.toString(Math.max(0,count));
                number(g,count,left+(cell-mc.font.width(n))/2,y+147,CrewCombatPanel.TEXT);
                if(locked&&i==selected)CrewHudIcons.draw(g,CrewHudIcons.LOCK,left+cell-10,y+120,1,CrewCombatPanel.WAIT);
            }
        }
    }
    public static void sensors(GuiGraphics g,CrewGunStatusPacket s,CrewWeaponListPacket list,CrewRadarFramePacket radar,CrewIrStatePacket ir,CrewArmStatePacket arm) {
        int w=width(g),x=g.guiWidth()-6-w,y=7;if(w<90||g.guiHeight()<200)return;
        if((s.controls&CrewGunStatusPacket.C_RADAR)!=0) {
            boolean on=(s.controls&CrewGunStatusPacket.C_RADAR_ON)!=0;boolean known=on&&radar!=null&&radar.ship()==s.shipId;
            int color=known&&radar.state()==CrewRadarFramePacket.ACTIVE?CrewCombatPanel.GOOD:on?CrewCombatPanel.WAIT:OFF;
            frame(g,x,y,w,57);CrewHudIcons.draw(g,CrewHudIcons.RADAR,x+8,y+9,3,color);
            text(g,tr("visual.radar"),x+41,y+7,w-65,CrewCombatPanel.TEXT);key(g,CrewGunKeys.RADAR.getTranslatedKeyMessage(),x+w-21,y+5);
            text(g,tr(!on?"off":!known?"weapon_wait":"radar_state."+radar.state()),x+41,y+22,w-48,color);
            if(known) {
                CrewHudIcons.draw(g,radar.phase()==2?CrewHudIcons.LOCK:CrewHudIcons.AIM,x+8,y+42,1,color);
                String n=Integer.toString(radar.total());int nw=Minecraft.getInstance().font.width(n);
                text(g,tr("radar_phase."+radar.phase()),x+21,y+41,w-34-nw,CrewCombatPanel.DIM);
                number(g,radar.total(),x+w-8-nw,y+41,CrewCombatPanel.TEXT);
            }
            y+=62;
        }
        if(list.tools().supports(CrewWeaponTools.IR)) {
            if(ir!=null&&(ir.ship()!=s.shipId||ir.epoch()!=s.weaponEpoch))ir=null;
            int color=ir!=null&&ir.enabled()&&ir.code()==IrCaptureRules.CAPTURED?CrewCombatPanel.GOOD:CrewCombatPanel.WAIT;
            frame(g,x,y,w,48);CrewHudIcons.draw(g,CrewHudIcons.IR,x+8,y+7,3,color);
            text(g,tr("visual.ir"),x+41,y+6,w-65,CrewCombatPanel.TEXT);key(g,CrewGunKeys.IR_SEARCH.getTranslatedKeyMessage(),x+w-21,y+5);
            text(g,tr(ir==null?"weapon_wait":ir.enabled()?"ir_state."+ir.code():"off"),x+41,y+21,w-48,color);
            float signal=ir!=null&&ir.enabled()&&Float.isFinite(ir.signal())?Math.max(0,Math.min(1,ir.signal())):0;
            for(int i=0;i<10;i++){int a=x+7+i*(w-14)/10,b=x+7+(i+1)*(w-14)/10-2;g.fill(a,y+39,b,y+42,signal>i/10f?color:OFF);}y+=53;
        }
        if(list.tools().supports(CrewWeaponTools.ARM)) {
            if(arm!=null&&(arm.ship()!=s.shipId||arm.epoch()!=s.weaponEpoch))arm=null;
            int color=arm!=null&&arm.state()==1?CrewCombatPanel.GOOD:CrewCombatPanel.WAIT;
            frame(g,x,y,w,43);CrewHudIcons.draw(g,CrewHudIcons.ARM,x+8,y+8,3,color);
            text(g,tr("visual.arm"),x+41,y+7,w-65,CrewCombatPanel.TEXT);key(g,CrewGunKeys.ARM_NEXT.getTranslatedKeyMessage(),x+w-21,y+5);
            text(g,tr(arm==null?"weapon_wait":"arm_state."+arm.state()),x+41,y+23,w-48,color);
        }
    }
}
