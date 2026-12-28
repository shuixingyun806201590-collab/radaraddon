package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.client.screen.TacticalRadioScreen;
import com.yourname.radaraddon.client.worldmap.*;
import com.yourname.radaraddon.campaign.client.HeliMap;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.concurrent.atomic.AtomicInteger;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class BadgeUi {
    static int stage,frames,ready;
    static final AtomicInteger writes=new AtomicInteger();
    static String shot;
    static final RadioMarkSnap infantry=mark(12,RadioMarkSnap.FN_INF);
    static final RadioMarkSnap armor=mark(23,RadioMarkSnap.FN_ARMOR);
    static RadioMarkSnap mark(int id,byte fn){
        var mark=new RadioMarkSnap();
        mark.code=id;mark.function=fn;mark.affiliation=RadioMarkSnap.AFF_FRIEND;return mark;
    }
    // Client-only reference markers rendered by RadioNetMarksOverlay, never published to a radio net.
    static void place(RadioMarkSnap mark,double x,double z,long now){
        mark.x=x;mark.z=z;mark.createdTick=now;
        if(!RadioNetClient.marks.contains(mark))RadioNetClient.marks.add(mark);
    }
    static Object get(Object o,String name)throws ReflectiveOperationException{
        var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);
    }
    @SubscribeEvent public static void capture(TickEvent.RenderTickEvent event){
        if(event.phase!=TickEvent.Phase.END || shot==null)return;
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof TacticalRadioScreen) || ++ready<3)return;
        String name=shot;
        writes.incrementAndGet();
        Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),msg->{
            BadgeProbe.log(name+" "+msg.getString());writes.decrementAndGet();
        });
        shot=null;stage++;ready=0;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END || !BadgeProbe.show || BadgeProbe.done)return;
        try{run(Minecraft.getInstance());}
        catch(Throwable e){BadgeProbe.finish("FAIL "+e);e.printStackTrace();}
    }
    static void run(Minecraft mc)throws ReflectiveOperationException{
        if(mc.level==null || mc.player==null)return;
        if(++frames==1){mc.setScreen(new TacticalRadioScreen(BadgeProbe.RADIO));return;}
        Screen s=mc.screen;
        if(!(s instanceof TacticalRadioScreen))return;
        var command=(RadioCommandMap)get(s,"command");
        var layer=(HeliMap)get(command,"heli");
        var units=(ListTag)get(layer,"units");
        if(units.size()!=1)return;
        CompoundTag row=units.getCompound(0);
        if(row.getLong("id")!=BadgeProbe.flight || row.getInt("gun")!=300 || row.getInt("laser")!=8)
            throw new AssertionError("unexpected flight or stores");
        var view=(WorldMapView)get(s,"mapView");
        int x=(int)get(s,"mapX"),y=(int)get(s,"mapY"),w=(int)get(s,"mapW"),h=(int)get(s,"mapH");
        double wx=row.getDouble("x"),wz=row.getDouble("z");
        view.pxPerBlock=1.25;
        view.center(wx+.09*w/view.pxPerBlock,wz+.10*h/view.pxPerBlock);
        place(infantry,wx-.24*w/view.pxPerBlock,wz,mc.level.getGameTime());
        place(armor,wx+.40*w/view.pxPerBlock,wz,mc.level.getGameTime());
        if(frames<48 || shot!=null)return;
        var at=view.worldToScreen(wx,wz,x,y,w,h);
        boolean active=layer.active(),hold=row.getBoolean("hold");
        switch(stage){
            case 0 -> {
                if(active || hold || BadgeProbe.hold)throw new AssertionError("not initially free");
                shot="01-normal.png";
            }
            case 1 -> {
                if(!active){
                    s.mouseClicked(at[0],at[1],0);s.mouseReleased(at[0],at[1],0);
                    if(!layer.active())throw new AssertionError("click missed");
                    return;
                }
                if(hold || BadgeProbe.hold)throw new AssertionError("not free");
                shot="02-selected.png";
            }
            case 2 -> {
                if(!active || !s.keyPressed(72,0,0))throw new AssertionError("H not consumed");
                stage++;return;
            }
            case 3 -> {
                if(!active || !hold || !BadgeProbe.hold)return;
                shot="03-hold.png";
            }
            case 4 -> {
                if(writes.get()==0 && active && hold && BadgeProbe.hold)
                    BadgeProbe.finish("PASS three frames, one flight, H confirmed server and client");
                return;
            }
        }
        BadgeProbe.log("capture "+shot+" flight="+BadgeProbe.flight+" selected="+active+" hold="+hold+" x="+at[0]+" y="+at[1]);
    }
}
