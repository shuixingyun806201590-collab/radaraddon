package com.yourname.radaraddon.eventplatform;

import com.yourname.radaraddon.eventplatform.air.EventAir;
import com.yourname.radaraddon.eventveh.EventFleet;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;

public final class EventPlatform {
    private static final Map<UUID,long[]> GATES=new HashMap<>();
    private static final Map<UUID,Boolean> INSIDE=new HashMap<>();
    private EventPlatform() {}

    public static long round(MinecraftServer server) { return data(server).round; }
    public static boolean continent(net.minecraft.server.level.ServerLevel level) {
        return level!=null && level==level.getServer().overworld() && data(level.getServer()).continent;
    }
    public static boolean enrolled(ServerPlayer player) {
        return data(player.server).member(player.getUUID())!=null;
    }
    public static void shortcut(ServerPlayer p) {
        if (p.hasPermissions(2) && !playmode(p)) panel(p,"ops");
        else if (active(p.server)) panel(p,team(p).isEmpty()?"teams":"player");
        else notice(p,"活动尚未开放");
    }


    public static EventPlatformSavedData data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(EventPlatformSavedData::load,
                EventPlatformSavedData::new,EventPlatformSavedData.KEY);
    }
    public static boolean active(MinecraftServer server) {
        return server!=null && server.overworld()!=null && data(server).active;
    }
    public static String team(MinecraftServer server,UUID player) {
        if (server==null || player==null) return "";
        var m=data(server).member(player);
        return m==null ? "" : m.team;
    }
    public static String team(ServerPlayer p) { return team(p.server,p.getUUID()); }
    public static boolean playmode(ServerPlayer p) {
        return p.hasPermissions(2) && data(p.server).member(p.getUUID())!=null;
    }
    public static EventBase base(MinecraftServer server,String team) {
        return "red".equals(team) ? data(server).red : "blue".equals(team) ? data(server).blue : null;
    }
    public static boolean atBase(ServerPlayer p) {
        var b=base(p.server,team(p));
        return b!=null && b.contains(p.serverLevel(),VsPhysics.viewerPosition(p));
    }
    public static boolean protectedHull(net.minecraft.server.level.ServerLevel level,long victim,long source,UUID attacker) {
        if (victim<=0 || !active(level.getServer()) || !VsPhysics.isLiveLevel(level)) return false;
        var server=level.getServer();
        String side=team(server,EventFleet.owner(server,victim));
        if (side.isEmpty()) return false;
        String origin=source<=0 ? "" : team(server,EventFleet.owner(server,source));
        if (!EventRules.allied(side,origin,team(server,attacker))) return false;
        var ship=VsPhysics.shipById(level,victim);
        return ship!=null && base(server,side).contains(level,VsPhysics.worldPos(ship));
    }
    public static boolean allowed(MinecraftServer server,ItemStack stack) {
        return stack!=null && !stack.isEmpty() && data(server).kit.containsKey(EventKit.id(stack));
    }
    public static List<ItemStack> supplies(MinecraftServer server) { return EventKit.stacks(data(server)); }
    public static void send(ServerPlayer p,String type,CompoundTag packet) { EventNetwork.send(p,type,packet); }
    public static void notice(ServerPlayer p,String text) {
        var t=new CompoundTag();
        t.putString("text",text);
        send(p,"message",t);
        p.sendSystemMessage(Component.literal(text));
    }
    public static void service(ServerPlayer p,int ticks) { progress(p,"service",ticks); }
    static void progress(ServerPlayer p,String type,int ticks) {
        var t=new CompoundTag();
        t.putInt("ticks",ticks);
        send(p,type,t);
    }

    private static CompoundTag common(MinecraftServer server) {
        var d=data(server);
        var t=d.settings();
        int red=0,blue=0;
        ListTag players=new ListTag();
        if (d.active) for (var p:server.getPlayerList().getPlayers()) {
            EventMember m=d.member(p.getUUID());
            if (m==null || p.hasDisconnected()) continue;
            if (m.team.equals("red")) red++;
            if (m.team.equals("blue")) blue++;
            if (players.size()<512) players.add(m.view());
        }
        t.put("players",players);
        t.putInt("red",red);
        t.putInt("blue",blue);
        return t;
    }
    private static CompoundTag personalize(ServerPlayer p,CompoundTag t) {
        if (!p.hasPermissions(2)) {
            if (!"red".equals(team(p))) t.remove("redbase");
            if (!"blue".equals(team(p))) t.remove("bluebase");
        }
        t.putBoolean("op",p.hasPermissions(2));
        t.putBoolean("playmode",playmode(p));
        t.putString("team",team(p));
        boolean inside=atBase(p);
        t.putBoolean("base",inside);
        if (t.getBoolean("active")) INSIDE.put(p.getUUID(),inside);
        return t;
    }
    public static void sync(MinecraftServer server) {
        var common=common(server);
        for (var p:server.getPlayerList().getPlayers()) {
            if (p instanceof FakePlayer || p.hasDisconnected()) continue;
            // Each queued packet owns its header. The roster is read-only until the next sync.
            CompoundTag state=new CompoundTag();
            for (String key:common.getAllKeys()) state.put(key,common.get(key));
            send(p,"state",personalize(p,state));
        }
    }
    static void updateZone(ServerPlayer p) {
        if (INSIDE.getOrDefault(p.getUUID(),false)!=atBase(p))
            send(p,"state",personalize(p,common(p.server)));
    }
    public static void refresh(ServerPlayer p) { panel(p,""); }
    static void panel(ServerPlayer p,String open) {
        if (open.equals("ops") && !p.hasPermissions(2)) return;
        if (!List.of("","teams","ops","player").contains(open)) return;
        var d=data(p.server);
        var t=personalize(p,common(p.server));
        t.putString("open",open);
        t.put("kit",d.items());
        if (p.hasPermissions(2)) {
            t.put("presets",d.presets.copy());
            EventAir.view(p,t);
        }
        EventFleet.view(p,t);
        send(p,"panel",t);
    }
    static void forget(UUID id) { GATES.remove(id); INSIDE.remove(id); }
    static void clear() { GATES.clear(); INSIDE.clear(); }

    private static boolean permit(ServerPlayer p,String op) {
        var gates=GATES.computeIfAbsent(p.getUUID(),id->new long[5]);
        int kind=switch(op) {
            case "panel" -> 1;
            case "fleet_check" -> 2;
            case "kit","fleet_preview" -> 3;
            case "bc" -> 4;
            default -> 0;
        };
        long now=p.server.overworld().getGameTime();
        if (now<gates[kind]) return false;
        gates[kind]=now+(kind==4 ? 10 : kind==3 ? 4 : kind==0 ? 1 : 2);
        return true;
    }

    static void action(ServerPlayer p,String op,CompoundTag input) {
        if (p instanceof FakePlayer || p.hasDisconnected() || p.server.getPlayerList().getPlayer(p.getUUID())!=p
                || !permit(p,op)) return;
        var d=data(p.server);
        if (op.equals("panel")) { panel(p,input.getString("open")); return; }
        if (op.startsWith("fleet_")) {
            if (!p.isAlive()) return;
            switch (op) {
                case "fleet_approve","fleet_edit","fleet_delete","fleet_reject" -> { if (!p.hasPermissions(2)) return; }
                case "fleet_capture" -> {
                    if (!p.hasPermissions(2) && (input.getBoolean("official") || !d.submissions)) return;
                }
                case "fleet_spawn","fleet_check" -> {
                    if (!atBase(p) || p.isSpectator() || EventMatch.deploying(p)) {
                        if (op.equals("fleet_spawn")) notice(p,"请在己方基地内确认部署");
                        return;
                    }
                }
                case "fleet_recall","fleet_preview","fleet_open" -> { }
                default -> { return; }
            }
            EventFleet.action(p,op,input);
            return;
        }
        switch (op) {
            case "join" -> EventMatch.join(p,input.getString("team"));
            case "leave" -> EventMatch.leave(p);
            case "redeploy" -> EventMatch.redeploy(p);
            case "kit" -> EventKit.issue(p,d,input.getString("id"));
            default -> {
                if (!p.hasPermissions(2)) { notice(p,"仅管理员可执行此操作"); return; }
                if (op.startsWith("air_")) EventAir.action(p,op,input);
                else EventConsole.action(p,op,input);
            }
        }
    }
}
