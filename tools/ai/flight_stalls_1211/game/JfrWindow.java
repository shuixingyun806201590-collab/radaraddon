import jdk.jfr.consumer.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
public class JfrWindow {
 public static void main(String[] args)throws Exception {
  Instant from=Instant.parse(args[1]),to=Instant.parse(args[2]);Map<String,Integer> counts=new TreeMap<>();
  try(var file=new RecordingFile(Path.of(args[0]))){while(file.hasMoreEvents()){
   var event=file.readEvent();if(event.getStartTime().isAfter(to)||event.getEndTime().isBefore(from))continue;
   String name=event.getEventType().getName();counts.merge(name,1,Integer::sum);
   if(name.equals("jdk.GCPhasePause")||name.equals("jdk.SafepointBegin")||name.equals("jdk.ExecuteVMOperation")||name.equals("jdk.ThreadCPULoad")&&event.getThread()!=null&&"Render thread".equals(event.getThread().getJavaName()))System.out.println(event);
  }}
  counts.forEach((k,v)->System.out.println(k+" "+v));
 }
}
