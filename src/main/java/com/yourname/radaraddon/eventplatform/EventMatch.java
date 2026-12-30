package com.yourname.radaraddon.eventplatform;

import com.yourname.radaraddon.arena.ArenaInventoryGuard;
import com.yourname.radaraddon.arena.ArenaRoom;
import com.yourname.radaraddon.eventplatform.air.EventAir;
import com.yourname.radaraddon.eventveh.EventFleet;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

final class EventMatch {
    private EventMatch() {}

    static void start(ServerPlayer host) {
        var server=host.server;
        var d=EventPlatform.data(server);
        if (d.active) return;
        if (!d.red.ready(server) || !d.blue.ready(server)) {
            EventPlatform.notice(host,"请先设定双方出生点和召唤区");
            return;
        }
        if (d.red.dim.equals(d.blue.dim) && d.red.center.equals(d.blue.center)) {
            EventPlatform.notice(host,"双方基地不能使用同一个中心点");
            return;
        }
        if (com.yourname.radaraddon.eventveh.EventVehOps.pendingOperation()) {
            EventPlatform.notice(host,"请等待原载具库处理完毕");
            return;
        }
        if (ArenaRoom.get().isBusyState()) {
            EventPlatform.notice(host,"请先结束其他竞技活动，再导入参赛背包");
            return;
        }
        do { d.round++; } while (server.getScoreboard().getPlayerTeam(EventRoster.key(d.round,"red"))!=null
                || server.getScoreboard().getPlayerTeam(EventRoster.key(d.round,"blue"))!=null);
        d.rscore=d.bscore=0;
        d.active=true;
        d.setDirty();
        for (var p:server.getPlayerList().getPlayers()) if (!p.hasPermissions(2)) EventRoster.enter(p,d);
        EventAir.tick(server);
        EventPlatform.sync(server);
        EventConsole.broadcast(server,EventConsole.banner("all","warn","正式比赛开始！",6));
    }

    static void finish(ServerPlayer host) {
        var server=host.server;
        var d=EventPlatform.data(server);
        if (!d.active) return;
        d.active=false;
        d.setDirty();
        EventAir.finish(server);
        if (d.continent) EventConsole.venue(server,false);
        for (var p:server.getPlayerList().getPlayers()) {
            if (d.members.containsKey(p.getUUID())) EventRoster.restore(p,d);
            EventPlatform.send(p,"reset",new CompoundTag());
        }
        EventFleet.finish(server);
        EventRoster.clearTeams(server,d.round);
        EventPlatform.clear();
        EventPlatform.sync(server);
        EventConsole.broadcast(server,EventConsole.banner("all","warn",
                "比赛结束  红方 "+d.rscore+"  :  "+d.bscore+" 蓝方",8));
    }

    static void playmode(ServerPlayer p) {
        var d=EventPlatform.data(p.server);
        if (!d.active || !p.isAlive()) { EventPlatform.notice(p,"请在开赛后进入体验模式"); return; }
        var m=d.member(p.getUUID());
        if (m==null) {
            if (!EventRoster.enter(p,d)) { EventPlatform.notice(p,"请先退出其他竞技活动"); return; }
        } else {
            withdraw(p,d,m);
            EventRoster.restore(p,d);
            EventPlatform.send(p,"reset",new CompoundTag());
        }
        EventPlatform.sync(p.server);
    }

    private static void withdraw(ServerPlayer p,EventPlatformSavedData d,EventMember m) {
        if (!m.team.isEmpty()) credit(p.server,d,m,false);
        EventRoster.detach(p);
        EventFleet.remove(p.server,p.getUUID());
        m.resetHit();
        EventPlatform.progress(p,"redeploy",0);
        EventPlatform.service(p,0);
        d.setDirty();
    }

    static void leave(ServerPlayer p) {
        var d=EventPlatform.data(p.server);
        var m=d.member(p.getUUID());
        if (m==null || !p.isAlive() || m.team.isEmpty()) return;
        withdraw(p,d,m);
        if (!d.isolate) EventKit.purge(p);
        EventRoster.observer(p,m);
        EventPlatform.sync(p.server);
    }

