package hsebench;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class CloudMenuProbe {
 static int frame;
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static Class<?> config;
 static void screen(Minecraft mc)throws Exception {
  mc.m_91152_((Screen)Class.forName("com.yourname.radaraddon.dhground.client.FarAtmosphereScreen").getConstructor(Screen.class).newInstance((Object)null));
 }
 static void click(Minecraft mc,int index) {
  var buttons=mc.f_91080_.m_6702_().stream().filter(x->x instanceof Button).map(x->(Button)x).toList();
  if(buttons.size()!=3)throw new IllegalStateException("Expected three settings buttons");
  buttons.get(index).m_5691_();
 }
 static void check(boolean mesh,boolean clouds,String name)throws Exception {
  boolean m=(boolean)config.getMethod("mesh").invoke(null),c=(boolean)config.getMethod("cloudsEnabled").invoke(null);
  if(m!=mesh||c!=clouds)throw new IllegalStateException(name+" "+m+"/"+c);
  Files.writeString(OUT.resolve("menu-checks.txt"),name+" mesh="+m+" clouds="+c+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
 }
 @SubscribeEvent public static void tick(TickEvent.RenderTickEvent e) {
  if(e.phase!=TickEvent.Phase.END||!Boolean.getBoolean("cloud.photos"))return;
  var mc=Minecraft.m_91087_();if(mc.f_91074_==null||TransitionFlight.latest==null||frame>150)return;
  try {
   ++frame;
   if(frame==20){config=Class.forName("com.yourname.radaraddon.dhground.DhGroundConfig");mc.m_91152_(new net.minecraft.client.gui.screens.PauseScreen(true));}
   if(frame==25){
    try(var im=Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(OUT.resolve("pause-entry.png"));}
    var entry=mc.f_91080_.m_6702_().stream().filter(x->x instanceof Button b&&b.m_6035_().getString().equals("远景与天气")).map(x->(Button)x).findFirst().orElseThrow();
    entry.m_5691_();check(true,true,"pause entry and initial");
   }
   if(frame==30){try(var im=Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(OUT.resolve("menu-on.png"));}click(mc,0);check(false,true,"mesh off only");mc.m_91152_(null);}
   if(frame==60){screen(mc);click(mc,1);check(false,false,"both off");mc.m_91152_(null);}
   if(frame==90){screen(mc);click(mc,0);check(true,false,"mesh on only");mc.m_91152_(null);}
   if(frame==120){screen(mc);click(mc,1);check(true,true,"both restored");}
   if(frame==130){try(var im=Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(OUT.resolve("menu-restored.png"));}mc.m_91152_(null);}
  }catch(Exception ex){throw new RuntimeException(ex);}
 }
}
