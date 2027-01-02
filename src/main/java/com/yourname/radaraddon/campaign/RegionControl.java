package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.campaign.soldier.RegionSquads;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.radionet.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static com.yourname.radaraddon.network.RegionRequest.*;

/** Every entry point uses server-side membership, a task revision and the physical device check. */
public final class RegionControl {
    private RegionControl() {}
    private static boolean access(ServerPlayer p,RegionRequest r) {
        if(p.isSpectator() || !p.isAlive() || p.serverLevel()!=p.getServer().overworld())return false;
        return switch(r.source()) {
            case CABIN -> AirTaxi.aboard(p) && p.isHolding(MianbaosModernwarfareModItems.FIRESUPPORTCALLERMORTAR.get());
            case RADIO -> RadioNetOps.nearRadio(p,r.station());
            case HALL -> CompanyHallActionPacket.requireNearHall(p,r.station());
            case HAND -> p.isHolding(MianbaosModernwarfareModItems.FIRESUPPORTCALLERMORTAR.get());
            default -> false;
        };
    }

    private static int network(ServerPlayer p,RegionRequest r) {
        RadioStationSnap near=r.source()==RADIO?RadioNetIndex.get(p.serverLevel(),r.station()):RadioNetOps.findNear(p);
        if(near!=null)return near.iff;
        BlockPos last=RadioWornStation.last(p.getUUID());
        if(last==null)return 0;
        RadioStationSnap old=RadioNetIndex.get(p.serverLevel(),last);
        if(old==null || old.iff<=0)return 0;
        return RadioNetFeed.listeners(p.level().dimension(),old.iff,p.level().getGameTime()).contains(p.getUUID())?old.iff:0;
    }

    static boolean allowedPoint(ServerPlayer p,RegionRequest r,int iff) {
        ServerLevel l=p.serverLevel();
        Vec3 point=new Vec3(r.x()+.5,0,r.z()+.5);
        if(!CampaignIntel.inWorld(point) || !l.getWorldBorder().isWithinBounds(BlockPos.containing(point)))return false;
        if(r.source()!=HAND)return true;
        Vec3 at=CampaignIntel.playerPos(p);
        if(at!=null && Math.hypot(point.x-at.x,point.z-at.z)<=AirSupportWheel.AIM_RANGE+2)return true;
        if(iff<=0)return false;
        for(RadioMarkSnap m:RadioNetView.marks(RadioNetSavedData.get(l).marks,iff,p.getUUID()))
            if(Math.floor(m.x)==r.x() && Math.floor(m.z)==r.z())return true;
        return false;
    }

