package falloutprobe;

import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.*;
import java.util.Set;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Observer only. The pool owns every command, ACK, slot lock, timeout and JVM. */
final class PoolJob {
    private static final Path ROOT=Path.of("/tmp/tk017_pool");
    private static final String CLIENT=System.getProperty("tk017.clientId","");
    private static final String SLOT=System.getProperty("tk017.slot","");
    private static final Path CMD=ROOT.resolve("slot_"+SLOT+"_cmd.json");
    private static final Set<String> SCOPES=Set.of("all","rain","sky","heap","blast");
    private static String last="";
    private static int pollDelay;
    static Path archive;
    static String task,scope;
    static String marker;
    static boolean poll(Minecraft mc) throws Exception {
        if(!SLOT.matches("[01]")||!CLIENT.matches("[a-z0-9]{32}")||++pollDelay%5!=0)return false;
        if(!CLIENT.equals(System.getenv("TK017_CLIENT_ID"))||!SLOT.equals(System.getenv("TK017_SLOT"))||
                !ROOT.toString().equals(System.getProperty("tk017.root"))||
                !ROOT.toString().equals(System.getenv("TK017_POOL_ROOT")))return false;
        if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        if(!Board.game.equals(ROOT.resolve("clients").resolve(CLIENT))||
                !Board.game.equals(mc.gameDirectory.toPath().toRealPath())||!ROOT.equals(ROOT.toRealPath()))return false;
        if(!ProcessHandle.of(Long.parseLong(System.getProperty("tk017.workerPid"))).map(ProcessHandle::isAlive).orElse(false))return false;
        if(!Files.isRegularFile(CMD,NOFOLLOW_LINKS)||Files.size(CMD)>65536)return false;
        var cmd=JsonParser.parseString(Files.readString(CMD)).getAsJsonObject();
        if(!"run".equals(cmd.get("action").getAsString())||!CLIENT.equals(cmd.get("client_id").getAsString()))return false;
        String id=cmd.get("id").getAsString();
        if(id.equals(last))return false;
        var spec=cmd.getAsJsonObject("scene");
        if(!spec.has("fallout")||!spec.getAsJsonPrimitive("fallout").isBoolean()||!spec.get("fallout").getAsBoolean())return false;
        if(!spec.has("await_marker"))return false;
        String markerName=spec.get("await_marker").getAsString();
        if(!markerName.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,95}[.]done"))throw new IOException("Invalid marker");
        String name=cmd.get("task_id").getAsString();
        if(!name.matches("[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,95}"))throw new IOException("Invalid task id");
        String group=spec.has("fallout_stage")?spec.get("fallout_stage").getAsString():"all";
        if(!SCOPES.contains(group))throw new IOException("Invalid fallout_stage");
        // A repeated command must not inherit a stale completion marker.
        if(Files.exists(Board.game.resolve(markerName),NOFOLLOW_LINKS))return false;
        Path parent=ROOT.resolve("fallout");
        try{Files.createDirectory(parent);}catch(FileAlreadyExistsException existing){}
        if(!Files.isDirectory(parent,NOFOLLOW_LINKS)||!parent.equals(parent.toRealPath()))throw new IOException("Unowned fixture output");
        task=name;scope=group;marker=markerName;
        archive=Files.createDirectory(parent.resolve(name));
        Files.createDirectory(archive.resolve("screenshots"));
        Path shots=Board.game.resolve("screenshots");
        if(!Files.exists(shots,NOFOLLOW_LINKS))Files.createDirectory(shots);
        if(!Files.isDirectory(shots,NOFOLLOW_LINKS))throw new IOException("Unowned screenshots");
        last=id;
        return true;
    }
    static boolean included(int id) {
        return switch(scope){
            case "rain" -> id<=3;
            case "sky" -> id>=3&&id<=12&&id!=9;
            case "heap" -> id==9;
            case "blast" -> id>=13;
            default -> true;
        };
    }
    static int next(int from) {
        while(from<Board.labels.length&&!included(from))from++;
        return from;
    }
    static void note(String line) throws IOException{
        Files.writeString(archive.resolve("checks.txt"),line,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        Files.writeString(Board.game.resolve("checks.txt"),line,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        System.out.print("[FalloutProbe] "+line);
    }
    static void save(String name) throws IOException {
        Path raw=Board.game.resolve("screenshots").resolve(task+"-"+name+".png");
        if(!Files.isRegularFile(raw,NOFOLLOW_LINKS))throw new IOException("Missing screenshot "+name);
        try(var image=new RandomAccessFile(raw.toFile(),"r")){
            if(image.length()<45||image.readLong()!=0x89504e470d0a1a0aL)throw new IOException("Invalid PNG "+name);
            image.seek(image.length()-8);
            if(image.readLong()!=0x49454e44ae426082L)throw new IOException("Incomplete PNG "+name);
        }
        Files.copy(raw,archive.resolve("screenshots").resolve(name+".png"));
    }
    static void finish(boolean ok) throws IOException {
        // One local result file, never the driver's receipt file.
        Path tmp=Files.createTempFile(Board.game,".fallout-done-",".tmp");
        Files.writeString(tmp,ok?"ok":"fail");
        Files.move(tmp,Board.game.resolve(marker),StandardCopyOption.ATOMIC_MOVE);
    }
}
