import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import jdk.jfr.consumer.*;

public class FrameEvents {
    static long ns(Instant t){return t.getEpochSecond()*1_000_000_000L+t.getNano();}
    public static void main(String[] args)throws Exception{
        ArrayList<long[]> spans=new ArrayList<>();
        for(String row:Files.readAllLines(Path.of(args[1]))){
            String[] c=row.split("\t");
            if(c.length>=2)spans.add(new long[]{Long.parseLong(c[0]),Long.parseLong(c[1])});
        }
        Set<String> global=Set.of("jdk.SafepointBegin","jdk.SafepointStateSynchronization","jdk.ExecuteVMOperation","jdk.GCPhasePause","jdk.CPULoad","jdk.GarbageCollection");
        Set<String> timed=Set.of("jdk.ExecutionSample","jdk.NativeMethodSample","jdk.ThreadPark","jdk.JavaMonitorWait","jdk.JavaMonitorEnter","jdk.FileRead","jdk.FileWrite","jdk.ZAllocationStall","jdk.ThreadCPULoad","jdk.ZPageAllocation");
        try(var reader=new RecordingFile(Path.of(args[0]));var out=Files.newBufferedWriter(Path.of(args[2]))){
            out.write("start\tend\tkind\tid\tthread\tosThread\tdetail\tstack\n");
            while(reader.hasMoreEvents()){
                var e=reader.readEvent();String k=e.getEventType().getName();
                if(!global.contains(k)&&!timed.contains(k))continue;
                long a=ns(e.getStartTime()),b=ns(e.getEndTime());
                boolean hit=false;for(long[] s:spans)if(a<=s[1]&&b>=s[0]){hit=true;break;}
                if(!hit)continue;
                var t=k.endsWith("Sample")?e.getThread("sampledThread"):e.getThread();
                long id=t==null?-1:t.getJavaThreadId();
                String thread=t==null?"":t.getJavaName(),os=t==null?"":t.getOSName();
                if(!global.contains(k)&&id!=1&&!"Render thread".equals(thread)&&!"Render thread".equals(os))continue;
                String detail="";
                if(k.equals("jdk.ThreadPark")){var c=e.getClass("parkedClass");detail=c==null?"":c.getName();}
                if(k.equals("jdk.JavaMonitorEnter")){var prev=e.getThread("previousOwner");detail=e.getClass("monitorClass").getName()+" owner="+(prev==null?"":prev.getJavaName());}
                if(k.equals("jdk.ExecuteVMOperation")){detail=e.getString("operation");}
                if(k.equals("jdk.CPULoad"))detail=e.getFloat("jvmUser")+","+e.getFloat("jvmSystem")+","+e.getFloat("machineTotal");
                if(k.equals("jdk.GarbageCollection"))detail=e.getString("name")+","+e.getString("cause");
                if(k.equals("jdk.ThreadCPULoad"))detail=e.getFloat("user")+","+e.getFloat("system");
                var stack=new StringJoiner(";");
                if(e.getStackTrace()!=null)for(var frame:e.getStackTrace().getFrames()){var m=frame.getMethod();stack.add(m.getType().getName()+"."+m.getName()+":"+frame.getLineNumber());}
                out.write(a+"\t"+b+"\t"+k+"\t"+id+"\t"+thread+"\t"+os+"\t"+detail+"\t"+stack+"\n");
            }
        }
    }
}
