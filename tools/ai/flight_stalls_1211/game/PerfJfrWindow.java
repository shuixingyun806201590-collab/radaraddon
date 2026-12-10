import jdk.jfr.consumer.*;
import java.nio.file.*;
import java.util.*;
public class PerfJfrWindow {
 static void add(Map<String,Long> m,String k,long v){m.merge(k,v,Long::sum);}
 static void top(String title,Map<String,Long> map,int n){System.out.println(title);map.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(n).forEach(x->System.out.println(x.getValue()+" "+x.getKey()));}
 public static void main(String[] args)throws Exception{
  Map<String,Long> totals=new HashMap<>(),render=new HashMap<>(),server=new HashMap<>(),alloc=new HashMap<>(),gc=new HashMap<>();Set<Long> first=new HashSet<>();
  try(var f=new RecordingFile(Path.of(args[0]))){while(f.hasMoreEvents()){
   var e=f.readEvent();if(args.length>2&&(e.getStartTime().isBefore(java.time.Instant.parse(args[1]))||e.getStartTime().isAfter(java.time.Instant.parse(args[2]))))continue;String type=e.getEventType().getName();var t=e.hasField("sampledThread")?e.getThread("sampledThread"):e.getThread();String thread=t==null?"?":t.getJavaName();
   if(type.equals("jdk.ExecutionSample")||type.equals("jdk.NativeMethodSample")){
    add(totals,thread,1);var dest=thread.equals("Render thread")?render:thread.equals("Server thread")?server:null;
    if(dest!=null&&e.getStackTrace()!=null){Set<String> seen=new HashSet<>();for(var frame:e.getStackTrace().getFrames()){
     String key=frame.getMethod().getType().getName()+"."+frame.getMethod().getName();if(seen.add(key))add(dest,key,1);
    }}
   }
   if(type.equals("jdk.ObjectAllocationSample")&&t!=null&&!first.add(t.getJavaThreadId())){
    String key=thread+" "+e.getClass("objectClass").getName();if(e.getStackTrace()!=null){int n=0;for(var frame:e.getStackTrace().getFrames()){if(n++==5)break;key+=" > "+frame.getMethod().getType().getName()+"."+frame.getMethod().getName();}}add(alloc,key,e.getLong("weight"));
   }
   if(type.equals("jdk.GCPhasePause")){add(gc,"pauseCount",1);add(gc,"pauseTotalUs",e.getDuration().toNanos()/1000);gc.merge("pauseMaxUs",e.getDuration().toNanos()/1000,Math::max);}
  }}
  top("THREAD_SAMPLES",totals,20);top("RENDER_INCLUSIVE",render,55);top("SERVER_INCLUSIVE",server,100);top("ALLOCATION_ESTIMATES_BYTES",alloc,20);top("GC",gc,4);
 }
}
