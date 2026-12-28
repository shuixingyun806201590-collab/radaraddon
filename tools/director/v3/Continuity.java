package field92probe;

import com.google.gson.JsonParser;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.client.ClientPacketHooks;
import com.yourname.radaraddon.network.NukeSpectaclePacket;
import com.yourname.radaraddon.network.WariumBlastFxPacket;
import java.io.*;
import java.lang.invoke.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/** Replay observed client deliveries in arrival order. The take supplies their recorded audio. */
public final class Continuity {
    private static final Map<Integer,List<Object>> fx=new HashMap<>();
    private static final Set<String> tracer=new HashSet<>();
    private static final Map<String,Map<Integer,FilmRound>> rounds=new HashMap<>();
    private static final Map<String,NavigableMap<Integer,FilmInfantry>> soldiers=new HashMap<>();
    private static final int[] server=new int[6000];
    private static VarHandle key;
    private static EntityDataAccessor<Byte> kind,kit,pose,shot;
    private static int previous=-1,count,played,sampled,restored;
    private static final Map<String,Double> shellTimes=new HashMap<>();
    private static final Map<Entity,Integer> lastStride=new WeakHashMap<>();
    private static int shells,spectacles,blasts,playedSpectacles,playedBlasts;
    private static boolean emitting;
    static volatile int recording=-1;
    static void restore(Path raw)throws IOException{
        if(count!=0 || !V3.replay)throw new IOException("not an empty playback");
        try(var f=new DataInputStream(new BufferedInputStream(Files.newInputStream(raw)))){
            while(f.available()!=0){
                int tick=f.readInt();String name=f.readUTF();int size=f.readInt();
                if(++count>65536 || size<=0 || size>65536 || tick<0 || tick>=6000)throw new IOException("bad capture");
                byte[] data=new byte[size];f.readFully(data);
                var b=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(data));
                try{
                    Object p=switch(name){
                        case "ClientboundLevelParticlesPacket" -> new ClientboundLevelParticlesPacket(b);
                        case "NukeSpectaclePacket" -> {spectacles++;yield NukeSpectaclePacket.decode(b);}
                        case "WariumBlastFxPacket" -> {blasts++;yield WariumBlastFxPacket.decode(b);}
                        default -> throw new IOException(name);
                    };
                    if(b.isReadable())throw new IOException("incomplete packet");
                    fx.computeIfAbsent(tick,k->new ArrayList<>()).add(p);
                }finally{b.release();}
            }
        }
        if(count!=16347||spectacles!=8||blasts!=8)throw new IOException("packet count mismatch");
    }
    private Continuity(){}
    public static void receive(ClientboundLevelParticlesPacket packet){capture(packet);}
    public static void receive(NukeSpectaclePacket packet){
        if(!capture(packet))return;
        spectacles++;
        V3.note("FX_PACKET spectacle t="+recording+" kind="+packet.kind+" pos="+packet.x+","+packet.y+","+packet.z);
    }
    public static void receive(WariumBlastFxPacket packet){
        if(!capture(packet))return;
        blasts++;
        V3.note("FX_PACKET warium t="+recording+" power="+packet.power+" pos="+packet.x+","+packet.y+","+packet.z);
    }
    private static boolean capture(Object packet){
        int tick=recording;
        if(emitting || packet==null || tick<0 || tick>=6000 || !Minecraft.getInstance().isSameThread())return false;
        if(count>=65536){V3.fail(new IllegalStateException("native particle budget"));return false;}
        fx.computeIfAbsent(tick,k->new ArrayList<>()).add(packet);
        count++;
        return true;
    }
    @SuppressWarnings("unchecked")
    static void load(Path file)throws Exception{
        Arrays.fill(server,-1);
        tracer.clear();
        rounds.clear();
        key=V3.bind(Class.forName("com.yourname.radaraddon.client.director.DirectorActor"),"id");
        kind=(EntityDataAccessor<Byte>)V3.bind(SoldierMob.class,"DATA_KIND").get();
        kit=(EntityDataAccessor<Byte>)V3.bind(SoldierMob.class,"KIT").get();
        pose=(EntityDataAccessor<Byte>)V3.bind(SoldierMob.class,"DATA_POSE").get();
        shot=(EntityDataAccessor<Byte>)V3.bind(SoldierMob.class,"DATA_FIRE").get();
        try(BufferedReader stream=Files.newBufferedReader(file)){
            for(String line;(line=stream.readLine())!=null;){
                String[] p=line.split(" ",4);
                if(p.length<4)continue;
                int rec=Integer.parseInt(p[1]);
                if(rec<0)continue;
                if(p[2].equals("CLOCK"))server[Integer.parseInt(p[3].split(" ")[0])]=rec;
                if(p[2].equals("WING_JOIN")&&p[3].contains("tracer=true")){
                    for(String word:p[3].split(" "))if(word.startsWith("uuid="))tracer.add("proj_"+word.substring(5));
                }
                if(p[2].equals("WING_AMMO")){
                    var actor=JsonParser.parseString(p[3]).getAsJsonObject();
                    String id=actor.get("id").getAsString();
                    if(!tracer.contains(id))continue;
                    var xyz=actor.getAsJsonArray("pos");
                    Vec3 point=new Vec3(xyz.get(0).getAsDouble(),xyz.get(1).getAsDouble(),xyz.get(2).getAsDouble());
                    if(!Double.isFinite(point.lengthSqr()))throw new IOException("invalid CBC position "+id);
                    var path=rounds.computeIfAbsent(id,k->new HashMap<>());
                    var prev=path.get(rec-1);
                    double distance=prev==null?0:prev.travel()+point.distanceTo(prev.point());
                    if(path.put(rec,new FilmRound(point,distance))!=null)throw new IOException("duplicate CBC sample "+id);
                    continue;
                }
                if(!p[2].equals("INF"))continue;
                var f=p[3].split(" ");
                soldiers.computeIfAbsent("living_"+f[3],k->new TreeMap<>()).put(rec,new FilmInfantry(
                    Byte.parseByte(f[5]),Byte.parseByte(f[6]),Byte.parseByte(f[7]),(byte)Integer.parseInt(f[16]),
                    Float.parseFloat(f[13]),Float.parseFloat(f[14])));
            }
        }
        V3.report("native state soldiers="+soldiers.size()+" packets="+count+" tracer="+tracer.size()
                +" spectacles="+spectacles+" warium="+blasts);
    }
    public static void pose(Entity entity,Object actor,double time){
        if(key==null)return;
        String id=(String)key.get(actor);
        if(entity instanceof rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile big) {
            if(entity.getDeltaMovement().lengthSqr()>1e-6) {
                big.setOrientation(entity.getDeltaMovement());
                // Repeated draws of one source frame while the PNG queue drains
                // must not consume the entire proof budget before impact.
                if(Pickup.front && shells<512 && !Objects.equals(shellTimes.put(id,time),time)) {
                    shells++;
                    V3.report("CBC_MODEL "+id+" source="+time+" pos="
                    +Armor.pos(entity.position())+" axis="+Armor.pos(big.getOrientation()));
                }
            }
            return;
        }
        if(entity instanceof AbstractAutocannonProjectile c && tracer.contains(id)){
            c.setTracer(true);
            // CBC uses xOld and accumulated travel. Never bridge a gap or extrapolate a muzzle.
            var path=rounds.get(id);
            int rec=server[(int)time];
            if(path==null || rec<1)return;
            var now=path.get(rec);
            var prev=path.get(rec-1);
            if(now==null || prev==null)return;
            Vec3 delta=now.point().subtract(prev.point());
            if(delta.lengthSqr()==0)return;
            // Name the declaring Minecraft type so Forge remaps these fields even without CBC as a remapper library.
            entity.xOld=prev.point().x;
            entity.yOld=prev.point().y;
            entity.zOld=prev.point().z;
            c.setOrientation(delta);
            c.setTotalDisplacement(now.travel());
            restored++;
            return;
        }
        if(!(entity instanceof SoldierMob))return;
        var table=soldiers.get(id);
        if(table==null)return;
        var row=table.floorEntry(server[(int)time]);
        if(row==null)return;
        var snap=row.getValue();
        var data=entity.getEntityData();
        data.set(kind,snap.kind());data.set(kit,snap.kit());data.set(pose,snap.pose());data.set(shot,snap.fire());
        var soldier=(LivingEntity)entity;
        if(!Objects.equals(lastStride.put(entity,(int)time),(int)time)){
            soldier.walkAnimation.update((float)Math.min(1,soldier.getDeltaMovement().horizontalDistance()*4),.4f);
        }
        soldier.yBodyRot=soldier.yBodyRotO=snap.body();
        soldier.yHeadRot=soldier.yHeadRotO=snap.head();
        sampled++;
    }
    public static void emit(double time){
        if(key==null)return;
        int now=(int)time;
        SingleParticles.begin(time,previous);
        if(now==previous)return;
        int first=previous<0||now<previous||now-previous>3?now:previous+1;
        previous=now;
        var connection=Minecraft.getInstance().getConnection();
        if(connection==null)return;
        emitting=true;
        try{
            for(int t=first;t<=now;t++){
                if(t>first)SingleParticles.advance(t-1);
                var queue=fx.get(t);
                if(queue==null)continue;
                for(var packet:queue){
                    if(packet instanceof ClientboundLevelParticlesPacket p)connection.handleParticleEvent(p);
                    else if(packet instanceof NukeSpectaclePacket p){
                        ClientPacketHooks.nukeSpectacle(p.playAudio?new NukeSpectaclePacket(p.x,p.y,p.z,p.kind,false):p);
                        playedSpectacles++;
                    } else if(packet instanceof WariumBlastFxPacket p){
                        ClientPacketHooks.wariumBlastFx(p.playAudio?new WariumBlastFxPacket(p.x,p.y,p.z,p.power,false):p);
                        playedBlasts++;
                    }
                    played++;
                }
            }
        } finally {emitting=false;}
    }
    // Local playback also receives the original directional packets. Only the archived projection
    // has a verified packet stream. Match its source and type before omitting a duplicate cue.
    public static boolean delivered(int tick,String detail,double x,double y,double z) {
        if(!V3.replay || !SingleParticles.active())return false;
        var type=switch(detail){
            case "shellrack_blast" -> com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.SPARK_2.get();
            case "shellrack_flames" -> com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.SHELLRACKEXPLODEPRACTICLEORANGE.get();
            default -> null;
        };
        if(type==null)return false;
        // Rig events lag the original deliveries by up to the recorder's 12-tick alignment interval.
        for(int t=Math.max(SingleParticles.first(),tick-12);t<=tick;t++) {
            var queue=fx.get(t);
            if(queue==null)continue;
            for(var item:queue)if(item instanceof ClientboundLevelParticlesPacket p && p.getParticle().getType()==type
                    && p.getCount()==0 && Math.abs(p.getX()-x)<=3.01 && Math.abs(p.getY()-y)<=2.01
                    && Math.abs(p.getZ()-z)<=3.01)return true;
        }
        return false;
    }
    static void report(){V3.report("original packet deliveries="+played+" soldier samples="+sampled+" CBC tracer samples="+restored
            +" spectacle deliveries="+playedSpectacles+" warium deliveries="+playedBlasts);
        SingleParticles.report();
        shells=0;
        shellTimes.clear();
        previous=-1;
    }
}
record FilmInfantry(byte kind,byte kit,byte pose,byte fire,float body,float head){}
record FilmRound(Vec3 point,double travel){}
