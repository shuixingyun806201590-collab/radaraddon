package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.gps.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import java.util.*;

/** Client bridge for server-owned base terrain. All methods run on the client thread. */
public final class WorldMapPreview {
    private static final ArrayDeque<GpsMapSample> READY=new ArrayDeque<>();
    private static final Map<GpsMapTileKey,Long> PENDING=new HashMap<>();
    private static final LinkedHashMap<GpsMapTileKey,WorldMapPreviewCache> COMPLETE=new LinkedHashMap<>(32,.75f,true);
    // A mask costs much less than retaining every height/colour. A void patch may survive full-payload eviction.
    private static final LinkedHashMap<GpsMapTileKey,Long> EMPTY_COLUMNS=new LinkedHashMap<>(32,.75f,true);
    private static ClientLevel owner;
    private static Connection connection;
    private static String dimension="";
    private static long session=System.nanoTime(),cooldownUntil;
    private static boolean unavailable;
    private static String status="种子底图：等待服务器";
    private WorldMapPreview(){}

    public static void onLogout(){owner=null;connection=null;dimension="";session++;cooldownUntil=0;unavailable=false;READY.clear();PENDING.clear();COMPLETE.clear();EMPTY_COLUMNS.clear();status="种子底图：等待服务器";}
    public static String status(){return status;}
    public static boolean unavailable(){return unavailable;}
    /** Genuine empty columns in an accepted OK reply. They deliberately have no GPS colour. */
    static long emptySamples(int x,int z,int step){
        return EMPTY_COLUMNS.getOrDefault(new GpsMapTileKey(x,z,step),0L);
    }
    public static GpsMapSample poll(){if(!currentOwner()){onLogout();return null;}return READY.pollFirst();}
    private static boolean currentOwner(){Minecraft mc=Minecraft.getInstance();return owner!=null&&mc.level==owner&&mc.getConnection()!=null
            &&mc.getConnection().getConnection()==connection&&dimension.equals(owner.dimension().location().toString());}
    public static void tick(Minecraft mc,ClientLevel level){
        Connection current=mc.getConnection()==null?null:mc.getConnection().getConnection();
        if(level==null||mc.level!=level||current==null){if(owner!=null)onLogout();return;}
        String dim=level.dimension().location().toString();
        if(level!=owner||connection!=current||!dimension.equals(dim)){onLogout();owner=level;connection=current;dimension=dim;}
        if(!GpsMapNetwork.present(current)){unavailable=true;status="种子底图：服务器不支持；使用实际探测地图";return;}
        long now=System.nanoTime();if(unavailable&&now>=cooldownUntil)unavailable=false;
        boolean expired=PENDING.entrySet().removeIf(e->now-e.getValue()>15_000_000_000L);
        if(expired){status="种子底图：服务器响应超时，稍后重试";cooldownUntil=now+2_000_000_000L;}
    }
    /** True means accepted/already queued; false is backpressure or unavailable, so callers may retry. */
    public static boolean request(Minecraft mc,ClientLevel level,int wx,int wz,int step){
        tick(mc,level);if(level==null||owner!=level||!GpsMapRules.step(step))return false;
        if(mc.getConnection()==null||!GpsMapNetwork.present(mc.getConnection().getConnection())){unavailable=true;status="种子底图：服务器不支持；使用实际探测地图";return false;}
        int x=GpsMapRules.origin(wx,step),z=GpsMapRules.origin(wz,step);
        if(!GpsMapRules.tile(x,z,step))return false;
        GpsMapTileKey key=new GpsMapTileKey(x,z,step);
        long now=System.nanoTime();
        if(PENDING.containsKey(key))return true;
        WorldMapPreviewCache cached=COMPLETE.get(key);
        if(cached!=null)return replay(cached,now);
        if(now<cooldownUntil||PENDING.size()>=GpsMapRules.MAX_CLIENT_PENDING||READY.size()>768)return false;
        unavailable=false;PENDING.put(key,now);
        try{GpsMapNetwork.send(new GpsMapRequestPacket(session,x,z,step));}
        catch(RuntimeException disconnected){PENDING.remove(key);status="种子底图：连接不可用，稍后重试";cooldownUntil=now+2_000_000_000L;return false;}
        status="种子底图：后台生成（预测地形）";return true;
    }
    /** Invoked through SafeClientDispatch; dedicated servers never load this class. */
    public static void accept(GpsMapResponsePacket reply){
        Minecraft mc=Minecraft.getInstance();
        if(!currentOwner()||reply.session()!=session||!reply.dimension().equals(dimension))return;
        GpsMapTileKey key=reply.key();if(PENDING.remove(key)==null)return;
        long now=System.nanoTime();
        if(reply.status()!=GpsMapRules.OK){
            unavailable=reply.status()==GpsMapRules.UNSUPPORTED||reply.status()==GpsMapRules.FAILED;
            status=switch(reply.status()){
                case GpsMapRules.UNSUPPORTED->"种子底图：此世界生成器未适配；使用实际探测地图";
                case GpsMapRules.BUSY->"种子底图：服务器忙，稍后重试";
                case GpsMapRules.OUTSIDE->"种子底图：超出玩家周边64km预览范围";
                default->"种子底图：此维度生成失败；使用实际探测地图";
            };
            // A fast observer can cross the range boundary while a request is in transit.
            // A single OUTSIDE tile must not stall every in-range aircraft for a minute.
            cooldownUntil=now+(unavailable?60_000_000_000L:2_000_000_000L);return;
        }
        WorldMapPreviewCache cached=new WorldMapPreviewCache(reply);
        if(cached.emptySamples!=0){
            EMPTY_COLUMNS.put(key,cached.emptySamples);
            if(EMPTY_COLUMNS.size()>4096)EMPTY_COLUMNS.remove(EMPTY_COLUMNS.keySet().iterator().next());
        }else EMPTY_COLUMNS.remove(key);
        COMPLETE.put(key,cached);while(COMPLETE.size()>256)COMPLETE.remove(COMPLETE.keySet().iterator().next());
        unavailable=false;
        replay(cached,now);
    }
    private static boolean replay(WorldMapPreviewCache cached,long now){
        if(cached.queuedAt!=0&&now-cached.queuedAt<1_000_000_000L)return true;
        if(READY.size()+GpsMapRules.SAMPLES>1024){status="种子底图：显示队列已满，稍后重试";return false;}
        GpsMapResponsePacket reply=cached.response;
        for(int i=0;i<GpsMapRules.SAMPLES;i++)READY.addLast(new GpsMapSample(reply.x()+(i%8)*reply.step(),reply.z()+(i/8)*reply.step(),reply.step(),reply.colors()[i],reply.heights()[i]));
        cached.queuedAt=now;
        status="种子底图：预测地形；实际探测优先覆盖";
        return true;
    }
}