    public static void receive(ServerPlayer p,RegionRequest r) {
        if(p.getServer()==null || p.serverLevel()!=p.getServer().overworld())return;
        ServerLevel l=p.serverLevel();
        long now=l.getGameTime();
        RegionOrders service=RegionOrders.get(l);
        if(r.source()==RADIO && (r.action().equals("read") || r.action().equals("survey") || r.action().equals("surveyStop"))){
            if(service.enabled && access(p,r))RadioSurvey.handle(p,r);
            else if(!r.action().equals("read"))RadioSurvey.reject(p,r,service.enabled?"请靠近电台":"区域协同已关闭");
            if(!r.action().equals("read"))return;
        }
        if(r.action().equals("lots")){
            RadioBuildings buildings=service.transit.buildings;
            if(r.source()!=RADIO || !service.enabled || !access(p,r) || !allowedPoint(p,r,0)
                || now-buildings.queries.getOrDefault(p.getUUID(),-100L)<5)return;
            buildings.queries.put(p.getUUID(),now);
            RadioNetChannel.sendTo(p,new RegionSnapshot(r.screen(),buildings.describe(l,r.x(),r.z())));
            return;
        }
        if(r.action().equals("probe")){
            if(r.source()!=RADIO || !service.enabled || !access(p,r) || now-service.probes.getOrDefault(p.getUUID(),-100L)<8)return;
            service.probes.put(p.getUUID(),now);
            if(service.plans.isEmpty() && service.snapshotDue(now))service.scan(l,CampaignSavedData.get(l),now);
            CompoundTag path=new CompoundTag();
            RadioSquadOrders.probe(p,r,service,network(p,r),path);
            RadioNetChannel.sendTo(p,new RegionSnapshot(r.screen(),path));
            return;
        }
        boolean reading=r.action().equals("read");
        Map<UUID,Long> limits=reading?service.requests:service.edits;
        if(now-limits.getOrDefault(p.getUUID(),-100L)<(reading?4:1))return;
        limits.put(p.getUUID(),now);
        CompoundTag data=new CompoundTag();
        if(!service.enabled || !access(p,r))data.putString("error",service.enabled?"请靠近设备或手持对讲机":"区域协同已关闭");
        else if(r.source()==CABIN){
            AirSupportSortie flight=AirSupportOps.transport(p);
            if(flight==null)return;
            String key="R"+flight.id;
            String op=r.action().startsWith("+")?r.action().substring(1):r.action();
            String reply=reading?"":!key.equals(r.arg()) || !Set.of("advance","hold","gather","return","unload","pop","cancel").contains(op)
                ?"请选择本机":AirTaxi.dispatch(p,flight,op,r.x()+.5,r.z()+.5,Set.of(),r.action().startsWith("+"));
            data.putBoolean("accepted",reply.startsWith("§a"));
            data.putString("op",r.action());data.putString("reply",reply);
            var pilot=com.yourname.radaraddon.ai.tac.HeliDriver.pilot(flight.shipId);
            if(pilot!=null && pilot.taxi!=null){
                ListTag rows=new ListTag();CompoundTag row=new CompoundTag();
                row.putString("key",key);row.putString("name","运输直升机");row.putBoolean("chosen",true);
                row.putBoolean("available",true);row.putBoolean("lift",true);row.putBoolean("transport",true);
                row.putDouble("x",p.getX());row.putDouble("z",p.getZ());
                row.putInt("type",Participant.HELI);row.putInt("count",1);
                pilot.taxi.describe(row);rows.add(row);data.put("members",rows);data.putBoolean("manual",true);
            }
        }
        else {
            int iff=network(p,r);
            if(service.plans.isEmpty() && (r.source()==RADIO||r.source()==HAND) && service.snapshotDue(now))
                service.scan(l,CampaignSavedData.get(l),now);
            RegionTask before=service.membership(p.getUUID());
            long version=before==null?0:before.version;
            String reply=apply(p,r,service,iff,data);
            RegionTask after=service.membership(p.getUUID());
            data.putBoolean("accepted",reply.startsWith("§a") || before!=after || after!=null && after.version!=version);
            data.putString("reply",reply);
            data.putString("op",r.action());
            data.putInt("iff",iff);
            snapshot(p,service,data,iff,r.source()==RADIO||r.source()==HAND);
        }
        RadioNetChannel.sendTo(p,new RegionSnapshot(r.screen(),data));
    }

