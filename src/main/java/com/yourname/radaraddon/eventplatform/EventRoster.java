package com.yourname.radaraddon.eventplatform;

import com.yourname.radaraddon.arena.ArenaInventoryGuard;
import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.activity.ActivityInvStash;
import com.yourname.radaraddon.activity.ActivityOps;
import com.yourname.radaraddon.activity.ActivityDim;
import com.yourname.radaraddon.eventveh.EventFleet;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.common.util.FakePlayer;

/** The return copy in player data survives a disconnect between world and player saves. */
final class EventRoster {
    private static final String BACKUP="radaraddon_event_return";
    private EventRoster() {}

    static String key(long round,String side) {
        return "ep"+Long.toString(round,36)+side.charAt(0);
    }

    private static CompoundTag persistent(ServerPlayer p) {
        var data=p.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG,10)) data.put(Player.PERSISTED_NBT_TAG,new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static void mark(ServerPlayer p,EventMember m) {
        var saved=m.original.copy();
        saved.putLong("round",m.round);
        persistent(p).put(BACKUP,saved);
    }

    private static CompoundTag snapshot(ServerPlayer p,boolean isolate) {
        p.closeContainer();
        var original=new CompoundTag();
        original.putInt("mode",p.gameMode.getGameModeForPlayer().getId());
        var old=p.getScoreboard().getPlayersTeam(p.getScoreboardName());
        if (old!=null) original.putString("team",old.getName());
        original.putString("dim",p.level().dimension().location().toString());
        original.putDouble("x",p.getX());
        original.putDouble("y",p.getY());
        original.putDouble("z",p.getZ());
        original.putFloat("yaw",p.getYRot());
        original.putFloat("pitch",p.getXRot());
        original.putFloat("health",p.getHealth());
        p.getFoodData().addAdditionalSaveData(original);
        if (isolate) {
            original.putInt("selected",p.getInventory().selected);
            original.put("bag",ArenaInventoryGuard.snapshot(p));
            ActivityInvStash.storeExtras(p,original);
        }
        return original;
    }

    static void detach(ServerPlayer p) {
        com.yourname.radaraddon.testflight.craft.CraftSessions.stop(p);
        p.setCamera(p);
        p.stopRiding();
        p.closeContainer();
        p.setDeltaMovement(0,0,0);
        p.fallDistance=0;
    }

    static void assign(Scoreboard board,String player,PlayerTeam team) {
        var old=board.getPlayersTeam(player);
        if (old==team) return;
        if (team!=null) board.addPlayerToTeam(player,team);
        else if (old!=null) board.removePlayerFromTeam(player,old);
    }

    static void attachTeam(ServerPlayer p,EventMember member) {
        var board=p.getScoreboard();
        if (!EventRules.side(member.team)) {
            assign(board,p.getScoreboardName(),null);
            return;
        }
        String name=key(member.round,member.team);
        PlayerTeam team=board.getPlayerTeam(name);
        if (team==null) {
            team=board.addPlayerTeam(name);
            team.setColor(member.team.equals("red") ? ChatFormatting.RED : ChatFormatting.AQUA);
            team.setSeeFriendlyInvisibles(false);
        }
        assign(board,p.getScoreboardName(),team);
    }

    static void observer(ServerPlayer p,EventMember m) {
        detach(p);
        m.team="";
        m.resetHit();
        attachTeam(p,m);
        p.setGameMode(GameType.SPECTATOR);
        if (m.original.contains("bag")) {
            ArenaInventoryGuard.clearAll(p);
            ActivityInvStash.resetExtras(p,null);
        }
    }

    static boolean enter(ServerPlayer p,EventPlatformSavedData d) {
        if (p instanceof FakePlayer || !p.isAlive() || ArenaOps.isBusy(p)) return false;
        if (d.member(p.getUUID())!=null) return true;
        if (d.members.containsKey(p.getUUID())) restore(p,d);
        if (d.members.containsKey(p.getUUID())) return false;
        if (ActivityDim.is(p.level()) || ActivityInvStash.holding(p)) {
            ActivityOps.leave(p);
            if (ActivityDim.is(p.level()) || ActivityInvStash.holding(p)) return false;
        }
        var m=new EventMember(p.getUUID(),d.round,p.getScoreboardName(),snapshot(p,d.isolate));
        d.members.put(m.id,m);
        mark(p,m);
        d.setDirty();
        observer(p,m);
        return true;
    }

    static boolean spawn(ServerPlayer p,EventBase base) {
        var level=base.level(p.server);
        if (level==null || ActivityDim.is(level) || !base.hasSpawn || !level.getWorldBorder().isWithinBounds(base.spawn)) return false;
        detach(p);
        p.setGameMode(GameType.SURVIVAL);
        var b=base.spawn;
        p.teleportTo(level,b.getX()+.5,b.getY(),b.getZ()+.5,p.getYRot(),0);
        p.setHealth(p.getMaxHealth());
        p.clearFire();
        p.getFoodData().setFoodLevel(20);
        return true;
    }

    // A disconnect releases a seat. Keep the returning player's side unless its hard cap was reached.
    static boolean fullOnReturn(EventPlatformSavedData d,EventMember member,Stream<UUID> online) {
        return EventRules.side(member.team) && online.filter(id->!member.id.equals(id))
                .map(d::member).filter(other->other!=null && member.team.equals(other.team))
                .limit(d.limit).count()>=d.limit;
    }

    static void login(ServerPlayer p,EventPlatformSavedData d) {
        if (p instanceof FakePlayer) return;
        var m=d.member(p.getUUID());
        if (m==null) {
            if (d.members.containsKey(p.getUUID()) || persistent(p).contains(BACKUP)) restore(p,d);
            if (d.active && !p.hasPermissions(2)) enter(p,d);
            return;
        }
        // The world may have saved the enrolment before the player's inventory was isolated.
        if (!persistent(p).contains(BACKUP)) {
            mark(p,m);
            if (m.original.contains("bag")) {
                ArenaInventoryGuard.clearAll(p);
                ActivityInvStash.resetExtras(p,null);
            }
        }
        m.name=p.getScoreboardName();
        if (fullOnReturn(d,m,p.server.getPlayerList().getPlayers().stream()
                .filter(other->!other.hasDisconnected()).map(ServerPlayer::getUUID))) {
            EventFleet.remove(p.server,m.id);
            if (!m.original.contains("bag")) EventKit.purge(p);
            observer(p,m);
            d.setDirty();
            EventPlatform.notice(p,"原阵营已满，已转为观察者，请重新选队");
            return;
        }
        attachTeam(p,m);
        if (m.team.isEmpty()) p.setGameMode(GameType.SPECTATOR);
        else if (p.isAlive() && p.isSpectator()) spawn(p,EventPlatform.base(p.server,m.team));
        d.setDirty();
    }

    static void restore(ServerPlayer p,EventPlatformSavedData d) {
        if (!p.isAlive() || p instanceof FakePlayer) return;
        var member=d.members.get(p.getUUID());
        var saved=persistent(p);
        if (member==null && !saved.contains(BACKUP,10)) return;
        CompoundTag tag=member!=null ? member.original : saved.getCompound(BACKUP);
        if (!tag.contains("mode") || !tag.contains("dim")) return;
        detach(p);
        var board=p.getScoreboard();
        var prior=tag.contains("team") ? board.getPlayerTeam(tag.getString("team")) : null;
        assign(board,p.getScoreboardName(),prior);
        p.setGameMode(GameType.byId(tag.getInt("mode")));
        for (var world : p.server.getAllLevels()) {
            if (!world.dimension().location().toString().equals(tag.getString("dim"))) continue;
            p.teleportTo(world,tag.getDouble("x"),tag.getDouble("y"),tag.getDouble("z"),tag.getFloat("yaw"),tag.getFloat("pitch"));
            break;
        }
        if (tag.contains("bag",10)) {
            p.getInventory().selected=Math.max(0,Math.min(8,tag.getInt("selected")));
            var bag=tag.getCompound("bag");
            ArenaInventoryGuard.restore(p,bag);
            ActivityInvStash.resetExtras(p,tag);
            p.totalExperience=bag.getInt("Xp");
            p.experienceLevel=bag.getInt("XpLevel");
            p.experienceProgress=bag.getFloat("XpProgress");
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetExperiencePacket(
                    p.experienceProgress,p.totalExperience,p.experienceLevel));
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(p.getInventory().selected));
        } else EventKit.purge(p);
        p.getFoodData().readAdditionalSaveData(tag);
        p.setHealth(Math.max(1,Math.min(p.getMaxHealth(),tag.getFloat("health"))));
        saved.remove(BACKUP);
        d.members.remove(p.getUUID());
        d.setDirty();
    }

    static void clearTeams(MinecraftServer server,long round) {
        var board=server.getScoreboard();
        for (String side : new String[]{"red","blue"}) {
            var team=board.getPlayerTeam(key(round,side));
            if (team!=null) board.removePlayerTeam(team);
        }
    }
}
