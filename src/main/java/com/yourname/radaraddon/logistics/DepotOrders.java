package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.radionet.RadioNetOps;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;

/** Tactical radio, own assets only. This is not a remote terminal for purchases or recruitment. */
public final class DepotOrders {
    private DepotOrders() {}

    public static CompoundTag radio(ServerPlayer player, BlockPos station, String op, String key, int count) {
        var data=new CompoundTag();
        var level=player.serverLevel();
        if(!PostSites.live(level)||!level.getServer().isSameThread()||!player.isAlive()||player.isSpectator()
                ||FarCoordEntityGuard.isForgeFakePlayer(player)||!RadioNetOps.nearRadio(player,station))return data;
        SupplyBook book=SupplyBook.get(level);
        if(book.locked())return data;
        int split=key.indexOf('|');
        String id=split<0?key:key.substring(0,split);
        var source=id.isEmpty()?null:book.owned(player.getUUID(),id);
        if(!op.isEmpty()){
            String arg=split<0?"":key.substring(split+1);
            String why;
            if(source==null || arg.isEmpty() || count<1 || count>256)why="订单已失效，请重选基地";
            else why=switch(op){
                case "transfer" -> DispatchRoutes.transfer(level,book,source,arg,count);
                case "land" -> SeaLanding.manual(player,book,source,arg);
                case "recall","force_recall" -> Supplies.order(player,book,source,op,arg);
                default -> "指挥地图不支持此操作";
            };
            data.putString("info",why.isEmpty()?"指令已执行":why);
        }
        if(source!=null && source.world(level)!=null){
            var detail=SupplyView.terminal(level,source,source.anchor());
            data.put("detail",detail);
        }
        // The map needs no world inventory or entity state to draw the markers.
        ListTag nodes=new ListTag();
        for(var post:book.posts.values()){
            if(!post.owner.equals(player.getUUID()))continue;
            if(post.sea()&&!PostSites.ready(level,post))continue;
            if(!post.field&&!post.sea()&&!post.rearReady())continue;
            var at=post.world(level);
            if(at==null)continue;
            var node=new CompoundTag();
            node.putString("id",post.id.toString());node.putString("name",post.name());
            node.putDouble("x",at.x);node.putDouble("z",at.z);
            node.putBoolean("field",post.field);node.putBoolean("sea",post.sea());
            node.putBoolean("ready",post.online());
            nodes.add(node);
            if(nodes.size()>=SupplyRules.MAX_SITES)break;
        }
        data.put("nodes",nodes);
        return data;
    }

    /** A transport and its cargo leave the source pool while travelling. Count each once. */
    static void manifest(SupplyBook book,SupplyPost p,CompoundTag state){
        var jobs=new ListTag();
        for(var o:book.jobs.values()){
            boolean outgoing=p.id.equals(o.from);
            if(!p.owner.equals(o.owner)||!outgoing&&!p.id.equals(o.to))continue;
            var other=book.posts.get(outgoing?o.to:o.from);
            var row=new CompoundTag();
            row.putString("other",other==null?"已撤销":other.name());
            row.putString("id",o.id.toString());
            row.putBoolean("autoDeploy",o.autoDeploy);
            if(o.position!=null){row.putDouble("x",o.position.x);row.putDouble("y",o.position.y);row.putDouble("z",o.position.z);}
            row.putBoolean("out",outgoing);
            row.putBoolean("back",o.returning);
            row.putBoolean("blocked",o.broken);
            row.putString("mode",o.mode);
            if(o.carrier!=null)row.putString("carrier",o.carrier.model);
            if(o.unit!=null)row.putString("unit",o.unit.model);
            if(o.amount>0){row.putString("goods",o.item);row.putInt("amount",o.amount);}
            jobs.add(row);
            if(jobs.size()>=SupplyRules.MAX_JOBS)break;
        }
        state.put("freight",jobs);
        var lost=new CompoundTag();
        for(var hit:book.losses)if(hit.hasUUID("base")&&p.id.equals(hit.getUUID("base"))){
            String model=hit.getString("type");
            lost.putInt(model,lost.getInt(model)+1);
        }
        state.put("lost",lost);
    }
}
