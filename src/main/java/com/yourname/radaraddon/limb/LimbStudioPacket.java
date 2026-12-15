package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;
import java.util.function.Supplier;

/** The client never supplies a ship, joint limits, dimensions, authority or physics state. */
public record LimbStudioPacket(int op,CompoundTag data) {
    public static final int OPEN=0, APPLY=1, ASSIGN=2, STEP=3, DRAG=4, CANCEL=5, SNAPSHOT=6, RESET=7;
    public static void encode(LimbStudioPacket m,FriendlyByteBuf b){b.writeByte(m.op);b.writeNbt(m.data);}
    public static LimbStudioPacket decode(FriendlyByteBuf b){return new LimbStudioPacket(b.readUnsignedByte(),b.readNbt());}
    public static void send(int op,CompoundTag d){LimbDriveNetwork.CHANNEL.sendToServer(new LimbStudioPacket(op,d));}
    public static void handle(LimbStudioPacket m,Supplier<NetworkEvent.Context> supplier){
        var c=supplier.get();
        if(m.data!=null){
            if(c.getDirection()==NetworkDirection.PLAY_TO_SERVER && c.getSender()!=null && m.op!=SNAPSHOT)
                c.enqueueWork(()->m.server(c.getSender()));
            if(c.getDirection()==NetworkDirection.PLAY_TO_CLIENT && m.op==SNAPSHOT)
                c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.client.LimbStudioScreen.open(m.data)));
        }
        c.setPacketHandled(true);
    }

    private static final Map<ServerPlayer,Long> next=new WeakHashMap<>();
    private static void notice(ServerPlayer p,String msg){p.displayClientMessage(Component.literal(msg),true);}
    private void server(ServerPlayer p){
        if(!p.isAlive() || p.isSpectator())return;
        var l=p.serverLevel();
        var seat=LimbSeat.authorized(p);
        boolean menu=p.containerMenu instanceof LimbStationMenu m && m.stillValid(p);
        BlockPos at=menu?((LimbStationMenu)p.containerMenu).pos():seat;
        if(at==null)return;
        Object ship=VsPhysics.shipAt(l,at);
        if(ship==null){notice(p,"请先将控制台装入步行机");return;}
        long id=VsPhysics.shipId(ship);
        if(id<0 || op!=OPEN && (!data.contains("ship") || data.getLong("ship")!=id))return;
        long now=l.getGameTime();
        if(op!=CANCEL && op!=DRAG && now<next.getOrDefault(p,Long.MIN_VALUE))return;
        if(op!=DRAG && op!=CANCEL)next.put(p,now+1);
        var walker=LimbCoreWalkers.walker(id);
        var planner=walker==null?null:walker.planner();
        BlockPos base=BlockPos.of(data.getLong("base"));
        if(op==STEP || op==DRAG || op==CANCEL || op==ASSIGN){
            if(!l.isInWorldBounds(base) || !l.hasChunkAt(base) || !(l.getBlockEntity(base) instanceof LimbBaseBlockEntity b)
                    || VsPhysics.shipAt(l,base)!=ship)return;
            int i=walker==null?-1:walker.index(base.asLong());
            if(op==ASSIGN){
                if(!menu && (seat==null || !b.controlledBy(p))){
                    notice(p,"该机械肢已分配，请由当前操作者或控制台交接");return;
                }
                UUID uid=data.hasUUID("user")?data.getUUID("user"):null;
                if(uid!=null){
                    ServerPlayer who=l.getServer().getPlayerList().getPlayer(uid);
                    BlockPos s=who==null || who.serverLevel()!=l?null:LimbSeat.authorized(who);
                    if(s==null || VsPhysics.shipAt(l,s)!=ship)return;
                }
                if(i>=0 && planner!=null)planner.orders.cancel(i);
                if(b.tentacleControl()!=null)b.tentacleControl().transferControl(uid);
                b.operator=uid;
                notice(p,uid==null?"已交还系统":"机械肢已分配");
            }else{
                if(menu || seat==null || planner==null || i<0 || !b.controlledBy(p)){
                    if(op==STEP)notice(p,"请确认腿的分配，并先驾驶步行机站起");return;
                }
                if(op==CANCEL){planner.orders.cancel(i);return;}
                double x=data.getDouble("x"),y=data.getDouble("y"),z=data.getDouble("z");
                if(!Double.isFinite(x+y+z))return;
                var current=LimbCoreWalker.state(ship);
                if(current==null)return;
                double[] hip=current.toWorld(planner.legs[i].hip);
                if(Math.hypot(x-hip[0],Math.hypot(y-hip[1],z-hip[2]))>planner.legs[i].length+1){notice(p,"超出当前腿的伸展范围");return;}
                planner.orders.player[i]=p.getUUID();
                planner.orders.set(i,new double[]{x,y,z},op==DRAG,now/20.0);
                return;
            }
        }
        if(op!=OPEN && op!=ASSIGN && op!=APPLY && op!=RESET)return;

        var bases=new ArrayList<>(LimbWalk.legs(l,at));
        for(var stub:LimbWalk.stubs(l,at))if(!bases.contains(stub))bases.add(stub);
        bases.removeIf(b->b.leg()==null || b.footCell()==null);
        bases.sort(Comparator.comparingLong(b->b.getBlockPos().asLong()));
        if(op==APPLY || op==RESET){
            if(bases.isEmpty() || !Arrays.equals(data.getLongArray("layout"),bases.stream().mapToLong(b->b.getBlockPos().asLong()).toArray()))return;
            if(!menu && bases.stream().anyMatch(b->!b.controlledBy(p))){
                notice(p,"存在其他乘员操控的腿，请从控制台应用");return;
            }
            GaitProfile design=null;
            if(op==APPLY){
                try{design=GaitProfile.decode(data.getByteArray("design"));}
                catch(java.io.IOException e){notice(p,e.getMessage());return;}
                if(design.size()!=bases.size())return;
                for(int i=0;i<bases.size();i++)if(design.keys[i][0].length!=bases.get(i).jointCount())return;
            }
            if(planner!=null){
                if(planner.n!=bases.size())return;
                for(int i=0;i<bases.size();i++)if(walker.index(bases.get(i).getBlockPos().asLong())!=i)return;
                planner.profile=design;
            }
            byte[] bytes=design==null?new byte[0]:design.encode();
            for(var b:bases){b.gaitDesign=bytes;b.setChanged();}
            notice(p,design==null?"恢复自动步态":"步态已保存到机体");
            return;
        }
        CompoundTag out=new CompoundTag();
        out.putLong("ship",id);
        out.putBoolean("seated",!menu);
        var state=LimbCoreWalker.state(ship);
        if(state==null)return;
        for(int i=0;i<3;i++){
            out.putDouble("c"+i,state.comB[i]);
            out.putDouble("d"+i,planner!=null?planner.direction()[i]:i==2?-1:0);
        }
        out.putDouble("mass",VsPhysics.mass(ship));
        out.putInt("legs",bases.size());
        for(var arm:LimbTentacleOps.allTips(l,at))if(!bases.contains(arm))bases.add(arm);
        ListTag rows=new ListTag();
        for(var b:bases){
            CompoundTag row=new CompoundTag();
            row.putLong("pos",b.getBlockPos().asLong());
            row.putInt("face",b.facing().get2DDataValue());
            ListTag hinges=new ListTag();
            for(int[] h:b.hinges())hinges.add(new IntArrayTag(h));
            row.put("j",hinges);
            if(b.footCell()!=null)row.putIntArray("foot",b.footCell());
            b.controlledBy(p);
            if(b.operator!=null)row.putUUID("user",b.operator);
            if(b.gaitDesign.length>0 && !out.contains("design"))out.putByteArray("design",b.gaitDesign);
            rows.add(row);
        }
        out.put("rows",rows);
        ListTag users=new ListTag();
        for(var who:l.players()){
            var s=LimbSeat.authorized(who);
            if(s==null || VsPhysics.shipAt(l,s)!=ship)continue;
            var t=new CompoundTag();
            t.putUUID("user",who.getUUID()); t.putString("name",who.getGameProfile().getName()); users.add(t);
        }
        out.put("crew",users);
        LimbDriveNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new LimbStudioPacket(SNAPSHOT,out));
    }
}
