import jdk.jfr.consumer.*;
import java.nio.file.*;
public class JfrLoad {
 public static void main(String[] args)throws Exception {
  try(var file=new RecordingFile(Path.of(args[0]))){while(file.hasMoreEvents()){
   var e=file.readEvent();if(e.getEventType().getName().equals("jdk.CPULoad"))System.out.println(e);
  }}
 }
}
