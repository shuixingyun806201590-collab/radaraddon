package com.yourname.radaraddon.eventplatform;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;

final class EventConsole {
    private EventConsole() {}

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name) {
        return Commands.literal(name).requires(s->s.hasPermission(2));
    }

    static void register(RegisterCommandsEvent e) {
        var command=Commands.literal("event").executes(ctx->{
            var p=ctx.getSource().getPlayerOrException();
            EventPlatform.panel(p,p.hasPermissions(2) && !EventPlatform.playmode(p) ? "ops" :
                    EventPlatform.active(p.server) && EventPlatform.team(p).isEmpty() ? "teams" : "player");
            return 1;
        });
        for (String name:new String[]{"op","player","teams"}) {
            command.then((name.equals("op") ? admin(name) : Commands.literal(name)).executes(ctx->{
                EventPlatform.panel(ctx.getSource().getPlayerOrException(),name.equals("op") ? "ops" : name);
                return 1;
            }));
        }
        for (String name:new String[]{"start","stop","leave","redeploy"}) {
            command.then((name.equals("start") || name.equals("stop") ? admin(name) : Commands.literal(name)).executes(ctx->{
                EventPlatform.action(ctx.getSource().getPlayerOrException(),name,new CompoundTag());
                return 1;
            }));
        }
        var mode=admin("playmode");
        for (String value:new String[]{"on","off"}) mode.then(Commands.literal(value).executes(ctx->{
            var p=ctx.getSource().getPlayerOrException();
            if (value.equals("on")!=EventPlatform.playmode(p)) EventMatch.playmode(p);
            return 1;
        }));
        command.then(mode);
        var continent=Commands.literal("continent");
        for (String value:new String[]{"on","off"}) continent.then(Commands.literal(value).executes(ctx->{
            String error=venue(ctx.getSource().getServer(),value.equals("on"));
            if (error.isEmpty()) return 1;
            ctx.getSource().sendFailure(Component.literal(error));
            return 0;
        }));
        command.then(admin("venue").then(continent));
        command.then(admin("sam").then(Commands.literal("remove")
                .then(Commands.argument("id",StringArgumentType.word()).executes(ctx->{
                    if (com.yourname.radaraddon.eventplatform.air.EventAir.remove(ctx.getSource().getServer(),
                            StringArgumentType.getString(ctx,"id"))) return 1;
                    ctx.getSource().sendFailure(Component.literal("未找到该节点"));
                    return 0;
                }))));
        command.then(admin("bc").then(Commands.argument("message",StringArgumentType.greedyString()).executes(ctx->{
            var t=parseBroadcast(StringArgumentType.getString(ctx,"message"));
            if (t==null) {
                ctx.getSource().sendFailure(Component.literal("用法 /event bc [all|red|blue|spec] [info|warn|alert] 消息"));
                return 0;
            }
            broadcast(ctx.getSource().getServer(),t);
            return 1;
        })));
        e.getDispatcher().register(command);
    }

    static CompoundTag parseBroadcast(String input) {
        String[] fields=input.strip().split("\\s+",3);
        if (fields.length==3 && (EventRules.side(fields[0]) || fields[0].equals("all") || fields[0].equals("spec")))
            return banner(fields[0],fields[1],fields[2],6);
        return banner("all","warn",input.strip(),6);
    }

    static CompoundTag banner(String scope,String level,String text,int seconds) {
        if (!EventRules.broadcast(scope,level,seconds,text)) return null;
        var tag=new CompoundTag();
        tag.putString("audience",scope);
        tag.putString("level",level);
        tag.putString("text",text);
        tag.putInt("seconds",seconds);
        return tag;
    }

    static void broadcast(MinecraftServer server,CompoundTag packet) {
        if (packet==null) return;
        String audience=packet.getString("audience");
        for (var target:server.getPlayerList().getPlayers()) {
            if (!EventRules.accepts(audience,EventPlatform.team(target))) continue;
            EventPlatform.send(target,"banner",packet);
            target.sendSystemMessage(Component.literal("【战术广播】"+packet.getString("text"))
                    .withStyle(switch(packet.getString("level")) {
                        case "info" -> net.minecraft.ChatFormatting.AQUA;
                        case "alert" -> net.minecraft.ChatFormatting.RED;
                        default -> net.minecraft.ChatFormatting.GOLD;
                    }));
        }
    }

    static String venue(MinecraftServer server,boolean on) {
        var data=EventPlatform.data(server);
        if (data.continent==on) return "";
        var error=EventVenue.apply(server,on);
        if (!error.isEmpty()) return error;
        data.continent=on;
        data.setDirty();
        EventPlatform.sync(server);
        return "";
    }

    static void action(ServerPlayer p,String op,CompoundTag t) {
        var server=p.server;
        var d=EventPlatform.data(server);
        switch (op) {
            case "start" -> { EventMatch.start(p); return; }
            case "stop" -> { EventMatch.finish(p); return; }
            case "venue" -> {
                String error=venue(server,t.getBoolean("on"));
                if (!error.isEmpty()) EventPlatform.notice(p,error);
                EventPlatform.refresh(p);
                return;
            }
            case "playmode" -> { EventMatch.playmode(p); return; }
            case "kit_set" -> EventKit.configure(p,d,t);
            case "preset","bc" -> {
                var b=banner(t.getString("audience"),t.getString("level"),t.getString("text").strip(),
                        t.contains("seconds") ? t.getInt("seconds") : 6);
                if (b==null) { EventPlatform.notice(p,"请检查广播目标、等级和正文长度"); return; }
                if (op.equals("bc")) { broadcast(server,b); return; }
                int slot=t.getInt("id");
                if (!t.contains("id",3) || slot<0 || slot>=d.presets.size()) return;
                d.presets.set(slot,b);
            }
            case "base" -> {
                var b=EventPlatform.base(server,t.getString("team"));
                boolean zone=t.getString("kind").equals("center");
                if (b==null || !zone && !t.getString("kind").equals("spawn")) return;
                var point=p.blockPosition();
                if (com.yourname.radaraddon.activity.ActivityDim.is(p.level())) {
                    EventPlatform.notice(p,"请在独立活动维以外选择基地");
                    return;
                }
                if (p.serverLevel().isOutsideBuildHeight(point) || !p.serverLevel().getWorldBorder().isWithinBounds(point)) return;
                String dim=p.serverLevel().dimension().location().toString();
                if (!dim.equals(b.dim)) {
                    b.dim=dim;
                    b.spawn=b.center=point;
                    b.hasCenter=b.hasSpawn=true;
                }
                if (zone) { b.center=point; b.hasCenter=true; }
                else { b.spawn=point; b.hasSpawn=true; }
                if (t.contains("radius",3)) b.radius=Math.min(512,Math.max(4,t.getInt("radius")));
            }
            case "settings" -> {
                if (d.active && t.contains("isolate") && d.isolate!=t.getBoolean("isolate")) {
                    EventPlatform.notice(p,"请在收场后切换背包隔离");
                    EventPlatform.refresh(p);
                    return;
                }
                if (t.contains("maxspeed",3)) d.maxSpeed=Math.max(0,Math.min(1000,t.getInt("maxspeed")));
                if (t.contains("limit",3)) d.limit=Math.max(1,Math.min(256,t.getInt("limit")));
                if (t.contains("refill",3)) d.refill=Math.max(1,Math.min(600,t.getInt("refill")));
                if (t.contains("balance",1)) d.balance=t.getBoolean("balance");
                if (t.contains("isolate",1)) d.isolate=t.getBoolean("isolate");
                if (t.contains("submissions",1)) d.submissions=t.getBoolean("submissions");
            }
            default -> { return; }
        }
        d.setDirty();
        EventPlatform.refresh(p);
        if (op.equals("settings") || op.equals("base")) EventPlatform.sync(server);
    }
}
