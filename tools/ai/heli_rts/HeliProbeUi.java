package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.campaign.client.*;
import com.yourname.radaraddon.client.screen.TacticalRadioScreen;
import com.yourname.radaraddon.client.worldmap.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.lang.reflect.Field;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class HeliProbeUi {
    static int frames,delay;
    static boolean captured;
    @SubscribeEvent public static void capture(TickEvent.RenderTickEvent event){
        if(event.phase!=TickEvent.Phase.END || captured || !HeliProbe.lockShown)return;
        var mc=Minecraft.getInstance();
        if(mc.screen instanceof TacticalRadioScreen){
            captured=true;
            Screenshot.grab(mc.gameDirectory,"focus.png",mc.getMainRenderTarget(),t->{});
        }
    }
    static Field field(Class<?> c,String name) throws ReflectiveOperationException{
        Field f=c.getDeclaredField(name);f.setAccessible(true);return f;
    }
    static Object get(Object o,String name)throws ReflectiveOperationException{
        return field(o.getClass(),name).get(o);
    }
    // Inject one local city for input only, restore before rendering or sending a stroke.
    static void strategy(Screen s)throws ReflectiveOperationException{
        Field atlas=field(OperationView.class,"atlas"),plan=field(OperationView.class,"plan");
        Object saved=atlas.get(null),old=plan.get(null);
        var view=(WorldMapView)get(s,"camera");
        int x=(int)get(s,"rail")/2,b=(int)get(s,"bar"),y=30+(b-36)/2;
        try{
            var city=new CompoundTag();city.putInt("id",42);
            city.putInt("x",(int)Math.round(view.camX));city.putInt("z",(int)Math.round(view.camZ));
            var cities=new ListTag();cities.add(city);
            var map=new CompoundTag();map.put("cities",cities);atlas.set(null,map);
            var data=new CompoundTag();data.putInt("target",42);data.putUUID("owner",java.util.UUID.randomUUID());plan.set(null,data);
            s.mouseClicked(x,y,0);s.mouseReleased(x,y,0);
            HeliProbe.check((int)get(s,"selected")==42,"strategy city hit with local fixture");
            s.mouseClicked(s.width*.15,b+5,0);
            s.mouseClicked(x,y,0);s.mouseDragged(x+25,y+12,0,25,12);
            int[] stroke=(int[])get(s,"stroke");
            HeliProbe.check(stroke!=null && stroke[0]!=stroke[stroke.length-2],"strategy draw gesture");
            field(s.getClass(),"stroke").set(s,null);
            s.mouseClicked(12,b+5,0);
            s.mouseClicked(x,y,1);
            HeliProbe.check((boolean)get(s,"pan"),"strategy right button pans");
            s.mouseReleased(x,y,1);
        }finally{atlas.set(null,saved);plan.set(null,old);}
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END || !HeliProbe.open || System.getProperty("tk017.clientId")==null)return;
        try{probe(Minecraft.getInstance());}
        catch(Throwable e){
            HeliProbe.check(false,"UI probe "+e);e.printStackTrace();
            HeliProbe.open=false;HeliProbe.finish();
            Minecraft.getInstance().setScreen(new TacticalRadioScreen(HeliProbe.radio));
            HeliProbe.clicked=true;frames=100;
        }
    }
    static void probe(Minecraft mc)throws ReflectiveOperationException{
        if(mc.level==null || mc.player==null)return;
        if(HeliProbe.clicked){
            if(mc.screen instanceof TacticalRadioScreen){
                var layer=(HeliMap)get(get(mc.screen,"command"),"heli");
                var units=(ListTag)get(layer,"units");
                if(!units.isEmpty()){
                    var u=units.getCompound(0);
                    HeliProbe.lockShown=layer.active() && u.getBoolean("ready") && u.contains("tx") && u.getBoolean("hold");
                }
            }
            return;
        }
        if(++frames==1){mc.setScreen(new OperationScreen(null,BlockPos.ZERO));return;}
        if(frames<35)return;
        if(frames==35){
            Screenshot.grab(mc.gameDirectory,"strategy.png",mc.getMainRenderTarget(),t->{});
            strategy(mc.screen);
            mc.setScreen(new TacticalRadioScreen(HeliProbe.radio));return;
        }
        if(frames<64 || frames<delay)return;
        Screen s=mc.screen;
        var command=(RadioCommandMap)get(s,"command");
        var layer=(HeliMap)get(command,"heli");
        var view=(WorldMapView)get(s,"mapView");
        int x=(int)get(s,"mapX"),y=(int)get(s,"mapY"),w=(int)get(s,"mapW"),h=(int)get(s,"mapH");
        double cx=x+w*.36,cy=y+49;
        view.pxPerBlock=Math.max(.1,Math.min(.8,(h-87)/235.));
        view.center(HeliProbe.ax+(x+w*.5-cx)/view.pxPerBlock,HeliProbe.az+(y+h*.5-cy)/view.pxPerBlock);
        if(!layer.active()){
            if(!layer.visible())return;
            // Click the coordinates that were actually published to this UI.
            var units=(ListTag)get(layer,"units");
            var row=units.getCompound(0);
            int[] pos=view.worldToScreen(row.getDouble("x"),row.getDouble("z"),x,y,w,h);
            s.mouseClicked(pos[0],pos[1],0);s.mouseReleased(pos[0],pos[1],0);
            HeliProbe.check(layer.active(),"tactical left select on client snapshot");
            return;
        }
        if(HeliProbe.ui==0){
            HeliProbe.check(!command.radioPoint(cx,cy),"selection owns right click");
            int[] mark=view.worldToScreen(20,30,x,y,w,h);
            s.mouseClicked(mark[0],mark[1],1);s.mouseReleased(mark[0],mark[1],1);
            HeliProbe.ui=1;delay=frames+8;return;
        }
        if(HeliProbe.ui==2){HeliProbe.ui=3;s.keyPressed(70,0,0);delay=frames+8;return;}
        if(HeliProbe.ui==4){HeliProbe.ui=5;s.keyPressed(72,0,0);delay=frames+8;return;}
        if(HeliProbe.ui==6){
            HeliProbe.check(s.keyPressed(82,0,0),"R consumed by tactical map");HeliProbe.ui=7;delay=frames+12;return;
        }
        if(HeliProbe.ui==7){
            HeliProbe.check(((String)get(layer,"feedback")).contains("基地"),"R returned server no-base notice");
            s.keyPressed(256,0,0);
            HeliProbe.check(!layer.active() && command.radioPoint(cx,cy) && s.keyPressed(70,0,0)
                    && ((String)get(command,"notice")).contains("班组"),"Esc restores marker and F center");
            HeliProbe.ui=8;return;
        }
        if(HeliProbe.ui==8){
            HeliProbe.check(s.keyPressed(258,0,0) && (int)get(layer,"page")==1,"Tab reaches helicopter details");
            double cancelX=x+w-23,cancelY=y+h-34;
            s.mouseClicked(cancelX,cancelY,0);s.mouseReleased(cancelX,cancelY,0);
            HeliProbe.check(!layer.active(),"bottom action bar cancels selection");
            HeliProbe.ui=9;return;
        }
        if(HeliProbe.ui!=9)return;
        var contacts=(ListTag)get(layer,"foes");
        for(int i=0;i<contacts.size();i++){
            var t=contacts.getCompound(i);
            if(!t.hasUUID("mob") || !t.getUUID("mob").equals(HeliProbe.target.getUUID()))continue;
            int[] at=view.worldToScreen(t.getDouble("x"),t.getDouble("z"),x,y,w,h);
            HeliProbe.clicked=s.mouseClicked(at[0],at[1],1);s.mouseReleased(at[0],at[1],1);
            break;
        }
    }
}
