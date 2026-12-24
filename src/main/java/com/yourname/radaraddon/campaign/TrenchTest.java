package com.yourname.radaraddon.campaign;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.FrontPlatoon;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One reversible drill per overworld. Never insert fake towns, capture dates,
 * jobs, casualties or vehicles into the campaign siege ledger. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class TrenchTest extends SavedData {
    private static final String KEY="radaraddon_trench_drill";
    private TrenchField field,next;
    private UUID owner;
    private boolean clearing,battle;
    private FrontParty[] pair;
    private final FrontReserve exercise=new FrontReserve();
    private FrontRoster[] sides={new FrontRoster(),new FrontRoster()};
    private boolean occupied(){return sides[0].watch.changed() || sides[1].watch.changed();}
    private FrontSector sector(){return FrontSector.at(field.edge,field.edge.lo()+96);}
    private FrontTanks tanks=new FrontTanks();
    private final UUID attendance=UUID.randomUUID();
    private int post;
    private long progress,clock;

    static LiteralArgumentBuilder<CommandSourceStack> node(){
        var node=Commands.literal("trench").requires(s->s.hasPermission(2))
                .executes(c->run(c.getSource(),0));
        for(int n=1;n<=4;n++){
            int stage=n;
            node.then(Commands.literal(Integer.toString(n)).executes(c->run(c.getSource(),stage)));
        }
        return node.then(Commands.literal("battle").executes(c->run(c.getSource(),5)))
                .then(Commands.literal("clear").executes(c->run(c.getSource(),-1)));
    }
    private static TrenchTest get(ServerLevel l){
        return l.getDataStorage().computeIfAbsent(TrenchTest::load,TrenchTest::new,KEY);
    }
    private static int run(CommandSourceStack source,int action){
        var l=source.getLevel();
        if(!(source.getEntity() instanceof ServerPlayer player) || player.serverLevel()!=l
                || l.dimension()!=Level.OVERWORLD || !VsPhysics.isLiveLevel(l)){
            source.sendFailure(Component.literal("请在主世界由玩家执行战壕测试"));return 0;
        }
        var t=get(l);
        if(action==0){
            source.sendSuccess(()->Component.literal(t.status(l)),false);return 1;
        }
        if(action==-1){
            if(t.field==null){source.sendFailure(Component.literal("当前没有战壕测试场"));return 0;}
            t.next=null;t.clearing=true;t.battle=false;
            t.stop(l);
        }else{
            if(action==5 && player.isSpectator()){
                source.sendFailure(Component.literal("请退出旁观模式后启动交战"));return 0;
            }
            if(t.clearing){source.sendFailure(Component.literal("请等待旧阵地回收完成"));return 0;}
            if(t.field!=null && !player.getUUID().equals(t.owner)){
                source.sendFailure(Component.literal("已有其他管理员的演练场，清理后才能新建"));return 0;
            }
            if(action==5 && t.field!=null){
                if(!t.near(player)){
                    source.sendFailure(Component.literal("已有测试阵地，请回到 "+t.location()+" 或先执行 clear"));return 0;
                }
                t.battle=true;
            }else{
                var dir=player.getDirection();
                boolean along=dir.getStepZ()!=0;
                int home=-(along?dir.getStepZ():dir.getStepX());
                var edge=TrenchField.edge(player.getBlockX(),player.getBlockZ(),along,home,l.random.nextLong());
                var fresh=new TrenchField(edge,action==5?4:action);
                t.owner=player.getUUID();
                t.battle=action==5;
                if(t.field!=null){
                    t.next=fresh;t.clearing=true;t.stop(l);
                }else t.field=fresh;
            }
        }
        t.progress=l.getGameTime()+200;
        t.setDirty();
        source.sendSuccess(()->Component.literal(t.status(l)),true);
        return 1;
    }
    private String location(){return "X "+field.x()+" Z "+field.z();}
    private boolean near(ServerPlayer p){
        // Include the actual rear stations and their flanks on pre-compact saves.
        return Math.hypot(p.getX()-field.x(),p.getZ()-field.z())<=FrontApproach.REAR+130;
    }
    String status(ServerLevel l){
        if(field==null)return "战壕测试 · 1–4 建造，battle 满烈度交战，clear 清理。请选择开阔平地。";
        if(clearing)return "测试场回收中，剩余 "+field.log.writes.size()+" 格"+(tanks.occupied()?"，等待回收载具":"")
                +(next==null?"":"，随后建造第 "+next.stage+" 阶段")+"。请离开壕沟。";
        String prefix="战壕测试 "+field.stage+" 阶段 · "+location()+" · ";
        if(!field.built())return prefix+"施工 "+field.finished()+"/"+field.total
                +(battle?"，完工自动交战":"")+"。前方敌军，身后友军。";
        if(field.log.writes.isEmpty())return prefix+"无可施工位置，请远离城市、道路和水面，在开阔平地重新执行。";
        String summary=prefix+"已建 "+field.log.writes.size()+" 格，阵地 "+field.sites.size()+" 处，跳过 "+field.skipped+" 段";
        if(!battle)return summary+"。输入 /campaign test trench battle 开战";
        if(pair==null)return summary+(occupied()?"。远距演练中，接近后恢复双方守军"+tanks.remoteStatus():"。等待演练玩家到场");
        return prefix+"满烈度 · 步兵 我 "+pair[0].troops.count()+"/"+FrontSector.SLOTS+" 敌 "+pair[1].troops.count()
                +"/"+FrontSector.SLOTS+" · N-54 我 "+tanks.count(l,true)+" 敌 "+tanks.count(l,false)
                +tanks.status(l);
    }
    private void message(ServerLevel l,String text){
        if(l.getPlayerByUUID(owner) instanceof ServerPlayer p)p.sendSystemMessage(Component.literal(text));
    }

    private void stop(ServerLevel l){
        if(pair!=null){
            for(var side:pair)side.close(l);
            pair=null;
            AmmoChunkLeases.release(l,attendance);
        }
        tanks.observe(null,null);
    }
    private void attend(ServerLevel l,long now){
        // Renew a handful of tickets along the firing lines, never pin the whole rear area.
        if(now%20!=0)return;
        var e=field.edge;
        for(int side:new int[]{-1,1})for(int k=e.lo()+24;k<e.hi();k+=48){
            int m=FrontPlan.center(e,k,side,0);
            AmmoChunkLeases.request(l,attendance,new ChunkPos(e.x(k,m)>>4,e.z(k,m)>>4),LeasePurpose.OBSERVATION,3);
        }
    }
    private void fight(ServerLevel l,ServerPlayer player,CampaignSavedData d,CampaignCityData cd,long now){
        if(pair==null){
            var e=field.edge;
            var area=sector();
            exercise.clear();
            var pressure=new FrontPressure(e.seed());
            pair=new FrontParty[2];
            for(int i=0;i<2;i++){
                int side=i==0?e.home():-e.home();
                var troops=new FrontPlatoon(i==0,area.key()^side,pressure,sides[i]);
                pair[i]=new FrontParty(area,side,troops,field.done);
            }
        }
        attend(l,now);
        if(now%10==0 || pair[0].limit==0){
            tanks.observe(player,pair);
            tanks.maintain(l,now);
            for(var side:pair)side.update(l,now,FrontSector.SLOTS);
            pair[0].attack(l,pair[1],now);
            pair[1].attack(l,pair[0],now);
            setDirty();
        }
        // Exercise the same four seats and replacement clocks. Skip flight
        // admission roll. Each side still needs a safe pad, crew and respawn clock.
        if(now%4==0 && tanks.work(l,d,cd,now))setDirty();
        pair[(int)(now&1)].work(l,d,cd,now);
        if(!field.sites.isEmpty()){
            var site=field.sites.get(Math.floorMod(post++,field.sites.size()));
            if(site.next<=now && site.active(field.edge,field.stage) && l.isPositionEntityTicking(site.top())
                    && site.inspect(p->CampaignVillages.state(l,p)))
                site.next=now+FrontActions.act(l,d,site,now);
        }
    }

    private void step(ServerLevel l){
        if(field==null)return;
        long now=clock=l.getGameTime();
        var player=l.getPlayerByUUID(owner) instanceof ServerPlayer p && p.isAlive() && near(p)?p:null;
        boolean active=!clearing && battle && field.built() && !field.log.writes.isEmpty()
                && player!=null && !player.isSpectator();
        if(!active){
            if(pair!=null){stop(l);setDirty();}
            if(!clearing && battle && field.built() && now%20==0 && occupied()){
                exercise.exercise(sector(),sides,now,tanks);
                setDirty();
            }
            if(tanks.occupied() && now%5==0){tanks.maintain(l,now);setDirty();}
        }
        if(clearing){
            if(field.clear(l,System.nanoTime()+1_600_000L) && !tanks.occupied()){
                message(l,"演练场已清理，保留变动或受保护位置 "+field.kept+" 项。");
                field.release(l);
                field=next;next=null;clearing=false;tanks=new FrontTanks();
                exercise.clear();
                sides=new FrontRoster[]{new FrontRoster(),new FrontRoster()};
                setDirty();
                if(field!=null)message(l,status(l));
                return;
            }
            setDirty();
        }else if(player!=null && (active || !field.built())){
            var d=CampaignSavedData.get(l);
            if(!active && d.enabled && !CampaignRoadQuery.planningReady(l)){
                var graphs=CampaignRoadData.get(l).graphs;
                for(int i=0;i<graphs.length;i++){
                    var graph=graphs[i];
                    if(graph!=null && !graph.blockMaskReady(CampaignRoads.PARAMS)){
                        graph.warmBlockMask(CampaignRoads.PARAMS,CampaignRoads.builder(i)::cachedLine,128);
                        return;
                    }
                }
            }
            var cd=CampaignCityData.get(l);
            if(active)fight(l,player,d,cd,now);
            else{
                field.build(l,d,cd,System.nanoTime()+(l.getServer().getAverageTickTime()>45f?950_000L:3_500_000L));
                setDirty();
                if(field.built())progress=now;
            }
        }else return;
        if(now>=progress){
            message(l,status(l));
            progress=now+(active?600:200);
        }
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase==TickEvent.Phase.END && event.level instanceof ServerLevel l
                && l.dimension()==Level.OVERWORLD && VsPhysics.isLiveLevel(l))get(l).step(l);
    }
    @Override public CompoundTag save(CompoundTag tag){
        if(field==null)return tag;
        tag.putUUID("owner",owner);
        tag.put("field",field.save());
        if(next!=null)tag.put("next",next.save());
        tag.putBoolean("battle",battle);tag.putBoolean("clearing",clearing);
        tag.putLong("clock",clock);
        tag.put("armor",tanks.save(0));
        if(pair!=null)for(var party:pair)party.troops.remember();
        for(int i=0;i<sides.length;i++){
            FrontRoster side=sides[i];
            CompoundTag row=new CompoundTag();
            row.putLong("searched92",side.searched);row.putBoolean("secured92",side.secured);
            row.putLong("loss",side.missing);row.putLong("loss92",side.missingHigh);
            row.putLong("next",side.due);
            row.putLong("rush",side.chargeAfter);
            row.putInt("smokeSpent",side.smokeSpent);
            row.putLongArray("watch",side.watch.save(clock));
            tag.put("side"+i,row);
        }
        return tag;
    }
    static TrenchTest load(CompoundTag tag){
        var t=new TrenchTest();
        if(!tag.hasUUID("owner"))return t;
        t.owner=tag.getUUID("owner");
        t.field=TrenchField.load(tag.getCompound("field"));
        if(t.field==null)return t;
        t.clearing=tag.getBoolean("clearing");
        t.battle=tag.getBoolean("battle");
        if(t.clearing)t.next=TrenchField.load(tag.getCompound("next"));
        t.tanks=FrontTanks.load(tag.getCompound("armor"),tag.getLong("clock"));
        t.tanks.markDrill();
        t.clock=tag.getLong("clock");
        for(int i=0;i<t.sides.length;i++){
            FrontRoster side=t.sides[i];
            CompoundTag row=tag.getCompound("side"+i);
            side.restoreLoss(row.getLong("loss"),row.getLong("loss92"));
            side.searched=row.getLong("searched92");side.secured=row.getBoolean("secured92");
            side.due=Math.min(t.clock+FrontRoster.WAVE,row.getLong("next"));
            side.chargeAfter=Math.min(t.clock+FrontRoster.CHARGE_REST,row.getLong("rush"));
            side.smokeSpent=row.getInt("smokeSpent");
            side.watch.load(row.getLongArray("watch"),t.clock);
        }
        return t;
    }
}
