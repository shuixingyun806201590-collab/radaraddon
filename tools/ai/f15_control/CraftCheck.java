import org.luaj.vm2.*;
import org.luaj.vm2.lib.jse.JsePlatform;
import com.yourname.radaraddon.testflight.craft.*;
import java.nio.file.*;
public class CraftCheck {
 static int checks;
 static void eq(double a,double b,String label){checks++;if(!Double.isFinite(a)||Math.abs(a-b)>1e-8)throw new AssertionError(label+": "+a+" != "+b);}
 public static void main(String[] args)throws Exception{
  String source=Files.readString(Path.of(args[0]));
  String[] devices={"left","right","left_b","right_b","mid_f","mid_b","jet","jet","jet"};
  String[] ports={"angle","angle","angle","angle","angle","angle","thrust","horizontal","vertical"};
  for(int pitch=-1;pitch<=1;pitch++)for(int roll=-1;roll<=1;roll++){
   Globals g=JsePlatform.standardGlobals();
   g.load("controls={} defaults={} outs={} diags={} function defineInput(k,v) defaults[k]=v or 0 end function defineOutput(k) end "+
    "function getInput(k) if controls[k]~=nil then return controls[k] end return defaults[k] or 0 end function setOutput(k,v) diags[k]=v end "+
    "bus={read=function(d,p) return 0 end,write=function(d,p,v) outs[d..':'..p]=v end} "+
    "Phys={quaternionToWorld=function()return{x=0,y=0,z=0,w=1}end,velocity=function()return{x=0,y=0,z=0}end} World={yell=function()end}").call();
   g.load(source).call();g.get("define").call();
   LuaValue input=g.get("controls");input.set("17_set_min",100);input.set("18_set_max",100);
   input.set("23_down",pitch<0?1:0);input.set("24_up",pitch>0?1:0);
   input.set("12_right1",roll<0?1:0);input.set("13_left1",roll>0?1:0);
   for(int i=0;i<30;i++)g.get("loop").call();
   CraftFrame f=new CraftFrame(System.nanoTime()+10000000000L,true,1,pitch,roll,0,0,1);
   for(int i=0;i<devices.length;i++){
    LuaValue expected=g.get("outs").get(devices[i]+":"+ports[i]);
    if(expected.isnil())throw new AssertionError("Lua output missing "+devices[i]+":"+ports[i]);
    eq(CraftMix.output(f,devices[i],ports[i],123),expected.todouble() * (ports[i].equals("angle") || ports[i].equals("vertical") ? .5 : 1),pitch+"/"+roll+" "+devices[i]+":"+ports[i]);
   }
  }
  CraftFrame expired=new CraftFrame(System.nanoTime()-1000000000L,false,1,1,1,0,0,1);
  for(int i=0;i<devices.length;i++)eq(CraftMix.output(expired,devices[i],ports[i],500000),0,"expired neutral");
  CraftFrame mouse=new CraftFrame(System.nanoTime()+10000000000L,false,.4,0,0,0,0,1);
  eq(CraftMix.output(mouse,"left","angle",8.7),0,"aligned instructor neutralizes old autopilot");
  eq(CraftMix.output(mouse,"jet","thrust",0),200000,"throttle through actual engine");
  eq(CraftMix.output(mouse,"unknown","unknown",77),77,"unowned unchanged");
  for(int p=-100;p<=100;p++)for(int q=-100;q<=100;q++){
   CraftFrame f=new CraftFrame(System.nanoTime()+10000000000L,true,.5,p/100.,q/100.,0,0,1);
   for(String dev:new String[]{"left","right","left_b","right_b"}){
    double angle=CraftMix.output(f,dev,"angle",0);checks++;if(Math.abs(angle)>7.5)throw new AssertionError("surface limit");
   }
  }
  System.out.println("PASS "+checks+" assertions; 9 actual author-Lua full-stick combinations at half manual authority, expiry and bounded axes. Not a VS flight test.");
 }
}
