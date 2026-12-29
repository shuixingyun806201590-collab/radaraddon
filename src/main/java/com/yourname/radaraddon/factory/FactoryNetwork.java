package com.yourname.radaraddon.factory;

import com.yourname.radaraddon.company.tech.FactoryOrders;
import com.yourname.radaraddon.network.CompanyHallActionPacket;
import com.yourname.radaraddon.network.NetworkGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import java.util.function.Supplier;

/** A bounded C2S command, no client-provided NBT or inventory contents. */
public final class FactoryNetwork {
    private FactoryNetwork() {}
    private static final String VERSION="3";
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon","factory07"),()->VERSION,VERSION::equals,VERSION::equals);
    public enum Kind { STOCK, START, TAKE, MAP, FOB, PORT, SCOPE, SELECT, RADIO }
    private static final BlockPos ZERO=BlockPos.ZERO;
    private static final ResourceLocation WRENCH=new ResourceLocation("create","wrench");
    private static final Set<String> ACTIONS=Set.of("threshold","hire_vehicle","hire_infantry","auto","buy_truck",
            "buy_heli","deploy","recall","service","fill","transfer","land","force_recall","deposit","auto_zone","resupply","resupply_units","move");
    private static final int CHANNELS=Kind.values().length;
    private static final Map<ServerPlayer,long[]> LIMITS=new WeakHashMap<>();
    private record Command(Kind kind,BlockPos pos,String op,String key,int value,boolean flag,BlockPos a,BlockPos b) {
        void write(FriendlyByteBuf buf) {
            buf.writeEnum(kind); buf.writeBlockPos(pos);
            buf.writeUtf(op,48); buf.writeUtf(key,160); buf.writeInt(value); buf.writeBoolean(flag);
            if(kind==Kind.SELECT) { buf.writeBlockPos(a); buf.writeBlockPos(b); }
        }
        static Command read(FriendlyByteBuf buf) {
            Kind k=buf.readEnum(Kind.class);
            return new Command(k,buf.readBlockPos(),buf.readUtf(48),buf.readUtf(160),buf.readInt(),buf.readBoolean(),
                    k==Kind.SELECT?buf.readBlockPos():ZERO,k==Kind.SELECT?buf.readBlockPos():ZERO);
        }
        void handle(Supplier<NetworkEvent.Context> ctx) {
            var c=ctx.get(); var p=c.getSender();
            if(p!=null) c.enqueueWork(()->process(p,this));
            c.setPacketHandled(true);
        }
    }
    public record Reply(Kind kind,BlockPos pos,CompoundTag data,String message,boolean open) {
        void write(FriendlyByteBuf buf) {
            buf.writeEnum(kind); buf.writeBlockPos(pos); buf.writeNbt(data);
            buf.writeUtf(message,512); buf.writeBoolean(open);
        }
        static Reply read(FriendlyByteBuf b) {
            return new Reply(b.readEnum(Kind.class),b.readBlockPos(),b.readNbt(),b.readUtf(512),b.readBoolean());
        }
        void handle(Supplier<NetworkEvent.Context> ctx) {
            var c=ctx.get();
            c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    ()->()->com.yourname.radaraddon.factory.client.FactoryClient.receive(this)));
            c.setPacketHandled(true);
        }
    }
    public static void init() {
        CHANNEL.registerMessage(0,Command.class,Command::write,Command::read,Command::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,Reply.class,Reply::write,Reply::read,Reply::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        FactoryLink.installUi(FactoryNetwork::openFob);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST,FactoryNetwork::rightClick);
    }
    public static void request(Kind k,BlockPos pos,String op,String key,int n,boolean flag) {
        CHANNEL.sendToServer(new Command(k,pos,op,key,n,flag,ZERO,ZERO));
    }
    public static void scope() { request(Kind.SCOPE,ZERO,"","",0,false); }
    public static void select(BlockPos core,int type,BlockPos a,BlockPos b) {
        CHANNEL.sendToServer(new Command(Kind.SELECT,core,"","",type,false,a,b));
    }
    private static boolean holding(ServerPlayer p) {
        return WRENCH.equals(ForgeRegistries.ITEMS.getKey(p.getMainHandItem().getItem()));
    }
    private static void rightClick(PlayerInteractEvent.RightClickBlock event) {
        if(!(event.getEntity() instanceof ServerPlayer p) || p.isSpectator() || !holding(p) || !p.isShiftKeyDown()
                || event.getHand()!=InteractionHand.MAIN_HAND) return;
        var b=FactoryLink.backend();
        if(b==null || b.scope(p).isEmpty()) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
    private static void reply(ServerPlayer p,Kind k,BlockPos pos,CompoundTag data,String msg,boolean open) {
        if(msg==null) msg="";
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Reply(k,pos,data,msg.substring(0,Math.min(512,msg.length())),open));
    }
    private static boolean near(ServerPlayer p,BlockPos pos) {
        return p.level().hasChunkAt(pos) && NetworkGuards.requireNearBlock(p,pos,8);
    }
    private static void process(ServerPlayer p,Command q) {
        if(!p.isAlive() || p.isSpectator() || p instanceof net.minecraftforge.common.util.FakePlayer) return;
        // Periodic terminal reads never consume the next purchase, slider release or rename.
        boolean poll=(q.kind==Kind.FOB || q.kind==Kind.PORT || q.kind==Kind.RADIO) && q.op.isEmpty();
        int idx=q.kind.ordinal()+(poll?CHANNELS:0);
        long now=Integer.toUnsignedLong(p.server.getTickCount());
        var times=LIMITS.computeIfAbsent(p,x->new long[CHANNELS*2]);
        if(now<times[idx]) return;
        int delay=switch(q.kind) {case STOCK,MAP,SCOPE->5; case RADIO->poll?5:4; default->poll?5:2;};
        times[idx]=now+(q.op.equals("auto_zone")?20:delay);
        var backend=FactoryLink.backend();
        switch(q.kind) {
            case RADIO -> {
                var data=com.yourname.radaraddon.logistics.DepotOrders.radio(p,q.pos,q.op,q.key,q.value);
                reply(p,q.kind,q.pos,data,data.getString("info"),false);
            }
            case SCOPE,SELECT -> {
                if(backend==null || !holding(p)) {
                    reply(p,Kind.SCOPE,ZERO,new CompoundTag(),"",false); return;
                }
                var scope=backend.scope(p);
                if(q.kind==Kind.SELECT && scope.contains("core") && scope.getLong("core")==q.pos.asLong()
                        && q.value>=0 && q.value<=4 && (scope.getInt("zoneMask") & 1<<q.value)!=0
                        && p.level().hasChunkAt(q.a) && near(p,q.b)) {
                    String why=backend.select(p,q.pos,q.value,q.a,q.b);
                    p.displayClientMessage(Component.literal(why.isEmpty()?"§a功能区已登记":why),true);
                    scope=backend.scope(p);
                }
                reply(p,Kind.SCOPE,ZERO,scope,"",false);
            }
            case FOB,PORT -> {
                if(!near(p,q.pos)) { reply(p,q.kind,q.pos,new CompoundTag(),"已离开终端",false); return; }
                String message="";
                if(q.kind==Kind.FOB && backend!=null && ACTIONS.contains(q.op) && ("deposit".equals(q.op) || q.value>=0 && q.value<=65536)) {
                    message=backend.action(p,q.pos,q.op,q.key,q.value);
                    if(message.isEmpty()) message="§a指令已执行";
                }
                if(q.kind==Kind.PORT && q.op.equals("save") && q.key.length()<=32)
                    message=FactorySupply.configure(p,q.pos,q.key,q.flag)?"§a已更新物流口":"§e无法设置物流口";
                terminal(p,q.kind,q.pos,message,false);
            }
            case STOCK,START,TAKE,MAP -> {
                if(!p.level().hasChunkAt(q.pos) || !CompanyHallActionPacket.requireNearHall(p,q.pos)) {
                    reply(p,q.kind==Kind.MAP?Kind.MAP:Kind.STOCK,q.pos,new CompoundTag(),"请靠近呼叫电台",false); return;
                }
                if(q.kind==Kind.MAP) {
                    var snapshot=backend==null?new CompoundTag():backend.map(p).copy();
                    if(backend!=null) snapshot.merge(backend.bases(p));
                    reply(p,Kind.MAP,q.pos,snapshot,"",false); return;
                }
                String msg=switch(q.kind) {
                    case START -> FactoryOrders.start(p,q.op,q.value,q.key,q.flag);
                    case TAKE -> FactoryOrders.collect(p,q.value,q.key);
                    default -> "";
                };
                reply(p,Kind.STOCK,q.pos,FactoryOrders.snapshot(p),msg,false);
            }
        }
    }
    public static void openTerminal(ServerPlayer p,BlockPos pos) { terminal(p,Kind.PORT,pos,"",true); }
    public static void openFob(ServerPlayer p,BlockPos pos) { terminal(p,Kind.FOB,pos,"",true); }
    private static void terminal(ServerPlayer p,Kind k,BlockPos pos,String msg,boolean open) {
        if(p.isSpectator() || !near(p,pos)) return;
        var backend=FactoryLink.backend();
        var data=k==Kind.PORT?FactorySupply.terminal(p,pos):backend==null?new CompoundTag():backend.terminal(p,pos);
        if(k==Kind.PORT && backend!=null && !data.isEmpty()) {
            data.merge(backend.bases(p));
            var center=com.yourname.radaraddon.vs2.ShipBlockAccess.blockWorldCenter(p.level(),pos);
            data.putDouble("worldX",center.x);
            data.putDouble("worldZ",center.z);
        }
        if(open && data.isEmpty()) return;
        reply(p,k,pos,data,msg,open);
    }
}
