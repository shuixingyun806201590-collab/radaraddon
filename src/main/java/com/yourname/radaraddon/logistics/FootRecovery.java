package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.LogisticsRoster;
import com.yourname.radaraddon.campaign.soldier.SquadCamp;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * One record per squad throughout the walk, pickup and rearm. Only a successful park may
 * close the physical lease. A waiting survivor list is not a deployable roster.
 */
final class FootRecovery {
    static final String KEY="footRecovery";
    static final int STALLED=400, TIMEOUT=1800;
    private FootRecovery(){}

    static boolean owned(SupplyPost p,SupplyUnit u){
        var t=u.roster;
        return u.type()==0 && p.pool.get(u.id)==u && !t.getBoolean("lost")
                && t.hasUUID("unit") && u.id.equals(t.getUUID("unit")) && t.hasUUID("owner")
                && p.owner.equals(t.getUUID("owner")) && u.model.equals(t.getString("model"));
    }
    private static boolean authorized(ServerPlayer player,SupplyBook book,SupplyPost p,SupplyUnit u){
        var l=player.serverLevel();
        return player.isAlive()&&!player.isSpectator() && l.getServer().isSameThread() && PostSites.live(l)
                && player.getUUID().equals(p.owner) && !book.locked() && book.posts.get(p.id)==p && p.online() && owned(p,u);
    }
    private static boolean usable(ServerLevel l,Vec3 at){
        return at!=null && Double.isFinite(at.lengthSqr()) && l.getWorldBorder().isWithinBounds(BlockPos.containing(at));
    }

    static String begin(ServerPlayer player,SupplyBook book,SupplyPost p,SupplyUnit u,boolean service){
        ServerLevel l=player.serverLevel();
        if(!authorized(player,book,p,u)||!"ACTIVE".equals(u.state)||!u.roster.hasUUID("lease"))
            return "无法确认步兵与当前出击记录";
        if(p.sea()&&!PostSites.groundReady(l,p))return "请确认同舰军营在线";
        Vec3 at=LogisticsRoster.position(u.roster);
        if(!usable(l,at))return "无法确认步兵位置";
        var t=beginTag(l,u);
        Vec3 to=target(l,book,p,u,t,at);
        if(!usable(l,to)||!LogisticsRoster.recall(l,u.roster,to))return "无可用队包、前线基地或滩头集合点";
        u.roster.put(KEY,t);
        u.state="RECALL";
        u.stay=p.sea()||!service;
        u.target=at;
        book.setDirty();
        return "";
    }
    private static CompoundTag beginTag(ServerLevel l,SupplyUnit u){
        var t=new CompoundTag();
        t.putUUID("sortie",u.roster.getUUID("lease"));
        t.putLong("start",l.getGameTime());
        t.putLong("progress",l.getGameTime());
        return t;
    }

    // Re-evaluate once per roster tick. A tent is an intake point, not a new unlimited command pool.
    private static Vec3 target(ServerLevel l,SupplyBook book,SupplyPost p,SupplyUnit u,CompoundTag t,Vec3 at){
        var field=book.nearestGround(p.owner,u,at,p,null,true);
        if(!p.sea() && !p.field && (field==null || p.point(0).distanceToSqr(at)<field.point(0).distanceToSqr(at)))field=p;
        var camp=SquadCamp.rally(l,p.owner);
        Vec3 ground=field==null?null:field.point(0);
        boolean tent=camp!=null&&(ground==null||camp.distanceToSqr(at)<ground.distanceToSqr(at));
        var goal=tent?camp:ground;
        if(goal==null)goal=SeaLanding.pickup(p,u);
        if(!usable(l,goal))return null;
        if(field!=null)t.putUUID("base",field.id);else t.remove("base");
        String place=tent?"队包":field==null?"滩头":field.name();
        double gap=at.distanceTo(goal);
        if(!t.contains("gap") || gap+1<t.getDouble("gap")){
            t.putDouble("gap",gap);
            t.putLong("progress",l.getGameTime());
        }
        t.putString("hint","步行至"+place+" · "+(int)Math.ceil(gap)+" 格");
        LogisticsRoster.position(t,goal);
        return goal;
    }

