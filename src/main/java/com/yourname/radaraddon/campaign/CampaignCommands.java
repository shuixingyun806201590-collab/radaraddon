package com.yourname.radaraddon.campaign;
import com.mojang.brigadier.arguments.*;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CampaignCommands {
    private CampaignCommands(){}
    @SubscribeEvent public static void register(RegisterCommandsEvent e){e.getDispatcher().register(Commands.literal("campaign")
        .then(FilmMode.commands())
        .then(Commands.literal("air").requires(s->s.hasPermission(2)).executes(c->AirDisplay.open(c.getSource()))
            .then(Commands.literal("status").executes(c->air(c.getSource(),"status")))
            .then(Commands.literal("active").executes(c->air(c.getSource(),"active")))
            .then(Commands.literal("rest").executes(c->air(c.getSource(),"rest")))
            .then(Commands.literal("toggle").executes(c->air(c.getSource(),"toggle"))))
        .then(Commands.literal("map").executes(c->{var p=c.getSource().getPlayerOrException();var l=c.getSource().getServer().overworld();var d=CampaignSavedData.get(l);
            if(!d.enabled||!d.initialized){c.getSource().sendFailure(Component.literal("战役未启用：OP 执行 /campaign enable"));return 0;}
            if(p.level().dimension()!=net.minecraft.world.level.Level.OVERWORLD){c.getSource().sendFailure(Component.literal("战役地图只在主世界"));return 0;}
            CampaignIntel.send(l,d,p,true);return 1;}))
        .then(Commands.literal("enable").requires(s->s.hasPermission(2)).executes(c->enable(c.getSource(),true)))
        .then(Commands.literal("disable").requires(s->s.hasPermission(2)).executes(c->enable(c.getSource(),false)))
        .then(Commands.literal("reconcile").requires(s->s.hasPermission(2)).then(Commands.argument("id",LongArgumentType.longArg()).executes(c->{var s=c.getSource();var l=s.getServer().overworld();var d=CampaignSavedData.get(l);var u=CampaignRuntime.unit(l,LongArgumentType.getLong(c,"id"));if(u==null){s.sendFailure(Component.literal("无此战役单位"));return 0;}String why=CampaignBodies.reconcile(l,d,u);if(!why.isEmpty()){s.sendFailure(Component.literal("未能转为虚拟："+why));return 0;}s.sendSuccess(()->Component.literal(u.contact+" 已转为虚拟 generation="+u.generation),true);return 1;})))
        .then(Commands.literal("test").requires(s->s.hasPermission(2))
            .then(TrenchTest.node())
            .then(Commands.literal("pac").executes(c->CampaignPacTest.start(c.getSource())))
            .then(Commands.literal("air").executes(c->CampaignPacTest.air(c.getSource())))
            .then(Commands.literal("off").executes(c->CampaignPacTest.stop(c.getSource()))))
        .then(Commands.literal("debug").requires(s->s.hasPermission(2)).executes(c->CampaignDebug.report(c.getSource())))
        .then(Commands.literal("understory").requires(s->s.hasPermission(2))
            .executes(c->com.yourname.radaraddon.worldgen.continent.WonderLightRepair.start(c.getSource())))
        .then(Commands.literal("estuary").requires(s->s.hasPermission(2))
            .then(Commands.literal("preview").executes(c->CampaignEstuary.plan(c.getSource(),null)))
            .then(Commands.literal("open").then(Commands.argument("code",StringArgumentType.word())
                .executes(c->CampaignEstuary.plan(c.getSource(),StringArgumentType.getString(c,"code"))))))
        .then(CampaignVillageCommands.node()) // 节点建筑群位置与施工进度（10-31），仅 OP
        .then(CampaignRoadCommands.node()) // 控制区路网（RD-1）：status / plan / build / preview / undo / png，仅 OP
        .then(CampaignCities.node()) // CITY-3 城镇：status / undo，仅 OP
        .then(CampaignRailLines.node()) // RAIL-2 城际铁路：status / undo，仅 OP
        .then(CampaignSiegeCommands.node()) // PL-016 攻城测试：test / status / take / end，仅 OP
        .then(Commands.literal("raid").executes(c->{c.getSource().sendSuccess(()->Component.literal(CampaignRaids.playerView(c.getSource().getServer())),false);return 1;}))
        .then(Commands.literal("status").requires(s->s.hasPermission(2)).executes(c->status(c.getSource())))
        .then(Commands.literal("pause").requires(s->s.hasPermission(2)).executes(c->pause(c.getSource(),true)))
        .then(Commands.literal("resume").requires(s->s.hasPermission(2)).executes(c->pause(c.getSource(),false)))
        // 据点（用户 10-20）：/campaign capture 查看据点。测试用 start/fast/next 已在 10-25 清理中删除。
        .then(Commands.literal("capture").executes(c->{var d=CampaignSavedData.get(c.getSource().getServer().overworld());String text=CampaignFront.status(c.getSource().getServer().overworld(),d);c.getSource().sendSuccess(()->Component.literal(text),false);return 1;})
            // expand <据点> [格] = 占领后让敌方控制区往别处扩张、原节点换址重建。
            .then(Commands.literal("expand").requires(s->s.hasPermission(2)).then(Commands.argument("site",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                .executes(c->expand(c.getSource(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"site"),2000))
                .then(Commands.argument("blocks",com.mojang.brigadier.arguments.IntegerArgumentType.integer(200,20000))
                    .executes(c->expand(c.getSource(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"site"),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"blocks")))))))
        .then(Commands.literal("config").requires(s->s.hasPermission(2)).executes(c->{var d=CampaignSavedData.get(c.getSource().getServer().overworld());c.getSource().sendSuccess(()->Component.literal(d.config.values.toString()),false);return 1;})
            .then(Commands.argument("key",StringArgumentType.word()).suggests((c,b)->{CampaignConfig.DEFAULTS.keySet().forEach(b::suggest);return b.buildFuture();})
                .then(Commands.argument("value",DoubleArgumentType.doubleArg(0,72000)).executes(c->{var d=CampaignSavedData.get(c.getSource().getServer().overworld());String key=StringArgumentType.getString(c,"key");double value=DoubleArgumentType.getDouble(c,"value");
                    if(!CampaignConfig.DEFAULTS.containsKey(key)){c.getSource().sendFailure(Component.literal("未知配置项 "+key));return 0;}
                    boolean ok=d.config.set(key,value);if(ok){d.setDirty();c.getSource().sendSuccess(()->Component.literal(key+" = "+value),true);}
                    else c.getSource().sendFailure(Component.literal(key+" 不接受 "+value+"：间隔类至少 1 秒（lost_contact 至少 5）、计数为整数、materialize 必须小于 virtualize（先调大 virtualize）、patrol_min ≤ patrol_max"));return ok?1:0;})))));}
    private static int air(CommandSourceStack s,String action){
        var l=s.getServer().overworld();var d=CampaignSavedData.get(l);
        if(d.foreign!=null){s.sendFailure(Component.literal("无法读取此版本的战役存档"));return 0;}
        var cycle=d.air.cycle;
        if(d.venue!=null && !"status".equals(action)){s.sendFailure(Component.literal("纯净大陆运行中，请先关闭场地开关"));return 0;}
        if(!"status".equals(action))d.air.setDuty(l,d,"toggle".equals(action)?!cycle.active():"active".equals(action));
        s.sendSuccess(()->Component.literal(cycle.status(d.clock,d.config)),!"status".equals(action));return 1;
    }
    private static int enable(CommandSourceStack s,boolean on){var l=s.getServer().overworld();var d=CampaignSavedData.get(l);
        if(d.venue!=null){s.sendFailure(Component.literal("纯净大陆运行中，请先关闭场地开关"));return 0;}
        if(on&&d.foreign!=null){s.sendFailure(Component.literal("战役存档版本未知，保持停用且原样保留"));return 0;}
        if(on&&d.initialized&&d.regions.size()!=d.zoneCount()){s.sendFailure(Component.literal("战役区域数据损坏，保持停用"));return 0;}
        if(!on){
            // Live enemy hulls go back to the virtual layer instead of hanging frozen in the sky; what cannot be removed now stays held.
            for(CampaignUnit u:d.units.values())if(u.alive()&&u.kind.mobile()&&u.live())CampaignBodies.reconcile(l,d,u);
            CampaignBodies.holdAll(l,d,true);for(CampaignUnit u:d.units.values())if(u.kind==CampaignKind.RADAR)com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,net.minecraft.core.BlockPos.containing(u.pos));
            d.enabled=on;d.setDirty();for(var p:l.getServer().getPlayerList().getPlayers())CampaignNetwork.send(p,CampaignSnapshotPacket.cleared());
            s.sendSuccess(()->Component.literal("战役已停用：敌方载具已收回，节点方块不再受保护，可以拆除。"),true);return status(s);}
        d.enabled=on;d.setDirty();guide(s,d);return status(s);}
    /** 启用后的上手说明：最近战区的方向与距离、创造模式豁免、排查命令。 */
    private static void guide(CommandSourceStack s,CampaignSavedData d){
        var p=s.getPlayer();String where="";
        if(p!=null&&d.layout==CampaignSingleZone.LAYOUT_SINGLE&&!d.regions.isEmpty()){double[] g=d.zoneQuad.length>=3?new double[]{d.zoneQuad[1],d.zoneQuad[2]}:CampaignSingleZone.centroid(d.regions.get(0).x,d.regions.get(0).z);where="战区（单个大区）中心 ("+(int)g[0]+", "+(int)g[1]+")，距你约 "+(int)(Math.hypot(g[0]-p.getX(),g[1]-p.getZ())/1000)+" km。";}
        else if(p!=null&&!d.initialized)where="新战役只有一个大战区（约 590 km²），在世界原点某个象限方向，最近处离原点 5 km，开始后 /campaign debug 看位置。";
        else if(p!=null){double best=Double.MAX_VALUE;int zone=-1;for(int f=0;f<4;f++){double cx=(f%2==0?-1:1)*10000,cz=(f<2?-1:1)*10000,dist=Math.hypot(cx-p.getX(),cz-p.getZ());if(dist<best){best=dist;zone=f;}}
            double cx=(zone%2==0?-1:1)*10000,cz=(zone<2?-1:1)*10000;where="最近战区 #"+zone+" 中心 ("+(int)cx+", "+(int)cz+")，距你约 "+(int)(best/1000)+" km。";}
        final String msg="§b[战役] 已启用。"+where+(d.layout==CampaignSingleZone.LAYOUT_SINGLE||!d.initialized?"":"四个战区中心在 (±10000, ±10000)，节点在战区中心 1.8–4 km；")+"靠近节点 1 km 内才布置方块。"
            +"导弹只锁 VS 载具（坐进船/飞机）；创造模式默认不交战（测试：/campaign config engage_creative 1）。/campaign map 看地图，/campaign debug 排查。详见 docs/campaign-quickstart.md";
        s.sendSuccess(()->Component.literal(msg),false);
    }
    private static int pause(CommandSourceStack s,boolean pause){var d=CampaignSavedData.get(s.getServer().overworld());
        if(d.venue!=null){s.sendFailure(Component.literal("纯净大陆运行中，请先关闭场地开关"));return 0;}
        d.paused=pause;d.setDirty();return status(s);}
    private static int expand(CommandSourceStack s,int site,int blocks){var l=s.getServer().overworld();String text=CampaignFront.expand(l,CampaignSavedData.get(l),site,blocks);s.sendSuccess(()->Component.literal(text),true);return 1;}
    private static int status(CommandSourceStack s){var d=CampaignSavedData.get(s.getServer().overworld());s.sendSuccess(()->Component.literal("战役 "+(!d.enabled?"停用":d.paused?"暂停":"运行")+" clock="+d.clock+" nodes="+d.nodes.size()+" units="+d.units.values().stream().filter(CampaignUnit::alive).count()+" live="+d.units.values().stream().filter(CampaignUnit::live).count()+"/"+(int)d.config.get("live_limit")+" 排队="+d.units.values().stream().filter(u->u.alive()&&u.kind.mobile()&&!u.live()&&u.hostile!=null&&CampaignRuntime.near(s.getServer().overworld(),u.pos)<=d.config.get("materialize")).count()+" 待处理="+d.unread.size()),false);
        for(CampaignNode n:d.nodes.values())s.sendSuccess(()->Component.literal("节点 "+n.id+" 预备队="+n.reserve+" 增援="+n.dispatched+"/"+n.reinforcementBudget+" 在途="+n.inTransit+" "+n.diagnostic),false);return 1;}
}