    static void join(ServerPlayer p,String team) {
        var d=EventPlatform.data(p.server);
        if (!EventRules.side(team) || !d.active || !p.isAlive()) return;
        var m=d.member(p.getUUID());
        if (m==null) { EventPlatform.notice(p,"请先进入玩家体验模式"); return; }
        if (m.team.equals(team)) return;
        var base=EventPlatform.base(p.server,team);
        if (!base.ready(p.server)) { EventPlatform.notice(p,"本方基地暂不可用"); return; }
        int own=0,other=0;
        for (var player:p.server.getPlayerList().getPlayers()) {
            if (player==p || player.hasDisconnected()) continue;
            var side=EventPlatform.team(player);
            if (team.equals(side)) own++;
            else if (!side.isEmpty()) other++;
        }
        if (EventRules.full(own,other,d.limit,d.balance)) {
            EventPlatform.notice(p,own>=d.limit ? "该阵营已满" : "已开启人数均衡，请加入人数较少的一方");
            return;
        }
        if (!m.team.isEmpty()) withdraw(p,d,m);
        if (d.isolate) {
            ArenaInventoryGuard.clearAll(p);
            com.yourname.radaraddon.activity.ActivityInvStash.resetExtras(p,null);
        } else EventKit.purge(p);
        m.team=team;
        m.waitingRespawn=false;
        EventRoster.attachTeam(p,m);
        EventRoster.spawn(p,base);
        d.setDirty();
        EventPlatform.sync(p.server);
    }

    static boolean deploying(ServerPlayer p) {
        var m=EventPlatform.data(p.server).member(p.getUUID());
        return m!=null && m.countdown>0;
    }

    static void redeploy(ServerPlayer p) {
        var m=EventPlatform.data(p.server).member(p.getUUID());
        if (m==null || m.team.isEmpty() || !p.isAlive() || m.waitingRespawn) return;
        m.countdown=m.countdown==0 ? 1 : 0;
        m.requestedAt=m.countdown==0 ? -1 : p.server.overworld().getGameTime();
        EventPlatform.progress(p,"redeploy",m.countdown);
    }

    static void tick(ServerPlayer p,EventPlatformSavedData d) {
        var m=d.member(p.getUUID());
        if (m==null || !p.isAlive()) return;
        if (m.team.isEmpty()) {
            if (!p.isSpectator()) p.setGameMode(GameType.SPECTATOR);
            return;
        }
        if (m.countdown==0) return;
        if (m.countdown<EventRules.DEPLOY_TICKS) {
            if (++m.countdown%5==0) EventPlatform.progress(p,"redeploy",m.countdown);
            return;
        }
        if (p.server.overworld().getGameTime()-m.requestedAt<EventRules.DEPLOY_TICKS) return;
        var b=EventPlatform.base(p.server,m.team);
        if (!b.ready(p.server)) {
            m.countdown=0;
            EventPlatform.progress(p,"redeploy",0);
            EventPlatform.notice(p,"基地不可用，已取消重部署");
            return;
        }
        withdraw(p,d,m);
        EventRoster.spawn(p,b);
        EventPlatform.updateZone(p);
    }

    static void hit(MinecraftServer srv,UUID target,UUID attacker,String cause) {
        if (target==null || attacker==null || target.equals(attacker)) return;
        var d=EventPlatform.data(srv);
        var victim=d.member(target);
        var shooter=d.member(attacker);
        if (victim==null || shooter==null || victim.waitingRespawn || !victim.participating(d.round)
                || !shooter.participating(d.round) || shooter.team.equals(victim.team)) return;
        victim.attacker=attacker;
        victim.damagedAt=srv.overworld().getGameTime();
        victim.cause=cause;
        d.setDirty();
    }

    static void death(ServerPlayer p) {
        var d=EventPlatform.data(p.server);
        var m=d.member(p.getUUID());
        if (m==null || m.team.isEmpty() || m.waitingRespawn) return;
        m.waitingRespawn=true;
        credit(p.server,d,m,true);
        EventPlatform.progress(p,"redeploy",0);
        EventPlatform.service(p,0);
        d.setDirty();
    }

    private static void credit(MinecraftServer srv,EventPlatformSavedData d,EventMember victim,boolean death) {
        var shooter=victim.attacker==null ? null : d.member(victim.attacker);
        boolean awarded=shooter!=null && shooter.participating(d.round) && !shooter.team.equals(victim.team)
                && EventRules.credit(srv.overworld().getGameTime(),victim.damagedAt,victim.requestedAt,victim.countdown);
        if (death || awarded) victim.deaths++;
        if (awarded) {
            shooter.kills++;
            if (shooter.team.equals("red")) d.rscore++; else d.bscore++;
            var msg=new CompoundTag();
            msg.putString("text",shooter.name+"  ["+victim.cause+"]  "+victim.name);
            msg.putString("team",shooter.team);
            for (var player:srv.getPlayerList().getPlayers()) EventPlatform.send(player,"kill",msg);
        }
        victim.resetHit();
        if (death || awarded) EventPlatform.sync(srv);
    }
}
