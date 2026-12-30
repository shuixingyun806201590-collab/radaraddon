package com.yourname.radaraddon.campaign;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;

/** Operator-only single-node fixture. Removes only campaign-owned combatants/blocks; cities and player builds are untouched. */
public final class CampaignPacTest {
    private CampaignPacTest() {}
    public static boolean active(CampaignSavedData d) { return d.pacTestNode >= 0; }
    public static CampaignNode nearest(CampaignSavedData d, Vec3 pos) {
        CampaignNode pac=d.nodes.values().stream().filter(n->CampaignPacCycle.manages(n))
            .min(Comparator.comparingDouble(n->flat(n.pos,pos))).orElse(null);
        return pac!=null?pac:d.nodes.values().stream().filter(n->!n.depot())
            .min(Comparator.comparingDouble(n->flat(n.pos,pos))).orElse(null);
    }
    private static double flat(Vec3 a,Vec3 b) { double x=a.x-b.x,z=a.z-b.z;return x*x+z*z; }
    public static int start(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player=source.getPlayerOrException();ServerLevel l=source.getServer().overworld();
        if(player.serverLevel()!=l){source.sendFailure(Component.literal("请在主世界执行此测试指令"));return 0;}
        CampaignSavedData d=CampaignSavedData.get(l);
        if(d.foreign!=null){source.sendFailure(Component.literal("战役存档版本未知，未修改"));return 0;}
        if(d.venue!=null){source.sendFailure(Component.literal("纯净大陆运行中，请先关闭场地开关"));return 0;}
        CampaignRuntime.preparePacTest(l,d);
        CampaignNode keep=nearest(d,CampaignIntel.playerPos(player));
        if(keep==null){source.sendFailure(Component.literal("暂未找到安全节点位置，请稍后再试 /campaign test pac"));return 0;}
        if(!active(d))d.pacTestCreative=d.config.get("engage_creative");
        d.pacTestAir=false;d.pacTestNode=keep.id;d.pacTestReset=true;d.enabled=true;d.paused=false;d.config.set("engage_creative",1);
        // Close ongoing challenges without victory rewards; keep already captured territory except the explicitly revived test node.
        for(CampaignSite site:new ArrayList<>(d.sites))if(site.state!=CampaignSite.CAPTURED||site.node==keep.id)
            CampaignFront.closeForPacTest(l,d,site);
        CampaignFront.updateHoles(d);
        for(CampaignNode n:d.nodes.values()){n.disabled=true;n.invulnUntil=0;}
        for(CampaignUnit u:d.units.values()){
            u.hp=0;u.destroyed=true;u.retired=true;u.pending=new net.minecraft.nbt.CompoundTag();u.hostile=null;u.radiating=false;
            if(u.kind==CampaignKind.RADAR||u.kind==CampaignKind.TOR)
                com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,net.minecraft.core.BlockPos.containing(u.pos));
        }
        CampaignCombat.cancelEnemyShots(l,d);
        d.setDirty();
        source.sendSuccess(()->Component.literal("§e正在清理其他战役节点并重置最近防空节点 #"+keep.id+"（"+(int)keep.pos.x+", "+(int)keep.pos.z+"）。清理按批执行；就绪后通知。创造模式也会被攻击。"),true);
        return 1;
    }
    /** Pending cleanup survives a restart. At most two owned hulls/components are removed per second. */
    public static boolean prepare(ServerLevel l,CampaignSavedData d) {
        if(!active(d)||!d.pacTestReset)return false;
        if(d.clock%20!=0)return true;
        CampaignNode keep=d.nodes.get(d.pacTestNode);
        if(keep==null){d.pacTestNode=-1;d.pacTestAir=false;d.pacTestReset=false;d.config.set("engage_creative",d.pacTestCreative);d.setDirty();return false;}
        int budget=2;boolean waiting=false;
        for(CampaignUnit u:new ArrayList<>(d.units.values())){
            CampaignNode n=d.nodes.get(u.node);boolean blocks=n!=null&&n.blocks.containsValue(u.id);
            if(u.shipId<=0&&!blocks)continue;
            waiting=true;if(budget--<=0)continue;
            if(u.shipId>0){CampaignBodies.release(l,u.shipId);CampaignFront.vanish(l,d,u);}
            CampaignBases.destroy(l,d,u);
        }
        waiting|=CampaignFront.clearPacTestPallets(l,d);
        if(waiting){d.setDirty();return true;}
        // All owned structures have been retired before their node records are removed.
        d.nodes.entrySet().removeIf(e->e.getKey()!=keep.id&&!d.sites.stream().anyMatch(site->site.state==CampaignSite.CAPTURED&&site.node==e.getKey()));
        CampaignRuntime.reset(l,d,keep,keep.zone,keep.pos,"PAC");
        keep.heavyLockUntil=0;keep.battleStart=-1;keep.inTransit=null;keep.cooldownUntil=0;keep.pacEmptyAt=-1;keep.pacRepairAt=-1;
        d.pacTestReset=false;d.setDirty();
        for(var p:l.players())p.sendSystemMessage(Component.literal("§a单节点测试就绪：防空节点 #"+keep.id+"，坐标 "+(int)keep.pos.x+", "+(int)keep.pos.z+"；两型防空弹库存4+16，防空车与高炮保留。默认不派飞机，/campaign test air 加入机场拦截，/campaign test off 恢复正常战役。"));
        return false;
    }
    /** Opt in without repairing the destroyed node or re-running the destructive setup. */
    public static int air(CommandSourceStack source) {
        var d=CampaignSavedData.get(source.getServer().overworld());
        if(!active(d)||d.pacTestReset){
            source.sendFailure(Component.literal("仅适用于已经就绪的单节点测试。正常战役自动启用机场。"));return 0;
        }
        d.pacTestAir=true;d.setDirty();
        source.sendSuccess(()->Component.literal("单节点已接入机场，保留当前受损与弹药状态。需驾驶飞行载具进入红区。/campaign air 查看调度。"),true);
        return 1;
    }
    public static int stop(CommandSourceStack source) {
        CampaignSavedData d=CampaignSavedData.get(source.getServer().overworld());
        if(d.pacTestReset){source.sendFailure(Component.literal("清理尚未完成，请等就绪通知后结束测试"));return 0;}
        if(active(d)){d.pacTestAir=false;d.pacTestNode=-1;d.config.set("engage_creative",d.pacTestCreative);d.setDirty();}
        source.sendSuccess(()->Component.literal("单节点测试已结束：恢复战役自动生成及原创造模式交战设置；清理掉的敌军按正常规则重新生成。"),true);return 1;
    }
}
