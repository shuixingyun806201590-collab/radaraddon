package falloutprobe;

import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignTargetNotice;
import com.yourname.radaraddon.campaign.client.CampaignKillHud;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import nodepreview.NodeScene;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

/** Private world. Seek only the current notification, then capture the game's rendered frame. */
@Mod("falloutprobe")
@Mod.EventBusSubscriber(modid="falloutprobe")
public final class Board {
    static final Path game=Path.of("").toAbsolutePath().normalize();
    static final String[] sites={"command","fuel","ammo","power","garage"};
    static final String[] notices={"original","command","fuel","ammo","power","garage","road","transport"};
    static final String[] phases={"entry","hold","fade"};
    static volatile boolean active,writing,failed;
    static volatile int view,stable=-1;
    static int last=-1,frames,notice=-1,phase,armedView=-1,armedPhase;
    static Field start,end,lastFrame;
    static List<Object> entries;
    static Object entry;
    static long life,age,seekAt,previousDraw;
    static synchronized void note(String s) {
        try {PoolJob.note(s+"\n");}catch(Exception e){throw new RuntimeException(e);}
    }
    static void fail(Throwable e) {
        failed=true;
        e.printStackTrace();
        note("ERROR "+e);
    }

    @SubscribeEvent public static void client(TickEvent.ClientTickEvent e) throws Exception {
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(!active) {
            if(!PoolJob.poll(mc))return;
            view=0;
            stable=last=notice=armedView=-1;
            failed=false;
            mc.options.hideGui=true;
            mc.options.fov().set(70);
            mc.options.renderDistance().set(7);
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            note("BEGIN "+PoolJob.task+" pid="+ProcessHandle.current().pid());
            active=true;
        } else if(!writing && (failed||view>=10+notices.length)) {
            active=false;
            note(failed?"FAILED":"CAPTURE_OK");
            PoolJob.finish(!failed);
        }
    }

    @SubscribeEvent public static void server(TickEvent.ServerTickEvent e) {
        if(!active||failed||e.phase!=TickEvent.Phase.END)return;
        int v=view;
        if(v>=10||v==stable)return;
        try {
            var l=e.getServer().overworld();
            if(NodeScene.prepare(l,l.players().get(0),v/2,(v&1)!=0))stable=v;
        } catch(Throwable x){fail(x);}
    }

    static Field field(Class<?> owner,String name) throws ReflectiveOperationException {
        Field f=owner.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    @SuppressWarnings("unchecked")
    static void beginNotice(int i) throws ReflectiveOperationException {
        CampaignKillHud.clear();
        CampaignKillHud.accept(i==0?CampaignKind.RADAR.ordinal():CampaignTargetNotice.kind(i-1),i==7?2:4,false,0,0);
        entries=(List<Object>)field(CampaignKillHud.class,"ENTRIES").get(null);
        entry=entries.get(0);
        start=field(entry.getClass(),"start");
        end=field(entry.getClass(),"end");
        lastFrame=field(CampaignKillHud.class,"lastFrame");
        // The production constructor already used KillFx.life(visual), including support aircraft.
        life=end.getLong(entry)-start.getLong(entry);
        notice=i;
        phase=0;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void beforeGui(RenderGuiEvent.Pre e) {
        if(!active||failed||writing)return;
        int v=view;
        if(v<10||v>=10+notices.length)return;
        var mc=Minecraft.getInstance();
        if(mc.options.hideGui||mc.screen!=null||mc.getOverlay()!=null)return;
        try {
            if(notice!=v-10)beginNotice(v-10);
            // Reuse the same side and random seed even if a long screenshot write expired the entry.
            if(entries.isEmpty())entries.add(entry);
            if(entries.size()!=1||entries.get(0)!=entry)throw new IllegalStateException("Unexpected HUD notice");
            age=phase==0?750:phase==1?1750:life-220;
            previousDraw=lastFrame.getLong(null);
            seekAt=Util.getMillis();
            start.setLong(entry,seekAt-age);
            end.setLong(entry,seekAt-age+life);
            armedView=v;
            armedPhase=phase;
        } catch(Throwable x){fail(x);}
    }

    @SubscribeEvent public static void render(TickEvent.RenderTickEvent e) {
        if(e.phase==TickEvent.Phase.START)armedView=-1;
        if(!active||failed||writing)return;
        var mc=Minecraft.getInstance();
        if(mc.screen!=null||mc.getOverlay()!=null)return;
        int v=view;
        if(v>=10+notices.length)return;
        if(v<10){
            if(stable!=v||e.phase!=TickEvent.Phase.END)return;
            if(last!=v){last=v;frames=0;}
            if(++frames<10)return;
            take(mc,sites[v/2]+((v&1)==0?"-side":"-high"),v+1);
            return;
        }
        int i=v-10;
        if(e.phase==TickEvent.Phase.START) {
            mc.options.hideGui=false;
            return;
        }
        if(armedView!=v||armedPhase!=phase||notice!=i)return;
        armedView=-1;
        // Check the HUD's actual draw clock, never the much later software-renderer frame end.
        long drawn;
        try {drawn=lastFrame.getLong(null);}
        catch(IllegalAccessException x){fail(x);return;}
        if(drawn==previousDraw||drawn<seekAt||drawn-seekAt>150||entries.isEmpty()||entries.get(0)!=entry)return;
        String name="hud-"+notices[i]+"-"+phases[phase];
        note("HUD "+name+" elapsed="+(age+drawn-seekAt)+" target="+age+" life="+life);
        take(mc,name,++phase==phases.length?v+1:v);
    }

    static void take(Minecraft mc,String name,int next){
        writing=true;
        try {
            Screenshot.grab(game.toFile(),PoolJob.task+"-"+name+".png",mc.getMainRenderTarget(),message->{
                try {
                    PoolJob.save(name);
                    note("SAVED "+name+" camera="+mc.gameRenderer.getMainCamera().getPosition());
                    view=next;
                }catch(Throwable e){fail(e);}
                finally{writing=false;}
            });
        } catch(Throwable e){writing=false;fail(e);}
    }
}
