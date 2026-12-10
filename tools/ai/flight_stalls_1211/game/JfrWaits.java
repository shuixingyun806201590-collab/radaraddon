import jdk.jfr.consumer.*;
import java.nio.file.*;
import java.util.*;
public class JfrWaits {
 public static void main(String[] a)throws Exception{
  Map<String,Long> waits=new HashMap<>(),hot=new HashMap<>();
  try(var r=new RecordingFile(Path.of(a[0]))){while(r.hasMoreEvents()){
   var e=r.readEvent();if(a.length>2&&(e.getStartTime().isBefore(java.time.Instant.parse(a[1]))||e.getStartTime().isAfter(java.time.Instant.parse(a[2]))))continue;
   String type=e.getEventType().getName();var t=e.hasField("sampledThread")?e.getThread("sampledThread"):e.getThread();
   if(t==null||(!"Server thread".equals(t.getJavaName())&&!"Render thread".equals(t.getJavaName()))||e.getStackTrace()==null)continue;
   boolean wait=type.equals("jdk.ThreadPark")||type.equals("jdk.ThreadSleep")||type.equals("jdk.JavaMonitorEnter")||type.equals("jdk.JavaMonitorWait");
   if(!wait&&!type.equals("jdk.ExecutionSample")&&!type.equals("jdk.NativeMethodSample"))continue;
   StringBuilder key=new StringBuilder(t.getJavaName()+" "+type);int n=0;
   for(var frame:e.getStackTrace().getFrames()){if(n++==22)break;key.append(" > ").append(frame.getMethod().getType().getName()).append('.').append(frame.getMethod().getName());}
   (wait?waits:hot).merge(key.toString(),wait?e.getDuration().toMillis():1,Long::sum);
  }}
  System.out.println("WAIT_MS");waits.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(16).forEach(System.out::println);
  System.out.println("CPU_STACK_SAMPLES");hot.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(18).forEach(System.out::println);
 }
}
