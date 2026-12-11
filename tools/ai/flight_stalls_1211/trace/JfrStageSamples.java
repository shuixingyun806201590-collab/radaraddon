import jdk.jfr.consumer.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Offline only. Stack-conditioned sample counts; overlapping groups are not additive timings. */
public final class JfrStageSamples {
    private static final Map<String,String> ANCHORS=Map.ofEntries(
        Map.entry("texture", "net.minecraft.client.renderer.texture.TextureManager.m_7673_"),
        Map.entry("hud", "net.minecraftforge.client.gui.overlay.ForgeGui.m_280421_"),
        Map.entry("clientEntities", "net.minecraft.client.multiplayer.ClientLevel.m_104804_"),
        Map.entry("clientTick", "net.minecraft.client.Minecraft.m_91398_"),
        Map.entry("world", "net.minecraft.client.renderer.LevelRenderer.m_109599_"),
        Map.entry("serverEntities", "net.minecraft.server.level.ServerLevel.m_8647_"),
        Map.entry("serverBlocks", "net.minecraft.world.level.Level.m_46463_"),
        Map.entry("serverGap", "net.minecraft.server.MinecraftServer.m_130012_"));
    public static void main(String[] args) throws Exception {
        Path path=Path.of(args[0]);
        if(!Files.isRegularFile(path.resolveSibling("process-exit.json")))throw new IllegalStateException("Wait for measured client exit");
        Instant start=Instant.parse(args[1]),end=Instant.parse(args[2]);
        var grouped=new TreeMap<String,Map<String,Long>>();var totals=new TreeMap<String,Long>();
        try(var recording=new RecordingFile(path)) {
            while(recording.hasMoreEvents()) {
                var event=recording.readEvent();String type=event.getEventType().getName();
                if(!type.equals("jdk.ExecutionSample")&&!type.equals("jdk.NativeMethodSample"))continue;
                if(event.getStartTime().isBefore(start)||!event.getStartTime().isBefore(end)||event.getStackTrace()==null)continue;
                var thread=event.getThread("sampledThread");if(thread==null)continue;
                var frames=event.getStackTrace().getFrames();if(frames.isEmpty())continue;
                var methods=new ArrayList<String>();
                for(var frame:frames)methods.add(frame.getMethod().getType().getName()+"."+frame.getMethod().getName());
                String leaf=String.join(" > ",methods.subList(0,Math.min(9,methods.size())));
                var groups=new ArrayList<String>();
                if(thread.getJavaName().equals("flight-trace-writer"))groups.add("writer");
                for(var anchor:ANCHORS.entrySet())if(methods.contains(anchor.getValue()))groups.add(thread.getJavaName()+":"+anchor.getKey());
                for(String group:groups) {
                    totals.merge(group,1L,Long::sum);
                    grouped.computeIfAbsent(group,k->new HashMap<>()).merge(leaf,1L,Long::sum);
                }
            }
        }
        System.out.println("Counts of matching stack samples; nested groups overlap, not elapsed time.");
        for(var group:grouped.entrySet()) {
            System.out.println("GROUP "+group.getKey()+" samples="+totals.get(group.getKey()));
            group.getValue().entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed())
                .limit(12).forEach(e->System.out.println(e.getValue()+" "+e.getKey()));
        }
    }
}