    static boolean virtual(CompoundTag t,SupplyUnit u){
        return t.hasUUID("sortie") && t.getBoolean("collected") && !u.roster.hasUUID("lease")
                && !u.roster.getList("resting",10).isEmpty();
    }
    static boolean forceAllowed(CompoundTag t,long now){
        if(!t.hasUUID("sortie")||t.hasUUID("flight")&&!t.getBoolean("stalledFlight"))return false;
        return now-t.getLong("start")>=TIMEOUT || now-t.getLong("progress")>=STALLED;
    }
    static void describe(ServerLevel l,SupplyPost p,SupplyUnit u,CompoundTag row){
        if(!"RECALL".equals(u.state)||!owned(p,u))return;
        var t=u.roster.getCompound(KEY);
        boolean force=forceAllowed(t,l.getGameTime());
        String hint=t.getString("hint");
        if(hint.isEmpty())hint="正在确认归队路线";
        row.putBoolean("force",force);
        row.putString("recallHint",hint+(force?" · 可强制收回":""));
    }

    static String force(ServerPlayer player,SupplyBook book,SupplyPost p,SupplyUnit u){
        ServerLevel l=player.serverLevel();
        if(!authorized(player,book,p,u)||!"RECALL".equals(u.state))return "归队记录已变化";
        var t=u.roster.getCompound(KEY);
        if(!forceAllowed(t,l.getGameTime()))return "步兵正在接运或尚未超时";
        if(p.sea()&&!PostSites.groundReady(l,p))return "请确认同舰军营在线";
        if(t.hasUUID("flight")){
            var order=book.jobs.get(t.getUUID("flight"));
            if(order==null||order.rescue==null||RecoveryFlight.payload(p,order)!=u
                    ||!RecoveryFlight.canRelease(order,l.getGameTime()))return "接运状态已变化，请等待最新回执";
            // Removing the matching ticket below redirects this flight empty on the very next freight tick.
        }
        if(!virtual(t,u)){
            var at=LogisticsRoster.position(u.roster);
            if(!usable(l,at)||!collect(l,u,t,at,true))
                return "请等待步兵下车并结束交战、投掷或登机后再收回";
        }
        u.stay=true;
        receive(l,p,u,t);
        book.setDirty();
        return "";
    }