    private static String apply(ServerPlayer p,RegionRequest r,RegionOrders service,int iff,CompoundTag data) {
        String op=r.action();
        if(op.equals("read"))return "";
        UUID me=p.getUUID();
        String team=RegionOrders.team(p);
        RegionTask own=service.membership(me);
        RegionTask t=service.plans.get(r.id());
        if(t==null && !NEW.equals(r.id()) || t!=null && (t.version!=r.version() || !t.team.equals(team)))
            return "任务已变化，请按最新状态操作";
        if(op.equals("join")) {
            if(own!=null || t==null || t.joined.size()>=16 || !availableLeader(p,t))return "无法加入";
            t.joined.add(me);
            service.changed(t,"成员加入");
            return "已加入，可随时退出";
        }
        if(own!=t)return "请先退出当前任务";
        if(t!=null && !me.equals(t.leader)) {
            if(!op.equals("leave"))return "仅发起人可修改任务";
            t.joined.remove(me);
            service.changed(t,"成员退出");
            return "已退出";
        }
        if(op.equals("repair")){
            Participant u=service.units.get(r.arg());
            if(r.source()!=RADIO || u==null || u.type()!=Participant.VEHICLE || !me.equals(u.owner()))
                return "请选择自己的支援车";
            return FriendlyArmor.repair(p,FriendlyArmor.transport(p.serverLevel(),u.key(),me));
        }
        if(RadioSquadOrders.OPS.contains(op))return RadioSquadOrders.apply(p,r,service,t,iff,data);
        boolean append=op.startsWith("+");
        if(append)op=op.substring(1);
        if(op.equals("attack"))return "请右击可见的敌标";
        if(op.startsWith("atk")){
            if(append || r.source()!=RADIO || r.arg().isEmpty() || r.arg().equals("*"))return "请选中地面班组";
            op="attack";
        }
        int mode=switch(op) {
            case "advance","fast","enter","attack" -> RegionTask.ADVANCE;
            case "hold" -> RegionTask.HOLD;
            case "gather" -> RegionTask.GATHER;
            case "return" -> RegionTask.RETURN;
            default -> -1;
        };
        boolean transport=op.equals("unload") || op.equals("board") || op.equals("embark") || op.equals("dismount");
        boolean editRoute=(op.equals("pop") || op.equals("cancel")) && !r.arg().isEmpty();
        if(mode>=0 || transport || editRoute || op.equals("enqueue")) {
            boolean explicit=!r.arg().isEmpty() && !r.arg().equals("*");
            if((op.equals("fast") || op.equals("enter")) && (!explicit || r.source()!=RADIO))return "请在电台选择单位";
            if((transport || append || editRoute) && !explicit)return "请先选中单位";
            if(!editRoute && !op.equals("dismount") && !allowedPoint(p,r,iff))return "请选世界内的有效坐标或同网标记";
            RegionGoal goal=mode>0?new RegionGoal(r.x(),r.z(),-1,-1):RegionOrders.point(r.x(),r.z());
            if(op.equals("enqueue")) {
                if(r.source()!=RADIO || t==null || t.order!=RegionTask.ADVANCE)return "请先下达推进指令";
                if(t.queue.size()>=RegionTask.MAX_QUEUE)return "队列上限为 12 个区域";
                if(!t.append(goal))return "与上一目标相同";
                service.changed(t,"追加区域");
                return "已追加至队尾";
            }
            // One command, one server decision. Never turn a stale selection into an all-units order.
            Set<String> picked=new LinkedHashSet<>();
            if(!r.arg().isEmpty()) {
                if(r.source()!=RADIO)return "请使用战术电台";
                if(!r.arg().equals("*")) {
                    String[] keys=r.arg().split(",",-1);
                    if(keys.length>RegionTask.MAX_GROUPS+(op.equals("board") || op.equals("embark")?1:0))return "最多选择 8 组";
                    for(String key:keys) {
                        Participant u=service.units.get(key);
                        if(u==null || u.owner()==null || !u.available() || !picked.add(key) ||
                           !(t==null?me.equals(u.owner()):t.joined.contains(u.owner())) ||
                           !service.air.allowed(key,team,iff) || t!=null && (t.mask & u.type())==0)
                            return "编组有变化，请重新选择";
                        ServerPlayer owner=p.getServer().getPlayerList().getPlayer(u.owner());
                        if(owner==null || owner.level()!=p.level() || !team.equals(RegionOrders.team(owner)))
                            return "成员已离队";
                    }
                }
            }
            if(explicit){
                return selected(p,r,service,t,team,iff,op,mode,append,picked);
            }
            if(t==null) {
                t=new RegionTask(UUID.randomUUID(),me,team,goal,mode);
                service.plans.put(t.id,t);
            } else {
                if(!t.routes.isEmpty() && r.arg().isEmpty())return "已有独立指令，请在战术电台选择单位";
                t.routes.clear();t.queue.clear();
                t.move(goal,mode);
            }
            if(!r.arg().isEmpty()) {
                t.selected.clear();
                t.selected.addAll(picked);
                t.reselect=false;
            }
            if(iff>0 || r.source()==RADIO)t.iff=iff;
            service.changed(t,"新指令");
            return t.reselect?"请在战术电台重选成员":t.selected.isEmpty()?"已下达 · 自动编组":"已下达 · "+t.selected.size()+" 组";
        }
        if(t==null)return "请先下达区域指令";
        if(op.equals("cancel")) {
            service.plans.remove(t.id);
            service.changed(t,"取消");
            return "已解除协同";
        }
        if(r.source()!=RADIO)return "请在战术电台调整编组";
        switch(op) {
            case "pop" -> t.queue.pollLast();
            case "priority" -> t.priority=(t.priority+1)%3;
            case "type" -> {
                int bit=switch(r.arg()) {
                    case "1" -> 1; case "2" -> 2; case "4" -> 4; case "8" -> 8; case "16" -> 16; default -> 0;
                };
                if(bit==0 || t.mask==bit)return "至少保留一个类别";
                t.mask^=bit;
            }
            case "auto" -> {return "请在地图上为自动编组指定目标";}
            case "unit" -> {
                Participant u=service.units.get(r.arg());
                if(t.selected.contains(r.arg())) {
                    t.selected.remove(r.arg());
                    if(t.selected.isEmpty())t.reselect=true;
                } else {
                    if(u==null || !t.joined.contains(u.owner()) || !service.air.allowed(u.key(),team,iff) ||
                        !u.available() || (t.mask & u.type())==0)return "成员已不可用，或所属类别未开启";
                    if(t.selected.size()>=RegionTask.MAX_GROUPS)return "最多选择 8 组";
                    t.selected.add(u.key()); t.reselect=false;
                }
                t.iff=iff;
            }
            default -> {return "无效请求";}
        }
        service.changed(t,op);
        return "调整已保存";
    }

