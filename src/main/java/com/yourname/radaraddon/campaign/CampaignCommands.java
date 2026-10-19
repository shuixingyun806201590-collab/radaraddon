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
        .then(Commands.literal("map").executes(c->{var p=c.getSource().getPlayerOrException();var l=c.getSource().getServer().overworld();CampaignIntel.send(l,CampaignSavedData.get(l),p,true);return 1;}))
        .then(Commands.literal("enable").requires(s->s.hasPermission(2)).executes(c->enable(c.getSource(),true)))
        .then(Commands.literal("disable").requires(s->s.hasPermission(2)).executes(c->enable(c.getSource(),false)))
        .then(Commands.literal("reconcile").requires(s->s.hasPermission(2)).then(Commands.argument("id",LongArgumentType.longArg()).executes(c->{var s=c.getSource();var l=s.getServer().overworld();var d=CampaignSavedData.get(l);var u=CampaignRuntime.unit(l,LongArgumentType.getLong(c,"id"));if(u==null){s.sendFailure(Component.literal("无此战役单位"));return 0;}String why=CampaignBodies.reconcile(l,d,u);if(!why.isEmpty()){s.sendFailure(Component.literal("未能转为虚拟："+why));return 0;}s.sendSuccess(()->Component.literal(u.contact+" 已转为虚拟 generation="+u.generation),true);return 1;})))
        .then(Commands.literal("debug").requires(s->s.hasPermission(2)).executes(c->CampaignDebug.report(c.getSource())))
        .then(Commands.literal("raid").executes(c->{c.getSource().sendSuccess(()->Component.literal(CampaignRaids.playerView(c.getSource().getServer())),false);return 1;}))
        .then(Commands.literal("status").requires(s->s.hasPermission(2)).executes(c->status(c.getSource())))
        .then(Commands.literal("inspect").requires(s->s.hasPermission(2)).executes(c->{for(var u:CampaignSavedData.get(c.getSource().getServer().overworld()).units.values())if(u.alive())c.getSource().sendSuccess(()->Component.literal(u.contact+" "+u.kind+" "+u.task+" "+u.representation+" ammo="+u.ammo),false);return 1;}).then(Commands.argument("id",LongArgumentType.longArg()).suggests((c,b)->{for(var u:CampaignSavedData.get(c.getSource().getServer().overworld()).units.values())if(u.alive())b.suggest(Long.toString(u.contact));return b.buildFuture();}).executes(c->{var s=c.getSource();var u=CampaignRuntime.unit(s.getServer().overworld(),LongArgumentType.getLong(c,"id"));if(u==null)return 0;s.sendSuccess(()->Component.literal(u.id+" "+u.kind+" "+u.task+" "+u.representation+" hp="+u.hp+" ammo="+u.ammo+" ship="+u.shipId+" lastSeen="+u.lastSeen+" fuel="+u.fuel+" decoys="+u.decoys+" "+u.diagnostic),false);return 1;})))
        .then(Commands.literal("pause").requires(s->s.hasPermission(2)).executes(c->pause(c.getSource(),true)))
        .then(Commands.literal("resume").requires(s->s.hasPermission(2)).executes(c->pause(c.getSource(),false)))
        .then(Commands.literal("config").requires(s->s.hasPermission(2)).executes(c->{var d=CampaignSavedData.get(c.getSource().getServer().overworld());c.getSource().sendSuccess(()->Component.literal(d.config.values.toString()),false);return 1;})
            .then(Commands.argument("key",StringArgumentType.word()).suggests((c,b)->{CampaignConfig.DEFAULTS.keySet().forEach(b::suggest);return b.buildFuture();})
                .then(Commands.argument("value",DoubleArgumentType.doubleArg(0,72000)).executes(c->{var d=CampaignSavedData.get(c.getSource().getServer().overworld());boolean ok=d.config.set(StringArgumentType.getString(c,"key"),DoubleArgumentType.getDouble(c,"value"));if(ok)d.setDirty();else c.getSource().sendFailure(Component.literal("配置范围或相互约束无效"));return ok?1:0;})))));}
    private static int enable(CommandSourceStack s,boolean on){var l=s.getServer().overworld();var d=CampaignSavedData.get(l);
        if(on&&d.foreign!=null){s.sendFailure(Component.literal("战役存档版本未知，保持停用且原样保留"));return 0;}
        if(on&&d.initialized&&d.regions.size()!=4){s.sendFailure(Component.literal("战役区域数据损坏，保持停用"));return 0;}
        if(!on){CampaignBodies.holdAll(l,d,true);for(CampaignUnit u:d.units.values())if(u.kind==CampaignKind.RADAR)com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,net.minecraft.core.BlockPos.containing(u.pos));}
        d.enabled=on;d.setDirty();return status(s);}
    private static int pause(CommandSourceStack s,boolean pause){var d=CampaignSavedData.get(s.getServer().overworld());d.paused=pause;d.setDirty();return status(s);}
    private static int status(CommandSourceStack s){var d=CampaignSavedData.get(s.getServer().overworld());s.sendSuccess(()->Component.literal("战役 "+(!d.enabled?"停用":d.paused?"暂停":"运行")+" clock="+d.clock+" nodes="+d.nodes.size()+" units="+d.units.values().stream().filter(CampaignUnit::alive).count()+" live="+d.units.values().stream().filter(CampaignUnit::live).count()+"/"+(int)d.config.get("live_limit")+" 排队="+d.units.values().stream().filter(u->u.alive()&&u.kind.mobile()&&!u.live()&&u.hostile!=null&&CampaignRuntime.near(s.getServer().overworld(),u.pos)<=d.config.get("materialize")).count()+" 待处理="+d.unread.size()),false);
        for(CampaignNode n:d.nodes.values())s.sendSuccess(()->Component.literal("节点 "+n.id+" 预备队="+n.reserve+" 增援="+n.dispatched+"/"+n.reinforcementBudget+" 在途="+n.inTransit+" "+n.diagnostic),false);return 1;}
}