    /** Return true to release exactly this slot from the current post's iterator. */
    static boolean upkeep(ServerLevel l,SupplyBook book,SupplyPost p,SupplyUnit u){
        if(!owned(p,u))return false;
        book.setDirty();
        var t=u.roster.getCompound(KEY);
        if("WAIT_STOCK".equals(u.state)){
            if(virtual(t,u)&&!t.hasUUID("flight"))settle(l,p,u,t);
            return false;
        }
        if(virtual(t,u)){
            if(t.hasUUID("flight")&&!book.jobs.containsKey(t.getUUID("flight")))t.remove("flight");
            if(!p.sea())receive(l,p,u,t);
            return false;
        }
        if(!u.roster.hasUUID("lease"))return false;
        if(!t.hasUUID("sortie")){ // Upgrade a recall from an older save.
            t=beginTag(l,u);
            u.roster.put(KEY,t);
        }
        if(!u.roster.getUUID("lease").equals(t.getUUID("sortie")))return false;
        var at=LogisticsRoster.position(u.roster);
        if(!usable(l,at))return false;
        var to=target(l,book,p,u,t,at);
        if(to==null){t.putString("hint","队包或集合点不可用");return false;}
        String result=LogisticsRoster.tick(l,u.roster,to);
        if("LOST".equals(result)){book.loss(p.owner,at,l.getGameTime(),u.model,p.id);return true;}
        if(!"ARRIVED".equals(result)||!collect(l,u,t,to,false)){
            if(l.getGameTime()-t.getLong("progress")>=STALLED)t.putString("hint","班组未到齐 · 检查道路、乘员及交火");
            return false;
        }
        if(p.sea())return false;
        var dest=t.hasUUID("base")?book.posts.get(t.getUUID("base")):null;
        if(dest!=null && dest!=p && !dest.sea() && dest.online() && p.owner.equals(dest.owner)
                && !dest.pool.containsKey(u.id) && book.room(dest,u.model,1)){
            dest.pool.put(u.id,u);
            receive(l,dest,u,t);
            return true;
        }
        receive(l,p,u,t);
        return false;
    }
    private static boolean collect(ServerLevel l,SupplyUnit u,CompoundTag t,Vec3 to,boolean force){
        if(!u.roster.hasUUID("lease")||!t.getUUID("sortie").equals(u.roster.getUUID("lease")))return false;
        var ammo=LogisticsRoster.ammo(l,u.roster);
        // No healing, replacement or stock debit until the survivors are physically received.
        if(!LogisticsRoster.park(l,u.roster,to,false,force))return false;
        t.putBoolean("collected",true);
        t.putLong("progress",l.getGameTime());
        t.putString("hint","已集合 · 等待 CH-53");
        LogisticsRoster.position(t,to);
        var debt=new CompoundTag();
        ammo.forEach(debt::putInt);
        if(t.getBoolean("damaged"))debt.putInt(SupplyRules.MATERIALS,1);
        t.put("debt",debt);
        return true;
    }

    static void receive(ServerLevel l,SupplyPost p,SupplyUnit u,CompoundTag t){
        t.remove("flight");
        u.state="WAIT_STOCK";
        u.roster.put("returnCost",t.getCompound("debt").copy());
        settle(l,p,u,t);
    }
    private static void settle(ServerLevel l,SupplyPost p,SupplyUnit u,CompoundTag t){
        payOnce(p,u,t,l.getGameTime());
    }
    static boolean payOnce(SupplyPost p,SupplyUnit u,CompoundTag t,long now){
        if(!"WAIT_STOCK".equals(u.state)||!owned(p,u)||!virtual(t,u)||t.hasUUID("flight")
                ||u.roster.getCompound(KEY)!=t||!t.contains("debt",10))return false;
        var debt=t.getCompound("debt");
        var cost=new java.util.HashMap<String,Integer>();
        for(String id:debt.getAllKeys())cost.put(id,debt.getInt(id));
        if(cost.isEmpty()||!p.pay(cost))return false;
        var members=u.roster.getList("resting",10);
        for(int i=0;i<members.size();i++){
            var survivor=members.getCompound(i);
            survivor.putFloat("Health",Math.max(20F,survivor.getFloat("Health")));
        }
        u.roster.remove(KEY);
        u.roster.remove("returnCost");
        u.state="REARM";
        u.ready(now+SupplyRules.REARM,SupplyRules.REARM);
        return true;
    }

    static void dispatch(ServerLevel l,SupplyBook book,SupplyPost p){
        for(var u:p.pool.values()){
            if(!"RECALL".equals(u.state)||!owned(p,u))continue;
            var t=u.roster.getCompound(KEY);
            if(!virtual(t,u)||t.hasUUID("flight"))continue;
            if(!PostSites.groundReady(l,p)){t.putString("hint","同舰军营未就绪");continue;}
            var ship=p.world(l);
            var beach=LogisticsRoster.position(t);
            if(ship!=null&&beach!=null&&SupplyRules.direct(true,false,ship.distanceToSqr(beach))){
                receive(l,p,u,t);continue;
            }
            if(book.jobs.size()>=SupplyRules.MAX_JOBS){t.putString("hint","运输队列已满");return;}
            if(RecoveryFlight.request(l,book,p,u,t))return;
            t.putString("hint","队包或滩头待接 · 无空闲 CH-53");
            return;
        }
    }
}
