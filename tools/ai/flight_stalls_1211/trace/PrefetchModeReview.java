package flightperf.trace;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yourname.radaraddon.munition.terrain.TerrainResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import java.nio.file.*;
import java.util.*;
public final class PrefetchModeReview {
 static int checks,calls;static void check(boolean b,String label){checks++;if(!b)throw new AssertionError(label);}
 static Object invoke(String cls,String method,Object... args)throws Throwable{return HeightOriginsReview.invoke(cls,method,args);}
 public static void main(String[] args)throws Throwable{
  boolean tick20="tick20".equals(System.getenv("FLIGHT_PREFETCH_MODE"));FlightHeightTrace.phase(300);
  check(FlightHeightTrace.prefetchMode().equals(tick20?"tick20":"legacy80"),"mode label/default");
  for(int s=0;s<4;s++)check(FlightHeightTrace.mainScale(s)==(tick20&&s==2?.25:1),"only source2 scales");
  var level=new ServerLevel();var from=new Vec3(7,8,9);var to=new Vec3(10,11,12);var velocity=new Vec3(80,40,-120);var ships=List.of(new Object());var result=new TerrainResult();
  Operation<Integer> prefetch=a->{calls++;check(a.length==3&&a[0]==level&&a[1]==from,"prefetch nonvelocity arguments unchanged");Vec3 v=(Vec3)a[2];boolean scaled=tick20&&FlightHeightTrace.querySource()==2;
   check(v.f_82479_==(scaled?20:80)&&v.f_82480_==(scaled?10:40)&&v.f_82481_==(scaled?-30:-120),"XYZ scale only main");check(scaled?v!=velocity:v==velocity,"legacy keeps velocity object");return 17;};
  check((Integer)invoke("HeightProviderMixin","traceRequest",level,from,velocity,prefetch)==17,"outside main unchanged result");
  Operation<TerrainResult> query=a->{check(a.length==6&&a[0]==level&&a[1]==from&&a[2]==to&&a[3].equals(91L)&&a[4].equals(false)&&a[5]==ships,"query geometry skip flags and ships unchanged");
   try{check((Integer)invoke("HeightProviderMixin","traceRequest",level,from,velocity,prefetch)==17,"main result");}catch(Throwable e){throw new RuntimeException(e);}return result;};
  check(invoke("HeightCampaignMixin","traceMain",level,from,to,91L,false,ships,query)==result,"query return identity");
  check(FlightHeightTrace.querySource()==3,"main restored");
  check((Integer)invoke("HeightProviderMixin","traceRequest",level,from,velocity,prefetch)==17,"after-main unchanged");check(calls==3,"real prefetch once per wrapper");
  RuntimeException sentinel=new RuntimeException("original");boolean old=FlightHeightTrace.enterMain();
  try{invoke("HeightProviderMixin","traceRequest",level,from,velocity,(Operation<Integer>)a->{calls++;throw sentinel;});throw new AssertionError("swallowed");}catch(RuntimeException e){check(e==sentinel,"same original exception");}finally{FlightHeightTrace.exitMain(old);}
  check(calls==4,"throwing operation once");check(velocity.f_82479_==80&&velocity.f_82480_==40&&velocity.f_82481_==-120,"input immutable");
  Path out=Path.of(args[0]);Files.createDirectories(out);FlightHeightTrace.finish(out);check(Files.readString(out.resolve("height-health.txt")).contains("prefetchMode="+(tick20?"tick20":"legacy80")),"health mode truthful");
  System.out.println("PASS prefetch mode="+FlightHeightTrace.prefetchMode()+" checks="+checks);
 }
}