    private static String selected(ServerPlayer p,RegionRequest r,RegionOrders service,RegionTask t,
                                   String team,int iff,String op,int mode,boolean append,Set<String> picked) {
        UUID me=p.getUUID();
        boolean edit=op.equals("pop") || op.equals("cancel");
        Integer enemy=null;
        if(op.equals("attack")){
            try{enemy=Integer.valueOf(r.action().substring(3));}catch(NumberFormatException bad){return "无效敌标";}
            var sight=com.yourname.radaraddon.campaign.soldier.RadioSight.live(p,enemy);
            if(sight==null || Math.hypot((double)sight.getInt("x")-r.x(),(double)sight.getInt("z")-r.z())>48)
                return "目标已失去目视，请重新选择";
            if(picked.isEmpty() || picked.stream().anyMatch(k->service.units.get(k).air()))return "请选择地面班组";
        }
        boolean manual=op.equals("embark");
        boolean lift=op.equals("unload") || op.equals("board") || manual;
        FriendlyTank ground=null;
        if(!op.equals("dismount") && picked.stream().anyMatch(service.outside::onboard))
            return "已安排接送，请先选择载具卸载或让步兵下车";
        if(op.equals("dismount")){
            if(append || picked.stream().anyMatch(k->service.units.get(k).type()!=Participant.FOOT))return "请只选步兵";
            if(service.outside.dismount(me,picked))service.setDirty();
            FriendlyArmor.exit(p.serverLevel(),picked);
            return "§a已通知停车下客";
        }
        List<Participant> vehicles=new ArrayList<>();
        double width=0,length=0;
        Set<String> infantry=new LinkedHashSet<>();
        AirSupportSortie flight=null;
        String aircraft=null;
        for(String key:picked){
            Participant u=service.units.get(key);
            if(op.equals("enter") && u.type()!=Participant.FOOT)return "仅步兵可进驻";
            if(!edit && u.type()==Participant.VEHICLE){
                FriendlyTank tank=FriendlyArmor.transport(p.serverLevel(),key,u.owner());
                if(tank!=null && tank.service.busy())return "车辆救援中，请稍后再下令";
                if(!lift && enemy==null){
                    String model=tank==null?"":tank.model;
                    GroundModel body="n1000".equalsIgnoreCase(model)?GroundModel.N1000:
                            "truck".equals(model) || "ifv8".equals(model)?GroundModel.wheeled(model):GroundModel.T72;
                    width=Math.max(width,body.width);
                    length=Math.max(length,body.length);
                    vehicles.add(u);
                }
            }
            if(manual && u.type()==Participant.VEHICLE){
                if(ground!=null)return "请指定一辆友军载具";
                ground=FriendlyArmor.transport(p.serverLevel(),key,u.owner());
                if(ground==null || !me.equals(u.owner()))return "请选择自己的可用支援车";
            }else if(service.air.transport(key)!=null){
                if(flight!=null || !me.equals(u.owner()))return "请选择自己的运输直升机";
                flight=service.air.transport(key);aircraft=key;
            }else if(u.type()==Participant.FOOT && me.equals(u.owner()))infantry.add(key);
            else if(manual)return "请选择自己的步兵和一台载具";
            RegionTask route=t==null?null:t.routes.get(key);
            if(!lift && append && route!=null && route.queue.size()>=RegionTask.MAX_QUEUE)return "队列已满";
        }
        if(manual && (infantry.isEmpty() || (flight==null)==(ground==null)))return "请指定一台载具及步兵小队";
        if(lift && (ground!=null || flight!=null)){
            String key=ground!=null?"T"+ground.token:aircraft;
            if(ground!=null && ground.ride!=null && !ground.ride.empty())return "载具正在接送实体步兵";
            String answer=service.outside.transport(p,key,op,infantry,r.x()+.5,r.z()+.5,append);
            if(answer!=null){
                if(answer.startsWith("§a")){
                    service.setDirty();
                    if(t!=null){
                        for(var k:infantry){t.routes.remove(k);t.release(k);}
                        service.changed(t,"远距接送");
                    }
                }
                return answer;
            }
        }
        if(ground!=null){
            if(append || ground.ride!=null && ground.ride.busy())return "载具正在接送，请稍候";
            var soldiers=RegionSquads.manifest(p.serverLevel(),me,infantry);
            if(soldiers.isEmpty() || soldiers.size()!=infantry.stream().mapToInt(k->service.units.get(k).size()).sum()
                    || soldiers.stream().anyMatch(s->FriendlyArmor.riding(s) || s.busyTransport()))return "班组已有成员在乘车或接送中";
            var at=com.yourname.radaraddon.vs2.VsPhysics.worldPos(com.yourname.radaraddon.vs2.VsPhysics.loadedShipById(ground.level,ground.ship));
            if(!CampaignIntel.inWorld(at) || soldiers.stream().anyMatch(s->s.distanceToSqr(at)>160*160))return "请先将步兵集结到车辆 160 米内";
            if(ground.ride==null)ground.ride=new RadioRide(ground);
            ground.ride.board(soldiers);
            if(t!=null){
                for(String key:picked){t.routes.remove(key);t.release(key);}
                if(t.reselect && t.routes.isEmpty() && t.joined.size()==1)service.plans.remove(t.id);
                service.changed(t,"指定乘车");
            }
            return "§a停车接人 · 满员后自动分队";
        }
        if(lift && (flight==null || op.equals("board") && infantry.isEmpty()))return "请选择运输机和己方步兵";
        if(t!=null && !lift && !edit && t.routes.size()+picked.stream().filter(k->!t.routes.containsKey(k)).count()>96)
            return "独立任务已满，请先取消闲置任务";
        RegionGoal destination=new RegionGoal(r.x(),r.z(),-1,-1);
        Map<String,RegionGoal> parking=ArmorParking.assign(vehicles,destination,width,length);
        // Validate every displaced stop before dispatching the first member of a mixed order.
        for(RegionGoal slot:parking.values()){
            if(!CampaignIntel.inWorld(new Vec3(slot.x()+.5,0,slot.z()+.5))
                    || !p.serverLevel().getWorldBorder().isWithinBounds(new BlockPos(slot.x(),0,slot.z())))
                return "车队停车位超出边界，请向内移动";
        }
        String reply=null;
        if(flight!=null){
            reply=AirTaxi.dispatch(p,flight,op.equals("fast")?"advance":op,r.x()+.5,r.z()+.5,lift?infantry:Set.of(),append);
            if(!reply.startsWith("§a"))return reply;
            picked.remove(aircraft);
        }
        if(lift || picked.isEmpty()){
            if(t!=null){
                if(!append && !edit && lift)for(String key:infantry){t.routes.remove(key);t.release(key);}
                if(t.reselect && t.routes.isEmpty() && t.joined.size()==1)service.plans.remove(t.id);
                service.changed(t,"运输指令");
            }
            return reply;
        }
        if(edit && t==null)return "暂无路线";
        RegionGoal target=destination;
        if(op.equals("enter")){
            if(service.transit.buildings.at(p.serverLevel(),r.x(),r.z())==null)return "建筑已变化，请重新选择";
            target=target.enter();
        }
        if(!append && !op.equals("pop"))FriendlyArmor.exit(p.serverLevel(),picked);
        RegionTask parent=t;
        if(parent==null){
            parent=new RegionTask(UUID.randomUUID(),me,team,target,mode);
            parent.reselect=true; // no implicit orders for non-selected units
            service.plans.put(parent.id,parent);
        }
        parent.iff=iff;
        UUID batch=UUID.randomUUID();
        for(String key:picked){
            RegionTask route=parent.routes.get(key);
            if(op.equals("pop")){
                if(route!=null){route.queue.pollLast();route.modes.pollLast();route.version++;}
            }else if(op.equals("cancel")){
                parent.routes.remove(key);
            }else {
                boolean quick=op.equals("fast") && !service.units.get(key).air();
                RegionGoal stop=parking.getOrDefault(key,target);
                parent.direct(key,quick?stop.rapid(batch):stop,mode,append,batch);
                if(enemy!=null)parent.routes.get(key).attack=enemy;
            }
        }
        if(parent.reselect && parent.routes.isEmpty())service.plans.remove(parent.id);
        service.changed(parent,op);
        return (enemy!=null?"攻击敌标":edit?"已更新":append?"已追加":op.equals("fast")?"快速移动":op.equals("enter")?"进驻建筑":"已下达")+" · "+picked.size()+" 组"+(parking.isEmpty()?"":" · 分配 "+parking.size()+" 个车位");
    }

