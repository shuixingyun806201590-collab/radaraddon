package com.yourname.radaraddon.client.eo;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.eo.net.*;

/** Local camera never waits on server state. This bridge only confirms interaction authority. */
public final class EoClientSession {
    private static BlockPos pos;
    private static UUID session;
    private static boolean confirmed;
    private static long sequence, lastTick=-1;
    private static EoStatePacket state;
    private static long receivedNanos;
    private static float yaw,pitch,zoom=.28f;
    private EoClientSession() {}
    public static void begin(BlockPos p){if(session!=null)end();pos=p.immutable();session=UUID.randomUUID();confirmed=false;sequence=0;lastTick=-1;state=null;
        EoNetwork.send(new EoIntentPacket(pos,session,0,EoAction.BEGIN,0,0,zoom,0,1688,0,null));}
    /** A rack seeker session for the corner tile: no full-screen view is entered. */
    public static void beginSubview(BlockPos p){beginSubview(p,false);}
    public static void beginSubview(BlockPos p,boolean mouseFlight){if(session!=null)end();pos=p.immutable();session=UUID.randomUUID();confirmed=false;sequence=0;lastTick=-1;state=null;
        EoNetwork.send(new EoIntentPacket(pos,session,0,EoAction.BEGIN,0,0,zoom,mouseFlight?EoIntentPacket.BEGIN_FLIGHT_SUBVIEW:EoIntentPacket.BEGIN_SUBVIEW,1688,0,null));}
    public static BlockPos position(){return pos;}
    public static boolean ready(){return pos!=null&&session!=null&&confirmed;}
    public static UUID sessionId(){return session;}
    public static long lastSentSequence(){return sequence-1;}
    /** Release a delayed native ENTER grant without touching any newer rack session. */
    static void releaseUnusedGrant(BlockPos p) {
        if (p.equals(pos) || net.minecraft.client.Minecraft.getInstance().getConnection() == null) return;
        UUID unused = UUID.randomUUID();
        EoNetwork.send(new EoIntentPacket(p,unused,0,EoAction.BEGIN,0,0,zoom,0,1688,0,null));
        EoNetwork.send(new EoIntentPacket(p,unused,0,EoAction.EXIT,0,0,zoom,0,1688,0,null));
    }
    public static void requestEnter(){EoNetwork.send(new EoIntentPacket(BlockPos.ZERO,UUID.randomUUID(),0,EoAction.ENTER,0,0,.28f,0,1688,0,null));}
    static void requestFlightEnter(){EoNetwork.send(new EoIntentPacket(BlockPos.ZERO,UUID.randomUUID(),0,EoAction.ENTER,0,0,.28f,EoIntentPacket.ENTER_FLIGHT_SUBVIEW,1688,0,null));}
    public static EoStatePacket state(){return state;}
    static long silenceNanos(long now) { return confirmed ? Math.max(0, now - receivedNanos) : Long.MAX_VALUE; }
    public static boolean observationFresh(){return ready()&&state!=null&&System.nanoTime()-receivedNanos<500_000_000L;}
    public static void receive(EoStatePacket p){
        if(pos==null||!pos.equals(p.pos))return;
        if(session==null||!session.equals(p.session))return;
        if(!confirmed){if(p.ackSeq!=-1)return;confirmed=true;}
        if(!session.equals(p.session)||p.tick<lastTick||(state!=null&&p.ackSeq<state.ackSeq))return;
        state=p;lastTick=p.tick;receivedNanos=System.nanoTime();
    }
    public static void sendAim(float y,float p,float z){yaw=y;pitch=p;zoom=z;action(EoAction.AIM);}
    /** World look angles (and the held sight point, if any); see {@link EoAction#AIM_WORLD}. */
    public static void sendAimWorld(float y,float p,float z,boolean slewing,net.minecraft.world.phys.Vec3 point){
        yaw=y;pitch=p;zoom=z;
        if(!ready())return;
        EoNetwork.send(new EoIntentPacket(pos,session,sequence++,EoAction.AIM_WORLD,yaw,pitch,zoom,slewing?EoIntentPacket.AIM_SLEWING:0,
                state==null?1688:state.laserCode,state==null?0:state.group,state==null?null:state.selectedSource,point));
    }
    public static void action(EoAction action){
        action(action,state==null?0:state.seekerMode);
    }
    static void trackTurret(){action(EoAction.TRACK,EoIntentPacket.TRACK_TURRET);}
    private static void action(EoAction action,int mode){
        if(!ready())return;
        EoNetwork.send(new EoIntentPacket(pos,session,sequence++,action,yaw,pitch,zoom,
                mode,state==null?1688:state.laserCode,state==null?0:state.group,
                state==null?null:state.selectedSource));
    }
    public static void configure(int head,int code,int group,UUID source){
        if(ready())EoNetwork.send(new EoIntentPacket(pos,session,sequence++,EoAction.CONFIG,yaw,pitch,zoom,head,code,group,source));
    }
    private static final java.util.Map<UUID,Integer> FLIGHTS=new java.util.LinkedHashMap<>();
    public static void flight(EoFlightPacket p){FLIGHTS.put(p.missile(),p.mode());while(FLIGHTS.size()>256)FLIGHTS.remove(FLIGHTS.keySet().iterator().next());}
    public static int flightMode(UUID id){return FLIGHTS.getOrDefault(id,-1);}
    private static UUID tvMissile,tvSession;
    private static long tvSequence;
    public static void television(UUID missile,net.minecraft.world.phys.Vec3 direction,boolean clear){
        if(missile==null)return;
        boolean begin=!missile.equals(tvMissile);
        if(begin){tvMissile=missile;tvSession=UUID.randomUUID();tvSequence=0;}
        EoNetwork.send(new EoTvIntentPacket(missile,tvSession,tvSequence++,begin,clear,direction==null?net.minecraft.world.phys.Vec3.ZERO:direction));
        if(clear){tvMissile=null;tvSession=null;}
    }
    public static void end(){
        if(pos!=null&&session!=null&&net.minecraft.client.Minecraft.getInstance().getConnection()!=null)
            EoNetwork.send(new EoIntentPacket(pos,session,sequence++,EoAction.EXIT,yaw,pitch,zoom,0,1688,0,null));
        pos=null;session=null;confirmed=false;state=null;lastTick=-1;
    }
    public static void resetLocal(){pos=null;session=null;confirmed=false;state=null;lastTick=-1;sequence=0;FLIGHTS.clear();tvMissile=null;tvSession=null;tvSequence=0;}
}
