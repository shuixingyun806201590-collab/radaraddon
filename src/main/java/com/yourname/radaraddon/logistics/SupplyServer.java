package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.factory.FactoryLink;
import com.yourname.radaraddon.ai.tac.HeliDriver;
import com.yourname.radaraddon.radionet.AirSupportOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** All mutations execute synchronously on the owning server. No client-supplied prices, facilities or arrival times. */
final class SupplyServer implements FactoryLink.Backend,SupplyBaseEndpoint {
    @Override public CompoundTag bases(ServerPlayer player){return SupplyView.bases(player);}
    @Override public CompoundTag scope(ServerPlayer player){
        var p=PostSites.scope(player);return p==null?new CompoundTag():SupplyView.scope(player.serverLevel(),p);
    }
    @Override public String select(ServerPlayer player,BlockPos pos,int type,BlockPos a,BlockPos b){
        return PostSites.select(player,pos,type,a,b);
    }
    @Override public CompoundTag terminal(ServerPlayer player,BlockPos pos){
        var p=PostSites.access(player,pos);
        if(p==null)return new CompoundTag();
        var data=SupplyView.terminal(player.serverLevel(),p,pos);
        var yard=com.yourname.radaraddon.shipyard.ShipYardSavedData.get(player.server);
        data.putLong("balance",com.yourname.radaraddon.shipyard.ChequeCurrency.payable(yard.profile(player.getUUID()),player));
        return data;
    }
    @Override public CompoundTag map(ServerPlayer player){return SupplyView.map(player);}
    @Override public String action(ServerPlayer player,BlockPos pos,String action,String key,int value){
        var p=PostSites.access(player,pos);
        if(p==null||action==null)return "请靠近自己的后勤终端";
        var l=player.serverLevel();var b=SupplyBook.get(l);
        if(b.locked())return "后勤账本已锁定";
        switch(action){
            case "deposit" -> {return deposit(player,b,p,key,value);}
            case "auto_zone" -> {return PostSites.autoZone(l,b,p);}
            case "resupply","resupply_units" -> {return DispatchRoutes.request(l,b,p,action.equals("resupply_units"),key);}
            case "move" -> {return Supplies.move(player,b,p,key);}
            case "threshold" -> {
                if(!p.field||value<0||value>100)return "前线补给阈值应在 0 至 100 之间";
                p.threshold=value;
            }
            case "auto" -> {
                var source=p.field?b.posts.get(p.rear):p;
                if(source==null||!source.owner.equals(p.owner)||value<0||value>1)return "尚无合法后方运力节点";
                source.auto=value==1;
            }
            case "hire_vehicle","hire_infantry" -> {return Supplies.hire(player,b,p,action.equals("hire_vehicle"));}
            case "buy_truck","buy_heli" -> {
                var rear=p.field?b.posts.get(p.rear):p;
                if(rear==null||!rear.owner.equals(p.owner))return "尚无绑定的后方基地";
                return Supplies.buy(player,b,rear,action.equals("buy_truck")?"truck":"ch53");
            }
            case "deploy","recall","fill","service","force_recall" -> {return Supplies.order(player,b,p,action,key);}
            case "land" -> {return SeaLanding.manual(player,b,p,key);}
            case "transfer" -> {return DispatchRoutes.transfer(l,b,p,key,value);}
            default -> {return "未知后勤指令";}
        }
        b.setDirty();return "";
    }
    static String submit(ServerPlayer player,BlockPos pos,String key,int value){
        var p=PostSites.access(player,pos);
        if(p==null||!player.isAlive()||player instanceof net.minecraftforge.common.util.FakePlayer)return "请靠近自己的后勤终端";
        var b=SupplyBook.get(player.serverLevel());
        return b.locked()?"后勤账本已锁定":deposit(player,b,p,key,value);
    }
    private static String deposit(ServerPlayer player,SupplyBook b,SupplyPost p,String key,int value){
        var inventory=player.getInventory();
        var receipt=StockDeposit.transfer(p,key,value,inventory.items,inventory.selected,
                Warehouse::key,net.minecraft.world.item.ItemStack::getCount,net.minecraft.world.item.ItemStack::shrink);
        if(receipt.taken()>0){
            b.setDirty();
            inventory.setChanged();
            player.inventoryMenu.broadcastChanges();
        }
        return receipt.message();
    }
    @Override public String validate(ServerPlayer player,String base,String product,int count){
        ServerLevel l=player.serverLevel();
        if(!PostSites.live(l)||player.isSpectator())return "请返回主世界";
        var b=SupplyBook.get(l);
        return canDeliver(l,b,b.owned(player.getUUID(),base),product,count);
    }
    static String canDeliver(ServerLevel l,SupplyBook b,SupplyPost p,String product,int count){
        if(p==null||p.field||b.locked())return "请选定自己的后方战略库";
        if(!PostSites.ready(l,p)||p.world(l)==null)return "请确认军营或机场在线";
        if(product==null||count<=0||count>STOCK)return "无效订单";
        String cargo=SupplyRules.cargo(product);
        if(MATERIALS.equals(cargo)||FUEL.equals(cargo)||Warehouse.munition(cargo))return p.free(cargo)>=count?"":"仓位不足";
        if(group(product)<0)return "该编制没有合法蓝图";
        if(group(product)<2&&!PostSites.groundReady(l,p))return "地面编制需要军营";
        if(group(product)==2&&!("ch53".equals(product)?PostSites.liftReady(l,p):p.airfield()&&(!p.sea()||PostSites.carrierReady(l,p,false))))return "需要可用停机坪";
        if(p.sea()&&!carrierAllows(product,true))return "航母不接收卡车或固定翼飞机";
        return b.room(p,product,count)?"":"后方单位仓位不足";
    }
    @Override public String credit(MinecraftServer server,UUID owner,String base,String product,int count,UUID ticket){
        if(server==null||owner==null||ticket==null||!server.isSameThread())return "收货票据无效";
        ServerLevel l=server.overworld();
        var b=SupplyBook.get(l);
        String signature="F/"+owner+"/"+base+"/"+product+"/"+count;
        String old=b.journal.get(ticket);
        if(old!=null)return signature.equals(old)?"":"票据与原订单不符";
        var p=b.owned(owner,base);
        String error=canDeliver(l,b,p,product,count);
        if(!error.isEmpty())return error;
        if(group(product)>=0){
            for(int i=0;i<count;i++){
                var u=new SupplyUnit(product,false);p.pool.put(u.id,u);
            }
        }else if(!p.add(SupplyRules.cargo(product),count))return "仓位不足";
        b.remember(ticket,signature);return "";
    }
    @Override public UUID nearest(ServerLevel l,UUID owner,long shipId,Vec3 from){
        if(!PostSites.live(l)||from==null||!canCommand(l,owner,shipId))return null;
        SupplyPost best=null;double range=Double.MAX_VALUE;
        for(var p:SupplyBook.get(l).posts.values()){
            if(!p.owner.equals(owner))continue;
            Vec3 where=PostSites.servicePad(l,p);if(where==null)continue;
            double d=from.distanceToSqr(where);
            // A moving deck is also a forward service point. It does not require a land road.
            boolean forward=p.field||p.sea(),previous=best!=null&&(best.field||best.sea());
            if(best==null||forward&&!previous||forward==previous&&d<range){best=p;range=d;}
        }
        return best==null?null:best.id;
    }
    @Override public Vec3 pad(ServerLevel l,UUID owner,UUID base){
        if(!PostSites.live(l))return null;
        var p=SupplyBook.get(l).posts.get(base);
        return p!=null&&p.owner.equals(owner)?PostSites.servicePad(l,p):null;
    }
    @Override public boolean canCommand(ServerLevel l,UUID owner,long shipId){
        if(!PostSites.live(l)||owner==null||shipId<=0)return false;
        var book=SupplyBook.get(l);
        if(book.locked())return false;
        for(var u:book.stranded.values()){
            if(AirReceipts.flying(u)&&u.roster.getLong("airHull")==shipId)return false;
        }
        for(var p:book.posts.values())for(var u:p.pool.values()){
            if(u.type()!=2||u.parked()||AirSupportOps.hull(l,p.owner,u.id)!=shipId)continue;
            long bound=u.roster.getLong("airHull");
            return (bound==0||bound==shipId)&&p.owner.equals(owner)&&p.online()&&(!p.field||p.count(2)<=cap(2));
        }
        // Non-industrial radio sorties remain permission-checked by their owning flight controller.
        return true;
    }
    @Override public boolean matchesFlight(ServerLevel l,UUID owner,UUID unit,long sortie,long shipId,String model){
        return PostSites.live(l)&&l.getServer().isSameThread()
                &&AirSlot.match(SupplyBook.get(l),owner,unit,sortie,shipId,model)!=null;
    }
    @Override public boolean replacedHull(ServerLevel l,UUID owner,UUID unit,long sortie,long oldShip,long newShip,String model){
        return PostSites.live(l)&&l.getServer().isSameThread()&&owner!=null&&unit!=null
                &&AirSupportOps.hull(l,owner,unit)==newShip
                &&AirSlot.replace(SupplyBook.get(l),owner,unit,sortie,oldShip,newShip,model);
    }
    @Override public void lost(ServerLevel l,UUID owner,UUID unit,long shipId,Vec3 at){
        AirSlot post=AirReceipts.verified(l,owner,unit,shipId);
        if(post==null||!AirReceipts.flying(post.pool().get(unit)))return;
        var book=SupplyBook.get(l);
        var u=post.pool().remove(unit);
        book.loss(owner,at!=null&&Double.isFinite(at.lengthSqr())?at:u.target,l.getGameTime(),u.model);
        book.setDirty();
    }
    @Override public boolean suspended(ServerLevel l,UUID owner,UUID unit,long shipId,String model,
                                       Map<String,Integer> ammo,boolean repair,long paidUntil){
        AirSlot post=AirReceipts.verified(l,owner,unit,shipId);
        if(post==null)return false;
        var u=post.pool().get(unit);
        if(!u.model.equals(model)||paidUntil<0)return false;
        boolean pending=AirSupportOps.unconfirmed(l,owner,unit);
        var cost=Supplies.kit(ammo,pending||paidUntil>0?0:1,repair);
        if(!AirReceipts.accept(post,u,shipId,model,pending,paidUntil,cost))return false;
        SupplyBook.get(l).setDirty();
        return true;
    }
    @Override public void returned(ServerLevel l,UUID owner,UUID unit,UUID base,long shipId,String model,Map<String,Integer> ammo,boolean repair){
        if(PostSites.live(l)&&l.getServer().isSameThread()&&owner!=null&&unit!=null&&shipId>0)
            Supplies.returned(l,owner,unit,base,shipId,model,ammo,repair);
    }
    @Override public boolean begin(ServerLevel l,UUID owner,UUID base,long shipId,UUID order,Map<String,Integer> ammo,boolean repair){
        if(!PostSites.live(l)||owner==null||base==null||order==null||shipId<=0||!l.getServer().isSameThread())return false;
        var b=SupplyBook.get(l);
        var cost=Supplies.kit(ammo,1,repair);if(cost==null)return false;
        String signature="A/"+owner+"/"+base+"/"+shipId+"/"+cost;
        if(b.journal.containsKey(order))return signature.equals(b.journal.get(order));
        Vec3 point=pad(l,owner,base);
        if(point==null||!canCommand(l,owner,shipId))return false;
        Object hull=VsPhysics.shipById(l,shipId);
        Vec3 at=hull==null?null:VsPhysics.worldPos(hull);
        if(at==null||!(at.distanceToSqr(point)<=24*24))return false;
        var p=b.posts.get(base);
        SupplyUnit unit=null;
        for(var home:b.posts.values()){
            if(!owner.equals(home.owner))continue;
            for(var u:home.pool.values())if(AirReceipts.flying(u)&&AirSupportOps.hull(l,owner,u.id)==shipId){unit=u;break;}
            if(unit!=null)break;
        }
        // Journal the immutable request above. The fuel credit comes from the server-side pilot,
        // not from the caller, and is consumed only once the actual reload has succeeded.
        var pilot=HeliDriver.pilot(shipId);
        long pending=pilot==null?0:pilot.outstandingService();
        if(pending>0){
            if(unit!=null&&!AirReceipts.unfulfilled(unit,pending))return false;
            cost.remove(FUEL);
        }else if(unit!=null&&Supplies.airPending(unit,base))return false;
        UUID token=new UUID(owner.getMostSignificantBits(),shipId);
        long now=l.getGameTime();
        if((pending==0&&FastCd.deadline(l,b.service.getOrDefault(token,0L),REARM)>now)||!p.pay(cost)){
            if(unit!=null&&unit.state.equals("RECALL")){Supplies.airDenied(unit);b.setDirty();}
            return false;
        }
        if(unit!=null){
            AirReceipts.record(unit,order,base,now+REARM,cost);
            if(unit.state.equals("RECALL")){
                if(pending>0)Supplies.clearAirPayment(unit);
                Supplies.airPaid(unit,base,now+REARM);
            }
        }
        b.service.put(token,now+REARM);
        b.remember(order,signature);return true;
    }
}