    private static boolean availableLeader(ServerPlayer p,RegionTask t) {
        ServerPlayer leader=p.getServer().getPlayerList().getPlayer(t.leader);
        return leader!=null && leader.level()==p.level() && !leader.isSpectator() && t.team.equals(RegionOrders.team(leader));
    }

    private static void snapshot(ServerPlayer p,RegionOrders s,CompoundTag data,int iff,boolean advanced) {
        String team=RegionOrders.team(p);
        RegionTask own=s.membership(p.getUUID());
        if(own!=null && !team.equals(own.team))own=null;
        if(own!=null) {
            data.put("plan",RegionPlanData.describe(own));
            data.putBoolean("leader",own.leader.equals(p.getUUID()));
            data.putBoolean("manual",own.reselect || !own.selected.isEmpty());
            data.putBoolean("scoped",own.reselect && !own.routes.isEmpty());
        } else {
            ListTag options=new ListTag();
            for(RegionTask t:s.plans.values())if(options.size()<32 && t.team.equals(team) && availableLeader(p,t)) {
                CompoundTag row=RegionPlanData.describe(t);
                row.putString("name",p.getServer().getPlayerList().getPlayer(t.leader).getScoreboardName());
                options.add(row);
            }
            data.put("options",options);
        }
        if(!advanced)return;
        ListTag rows=new ListTag();
        for(Participant u:s.units.values()) {
            if(u.owner()==null || !(own==null?p.getUUID().equals(u.owner()):own.joined.contains(u.owner())))continue;
            ServerPlayer owner=p.getServer().getPlayerList().getPlayer(u.owner());
            if(owner==null || !team.equals(RegionOrders.team(owner)) || !s.air.allowed(u.key(),team,own==null?iff:own.iff))continue;
            RegionTask route=own==null?null:own.route(u.key());
            Assignment a=route==null?null:route.active.get(u.key());
            CompoundTag row=new CompoundTag();
            row.putString("key",u.key()); row.putString("name",owner.getScoreboardName()+" · "+u.label()+" ×"+u.size());
            row.putDouble("x",u.x()); row.putDouble("z",u.z());
            row.putInt("type",u.type()); row.putInt("count",u.size());
            row.putString("owner",owner.getScoreboardName());
            row.putBoolean("available",u.available());
            row.putBoolean("active",a!=null);
            row.putBoolean("chosen",own!=null && own.selected.contains(u.key()));
            String status=u.available()?"待命":"独立指令";
            if(own!=null) {
                status=route.exits.getOrDefault(u.key(),status);
                row.putInt("distance",(int)route.goal.distance(u.x(),u.z()));
                if(route.individual)row.put("route",RegionPlanData.describe(route));
            }
            row.putString("state",a==null?status:a.state());
            if(u.type()==Participant.FIGHTER || u.type()==Participant.BOMBER){
                var dir=s.air.heading(u.key());
                if(dir!=null && Double.isFinite(dir.x+dir.z) && Math.hypot(dir.x,dir.z)>.01)
                    row.putDouble("heading",Math.atan2(dir.z,dir.x));
            }
            if(u.type()==Participant.VEHICLE){
                FriendlyTank tank=FriendlyArmor.transport(p.serverLevel(),u.key(),u.owner());
                if(tank!=null){
                    if(!tank.custom) row.putBoolean("ride",p.getUUID().equals(tank.owner));
                    row.putString("name",owner.getScoreboardName()+" · "+tank.model.toUpperCase(Locale.ROOT));
                    row.putString("model",tank.model.toUpperCase(Locale.ROOT));
                    row.putString("detail",FriendlyArmor.condition(tank));
                    if(!tank.custom && !tank.service.status().isEmpty())row.putBoolean("damage",true);
                    if(!tank.custom && tank.service.busy())row.putBoolean("service",true);
                    if(!tank.custom && tank.owner.equals(p.getUUID()) && tank.service.canRequest()
                            && (tank.ride==null || tank.ride.empty()))row.putBoolean("repair",true);
                    if(tank.ride!=null)row.putString("state",tank.ride.status());
                    row.putIntArray("drive",com.yourname.radaraddon.ai.ground.GroundNavGoto.preview(tank.ship,u.x(),u.z()));
                    row.putIntArray("road",s.transit.remaining(u));
                }
            }
            if(u.type()==Participant.FOOT && u.owner()!=null && u.key().startsWith("F"))
                RadioSquadOrders.report(p,u,route,row);
            if(u.type()==com.yourname.radaraddon.ai.coordination.Participant.HELI){
                var pilot=com.yourname.radaraddon.ai.tac.HeliDriver.pilot(s.air.hull(u.key()));
                if(pilot!=null && pilot.transport()){
                    row.putString("name",owner.getScoreboardName()+" · 运输直升机");
                    row.putBoolean("lift",p.getUUID().equals(u.owner()));
                    row.putBoolean("transport",true);
                    if(pilot.taxi!=null)pilot.taxi.describe(row);
                }
                if(pilot!=null && (a!=null || pilot.taxi!=null) && pilot.waypoint()!=null){
                    var next=pilot.waypoint();
                    row.putDouble("legX",next.x);row.putDouble("legZ",next.z);row.putInt("eta",pilot.eta());
                }
            }
            s.outside.vehicleReport(u.key(),row);
            rows.add(row);
            if(rows.size()>=96)break;
        }
        if(own!=null && own.leader.equals(p.getUUID()))for(var exit:own.exits.entrySet())if(!s.units.containsKey(exit.getKey())) {
            CompoundTag row=new CompoundTag();
            row.putString("name","离队 "+exit.getKey().substring(0,Math.min(7,exit.getKey().length())));
            row.putString("state",exit.getValue()); rows.add(row);
        }
        data.put("members",rows);
        ListTag fronts=new ListTag();
        CampaignSiegeData.get(p.serverLevel()).fronts.battle.appendFormations(fronts,16);
        if(!fronts.isEmpty())data.put("armorFronts",fronts);
        if(advanced)com.yourname.radaraddon.campaign.soldier.RadioSight.append(p,data);
    }
}
