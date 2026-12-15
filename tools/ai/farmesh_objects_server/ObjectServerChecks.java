package com.yourname.radaraddon.dhground;

import io.netty.buffer.Unpooled;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Real production scheduler/watch and real Netty/Minecraft byte buffer; no server/world is fabricated. */
public final class ObjectServerChecks {
    private static int assertions;
    private static void check(boolean value, String message) { assertions++; if (!value) throw new AssertionError(message); }
    private static DhGroundObjectChunk chunk(int x, int z, long revision) {
        return new DhGroundObjectChunk(x,z,-64,320,revision,new int[257],new short[0],new short[0],new int[0],new byte[0]);
    }
    public static void main(String[] args) {
        for (int radius : new int[]{0,1,2,16,128,257}) for (int sign : new int[]{-1,1}) {
            DhGroundObjectScan scan = new DhGroundObjectScan(); int cx=sign*1874500,cz=-sign*391;
            scan.reset(cx,cz,radius); Set<Long> found=new HashSet<>();
            int count=(radius*2+1)*(radius*2+1);
            for (int i=0;i<count;i++) {
                long key=scan.next();
                check(Math.abs((long)DhGroundObjectChunk.x(key)-cx)<=radius && Math.abs((long)DhGroundObjectChunk.z(key)-cz)<=radius,"spiral bounds");
                check(found.add(key),"spiral duplicate before full pass");
            }
            check(found.size()==count && scan.next()==DhGroundObjectChunk.key(cx,cz),"spiral repeats only after complete pass");
        }
        check(DhGroundObjectScan.within(-1,-1,0,0,256),"negative touching chunk");
        check(DhGroundObjectScan.within(16,0,0,0,256),"partial edge footprint");
        check(!DhGroundObjectScan.within(17,0,0,0,256),"outside radius");
        check(!DhGroundObjectScan.within(Integer.MAX_VALUE,Integer.MIN_VALUE,0,0,4096),"coordinate multiplication cannot overflow");
        DhGroundObjectWatch moving=new DhGroundObjectWatch(null,null,1024,10,0);
        moving.position(-9,0,16);moving.position(-17,0,16);
        var ahead=new java.util.HashSet<Long>();
        var front=new java.util.HashSet<Long>();
        for(int i=1;i<=64;i++){
            long k=moving.next();
            if ((i&3)==1) front.add(k);
            if((i&3)==2){
                int x=DhGroundObjectChunk.x(k),z=DhGroundObjectChunk.z(k);
                check(x>=-16 && x<=-13 && z>=0 && z<=3 && moving.within(x,z),"negative travel page");
                ahead.add(k);
            }
        }
        moving.offer(chunk(-1,0,0));moving.offer(chunk(-2,0,2));
        check(moving.take(64000).revision==2,"complete data wins against nearer preview");
        moving.offer(chunk(-1,0,3));
        check(moving.take(64000).revision==3,"complete data supersedes same chunk preview");
        check(front.contains(DhGroundObjectChunk.key(-15,0))
                && front.contains(DhGroundObjectChunk.key(-7,0)), "loaded front and short view within first four edge choices");
        check(ahead.size()==16,"complete 4x4 forward page within original lookup quota");
        moving.offer(chunk(12,0,4)); moving.offer(chunk(-20,0,4));
        check(moving.take(64000).chunkX==-20,"forward data before rear data of the same quality");
        moving.position(-9,0,16);
        moving.offer(chunk(-20,0,5));
        check(moving.take(64000).chunkX==12,"outstanding sends re-ranked immediately on reversal");
        DhGroundObjectWatch w=new DhGroundObjectWatch(null,null,4096,10,0);
        w.position(0,0,16);
        for(int x=0;x<200;x++)w.offer(chunk(x,0,1));
        check(w.pending.size()==128 && w.pendingBytes<=DhGroundObjectWatch.MAX_PENDING_BYTES,"finite send queue");
        DhGroundObjectChunk closest=w.take(64*1024);
        check(closest.chunkX==0,"nearest-first delivery");
        w.delivered(closest);w.offer(closest);
        check(!w.pending.containsKey(closest.key()),"no duplicate revision send");
        w.offer(chunk(0,0,2));check(w.pending.containsKey(closest.key()),"new material/empty revision eligible");
        check(w.take(1)==null,"peer byte limit respected");
        w.requestRenew(4096,11,2);w.requestRenew(4096,12,4);w.applyQueuedRenew(9);
        check(w.subscription==10,"rapid renew is coalesced until budget cadence");
        w.applyQueuedRenew(10);
        check(w.subscription==12 && w.sent.isEmpty() && w.pending.isEmpty(),"latest token applied, resend state reset");
        w.position(-3000,0,16);w.offer(chunk(0,0,2));w.position(-10000,0,16);
        check(w.pending.isEmpty(),"teleport drops out-of-range pending sends");
        for(int i=0;i<9000;i++)w.delivered(chunk(i,0,i));
        check(w.sent.size()==8192,"sent revisions have a finite cap");
        DhGroundObjectWatch rd32=new DhGroundObjectWatch(null,null,2048,1,0);rd32.position(0,0,32);
        for(int x=-32;x<=32;x++)for(int z=-32;z<=32;z++)rd32.delivered(chunk(x,z,3));
        for(int x=40;x<100;x++)for(int z=-32;z<=32;z++)rd32.delivered(chunk(x,z,3));
        for(int x=-32;x<=32;x++)for(int z=-32;z<=32;z++)rd32.offer(chunk(x,z,3));
        check(rd32.pending.isEmpty(),"RD32 full near scan plus far updates does not evict all sent proofs");
        for(int x=100;x<110;x++)for(int z=-32;z<=32;z++)rd32.delivered(chunk(x,z,3));
        for(int x=-32;x<=32;x++)for(int z=-32;z<=32;z++)rd32.offer(chunk(x,z,3));
        check(rd32.pending.isEmpty(),"unchanged near observations keep hot sent proofs resident");

        DhGroundNetwork.init();
        check(DhGroundNetwork.CHANNEL.registrations.size()==7,"independent channel slots 0..6");
        check(DhGroundNetwork.CHANNEL.registrations.get(5)==DhGroundObjectPacket.class && DhGroundNetwork.CHANNEL.registrations.get(6)==DhGroundObjectDemandPacket.class
                && DhGroundNetwork.CHANNEL.directions.get(5)==net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT
                && DhGroundNetwork.CHANNEL.directions.get(6)==net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER,"new packet directions registered at dedicated ids");
        check(DhGroundChannelVersion.accepts("14") && !DhGroundChannelVersion.accepts("13"),"layout handshake rejects pre-climate peer");
        FriendlyByteBuf buffer=new FriendlyByteBuf(Unpooled.buffer());
        try {
            DhGroundObjectDemandPacket demand=new DhGroundObjectDemandPacket(true,2048,391);
            DhGroundObjectDemandPacket.encode(demand,buffer);check(buffer.readableBytes()==14,"constant bounded demand length");
            check(demand.equals(DhGroundObjectDemandPacket.decode(buffer)),"real buffer round trip");
            for(int size:new int[]{0,1,13,15,4096}) {
                buffer.clear();buffer.writeZero(size);
                check(DhGroundObjectDemandPacket.decode(buffer).subscription()<0 && buffer.readableBytes()==0,"bad length ignored without allocation");
            }
            for(int radius:new int[]{Integer.MIN_VALUE,-1,0,255,4097,Integer.MAX_VALUE}) {
                NetworkEvent.Context context=new NetworkEvent.Context();
                DhGroundObjectDemandPacket.handle(new DhGroundObjectDemandPacket(true,radius,1),()->context);
                check(context.queued==0 && context.handled,"invalid radius cannot enqueue server work");
            }
            NetworkEvent.Context context=new NetworkEvent.Context();
            DhGroundObjectDemandPacket.handle(new DhGroundObjectDemandPacket(true,2048,-1),()->context);
            check(context.queued==0,"invalid generation cannot enqueue server work");
            DhGroundObjectDemandPacket.handle(demand,()->context);
            check(context.queued==1,"valid bounded demand enqueues once");
            buffer.clear();buffer.writeByte(11);buffer.writeZero(13);
            check(DhGroundObjectDemandPacket.decode(buffer).subscription()<0,"old format skipped");
            buffer.clear();
            DhGroundObjectPacket original=new DhGroundObjectPacket("minecraft:overworld",78,391,chunk(-5,7,2));
            DhGroundObjectPacket.encode(original,buffer);
            DhGroundObjectPacket decoded=DhGroundObjectPacket.decode(buffer);
            check(decoded.epoch==78 && decoded.subscription==391 && decoded.chunk.sameContent(original.chunk),"S2C complete-empty chunk retains world epoch and subscriber token");
        } finally {buffer.release();}
        System.out.println("OBJECT_SERVER_CHECKS PASS assertions="+assertions+" cases=spiral/range/queue/revisions/renew/teleport/bounds/channel/packets");
    }
}
