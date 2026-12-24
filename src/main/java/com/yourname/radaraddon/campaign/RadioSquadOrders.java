package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.network.RegionRequest;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.*;

final class RadioSquadOrders {
    private RadioSquadOrders(){}
    static final Set<String> OPS=Set.of("smoke","signal","split","merge","balance","line","lineAdd","omit","earlier","place");

    private static boolean allowed(ServerPlayer p,RegionOrders service,RegionTask parent,Participant u,int iff){
        return u!=null && u.type()==Participant.FOOT && u.key().startsWith("F") && visible(p,service,parent,u,iff);
    }
    private static boolean visible(ServerPlayer p,RegionOrders service,RegionTask parent,Participant u,int iff){
        if(u==null || u.owner()==null || !u.available())return false;
        var owner=p.getServer().getPlayerList().getPlayer(u.owner());
        return owner!=null && owner.level()==p.level() && RegionOrders.team(p).equals(RegionOrders.team(owner))
            && (parent==null?p.getUUID().equals(u.owner()):parent.joined.contains(u.owner()) && (parent.mask&u.type())!=0)
            && service.air.allowed(u.key(),RegionOrders.team(p),iff);
    }
    private static boolean point(ServerPlayer p,int x,int z){
        return CampaignIntel.inWorld(new Vec3(x+.5,0,z+.5)) && p.serverLevel().getWorldBorder().isWithinBounds(new BlockPos(x,0,z));
    }
    private static boolean valid(ServerPlayer p,RegionGoal g,int n){
        for(int j=0;j<n;j++)if(!point(p,(int)Math.floor(g.slotX(j,n)),(int)Math.floor(g.slotZ(j,n))))return false;
        return true;
    }
    static void probe(ServerPlayer p,RegionRequest r,RegionOrders service,int iff,CompoundTag out){
        out.putString("probe",r.arg());out.putInt("x",r.x());out.putInt("z",r.z());
        var t=service.membership(p.getUUID());
        Participant u=service.units.get(r.arg());
        if(!visible(p,service,t,u,iff) || !point(p,r.x(),r.z()) || t!=null && !t.leader.equals(p.getUUID()))return;
        var l=p.serverLevel();
        if(u.type()==Participant.VEHICLE){
            var goal=new RegionGoal(r.x(),r.z(),-1,-1).rapid(r.screen());
            out.putIntArray("path",service.transit.roadPlan(l,u.x(),u.z(),goal));
            out.putBoolean("road",true);
            return;
        }
        if(u.type()!=Participant.FOOT)return;
        var walker=RegionSquads.members(l,u).stream().filter(s->!s.isPassenger()).min(
            Comparator.comparingDouble(s->Math.hypot(s.getX()-u.x(),s.getZ()-u.z()))).orElse(null);
        if(walker==null)return;
        var target=new RegionGoal(r.x(),r.z(),-1,-1);
        double distance=target.distance(walker.getX(),walker.getZ());
        int[] path;
        if(distance>=96){
            path=service.transit.roadPlan(l,walker.getX(),walker.getZ(),target);
            out.putBoolean("road",true);
        }else{
            path=WalkPreview.find(new SoldierWorld(l),walker.getBlockX(),walker.getBlockY(),walker.getBlockZ(),r.x(),r.z(),420);
        }
        out.putIntArray("path",path);
    }
    static String apply(ServerPlayer p,RegionRequest r,RegionOrders service,RegionTask parent,int iff,CompoundTag out){
        boolean utility=r.action().equals("smoke")||r.action().equals("signal");
        if(r.source()!=RegionRequest.RADIO&&(!utility||r.source()!=RegionRequest.HAND))return "请使用战术电台";
        String[] args=r.arg().split("[|]",-1);
        String[] keys=args[0].split(",",-1);
        Set<String> picked=new LinkedHashSet<>(Arrays.asList(keys));
        if(keys.length>RegionTask.MAX_GROUPS || keys.length!=picked.size())return "编组无效";
        List<Integer> sizes=new ArrayList<>();
        for(String key:picked){
            var u=service.units.get(key);
            if(!allowed(p,service,parent,u,iff))return "请重新选择可用步兵";
            sizes.add(u.size());
        }
        String action=r.action();
        if(utility){
            if(args.length!=1||picked.isEmpty())return "请先选中班组";
            if(action.equals("signal")){
                if(!RegionControl.allowedPoint(p,r,iff))return "标记点无效";
                var nearest=picked.stream().map(service.units::get)
                    .min(Comparator.comparingDouble(u->Math.hypot(r.x()-u.x(),r.z()-u.z()))).orElseThrow();
                return FieldSignals.request(p.serverLevel(),nearest.x(),nearest.z(),r.x(),r.z());
            }
            int done=0;String reply="无法投烟";
            for(String key:picked){
                var unit=service.units.get(key);
                reply=service.outside.smoke(p.serverLevel(),unit);
                if(reply.startsWith("§a")){service.setDirty();done++;}
            }
            return picked.size()==1||done==0?reply:"§a已下令投烟 "+done+" / "+picked.size()+" 班";
        }
        if(action.equals("split") || action.equals("balance") || action.equals("merge")){
            if(args.length!=1)return "编组无效";
            var result=new ArrayList<String>();
            String reply=FriendGroup.reorganize(p.serverLevel(),p.getUUID(),picked,action,result);
            if(result.isEmpty())return reply;
            if(parent!=null){
                for(String k:picked){parent.routes.remove(k);parent.release(k);parent.exits.remove(k);}
                if(parent.selected.removeAll(picked))parent.selected.addAll(result);
                if(parent.reselect && parent.routes.isEmpty())service.plans.remove(parent.id);
                service.changed(parent,action);
            }
            service.scan(p.serverLevel(),CampaignSavedData.get(p.serverLevel()),p.level().getGameTime());
            out.putString("roster",String.join(",",result));
            return reply;
        }
        if(args.length!=4 || !point(p,r.x(),r.z()) && (action.startsWith("line") || action.equals("place")))return "目标无效";
        try{
            if(action.startsWith("line")){
                int mode=Integer.parseInt(args[3]);
                if(mode<0 || mode>3)return "指令无效";
                var goals=RadioMoves.line(r.x(),r.z(),Integer.parseInt(args[1]),Integer.parseInt(args[2]),sizes);
                if(goals.size()!=keys.length)return "请缩短阵列";
                boolean append=action.equals("lineAdd");
                int extra=0;
                for(int i=0;i<keys.length;i++){
                    if(!valid(p,goals.get(i),sizes.get(i)))return "阵列越界";
                    RegionTask route=parent==null?null:parent.routes.get(keys[i]);
                    if(route==null)extra++;
                    else if(append && route.queue.size()>=RegionTask.MAX_QUEUE)return "队列已满";
                }
                if(parent==null){
                    parent=new RegionTask(UUID.randomUUID(),p.getUUID(),RegionOrders.team(p),new RegionGoal(r.x(),r.z(),-1,-1),mode);
                    parent.reselect=true;service.plans.put(parent.id,parent);
                }
                if(parent.routes.size()+extra>96)return "独立任务已满";
                UUID batch=UUID.randomUUID();parent.iff=iff;
                for(int i=0;i<keys.length;i++)parent.direct(keys[i],goals.get(i),mode,append,batch);
                service.changed(parent,action);
                return "§a已指定队形 · "+keys.length+" 班";
            }
            RegionTask route=parent==null?null:parent.routes.get(keys[0]);
            if(keys.length!=1 || !RadioMoves.matches(route,args[1],Long.parseLong(args[2])))return "路线已变化，请重新选择";
            int idx=Integer.parseInt(args[3]);
            if(idx<0 || idx>route.queue.size())return "目标点已变化";
            RegionGoal node=idx==0?route.goal:new ArrayList<>(route.queue).get(idx-1);
            if(action.equals("place") && !valid(p,node.shift(r.x(),r.z()),sizes.get(0)))return "目标越界";
            if(!RadioMoves.edit(route,action,idx,r.x(),r.z()))return "当前节点不可调整";
            service.changed(parent,action);
            return "§a已更新本班路线";
        }catch(NumberFormatException ex){return "指令参数无效";}
    }
    static void report(ServerPlayer p,Participant u,RegionTask route,CompoundTag row){
        row.putBoolean("mine",p.getUUID().equals(u.owner()));
        if(RegionOrders.remoteGroups(p.serverLevel()).report(u,row))return;
        RegionSquads.describe(p.serverLevel(),u,row);
        if(route==null || !route.individual || !u.available())return;
        var group=RegionSquads.members(p.serverLevel(),u);
        double best=Double.POSITIVE_INFINITY;
        for(var s:group)best=Math.min(best,route.goal.distance(s.getX(),s.getZ()));
        int lag=0,stuck=0,aboard=0;
        for(var s:group){
            if(s.isPassenger()){aboard++;continue;}
            if(route.goal.distance(s.getX(),s.getZ())-best>24)lag++;
            if(!route.goal.building() && s.radioStalled(route.id,route.stage,route.goal.line()?
                RadioMoves.pending(route.goal,group.indexOf(s),group.size(),s.getX(),s.getZ()):route.goal.distance(s.getX(),s.getZ())>5))stuck++;
            var path=s.getNavigation().getPath();
            if(path==null || path.isDone() || row.contains("walk"))continue;
            int i=path.getNextNodeIndex(),len=Math.min(32,path.getNodeCount()-i);
            if(len<=0)continue;
            int[] nodes=new int[len*2+2];nodes[0]=s.getBlockX();nodes[1]=s.getBlockZ();
            for(int n=0;n<len;n++){var node=path.getNode(i+n);nodes[2+2*n]=node.x;nodes[3+2*n]=node.z;}
            row.putIntArray("walk",nodes);
        }
        int absent=Math.max(0,u.size()-group.size());
        String detail=(stuck>0?"停滞 "+stuck+" ":"")+(lag>0?"掉队 "+lag+" ":"")+(aboard>0?"搭乘 "+aboard+" ":"")+(absent>0?"离组 "+absent:"");
        if(!detail.isBlank())row.putString("detail",detail.trim());
    }
}
