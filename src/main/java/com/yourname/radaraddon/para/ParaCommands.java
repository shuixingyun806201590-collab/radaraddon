package com.yourname.radaraddon.para;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import com.yourname.radaraddon.radionet.AirdropOps;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSeats;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PA-1 (card 3.1, acceptance 11): {@code /radar_para spawn <n>|board|unboard|status|clear}, permission 2. The server-wide
 * alive count is the loaded paratrooper entities (unloaded ones are not counted; {@code status} says so). {@code clear}
 * removes only the caller's own. PA-2 (card 1-1): {@code zone set [r]|clear|list} - drop zones round the caller's world
 * point, memory only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ParaCommands {
    private ParaCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
        d.register(Commands.literal("radar_para").requires(s -> s.hasPermission(2))
                .then(Commands.literal("spawn").then(Commands.argument("n", IntegerArgumentType.integer())
                        .executes(c -> spawn(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "n")))))
                .then(Commands.literal("board").executes(c -> ParaBoarding.board(c.getSource().getPlayerOrException().serverLevel(), c.getSource().getPlayerOrException())))
                .then(Commands.literal("unboard").executes(c -> unboard(c.getSource().getPlayerOrException())))
                .then(Commands.literal("status").executes(c -> status(c.getSource().getPlayerOrException())))
                .then(Commands.literal("follow").executes(c -> follow(c.getSource().getPlayerOrException())))
                .then(Commands.literal("clear").executes(c -> clear(c.getSource().getPlayerOrException())))
                .then(Commands.literal("zone")
                        .then(Commands.literal("set").executes(c -> zoneSet(c.getSource().getPlayerOrException(), ParaZones.R_DEFAULT))
                                .then(Commands.argument("r", IntegerArgumentType.integer((int) ParaZones.R_MIN, (int) ParaZones.R_MAX))
                                        .executes(c -> zoneSet(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "r")))))
                        .then(Commands.literal("clear").executes(c -> zoneClear(c.getSource().getPlayerOrException())))
                        .then(Commands.literal("list").executes(c -> zoneList(c.getSource().getPlayerOrException()))))
                .then(Commands.literal("airdrop")
                        .then(Commands.argument("n", IntegerArgumentType.integer(1, AirdropCatalog.SEATS))
                                .executes(c -> airdrop(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "n"), null))
                                .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                                        .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                                .executes(c -> airdrop(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "n"),
                                                        new Vec3(DoubleArgumentType.getDouble(c, "x"), 0, DoubleArgumentType.getDouble(c, "z")))))))));
    }

    /** Loaded paratroopers in every dimension. */
    static List<ParatrooperEntity> alive(ServerPlayer p) {
        List<ParatrooperEntity> out = new ArrayList<>();
        for (ServerLevel l : p.getServer().getAllLevels())
            for (Entity e : l.getAllEntities()) if (e instanceof ParatrooperEntity t && t.isAlive()) out.add(t);
        return out;
    }

    /** PA-4: {@code /radar_para airdrop <n> [x z]}. No coordinates uses the block the crosshair hits. Not paid. */
    public static int airdrop(ServerPlayer p, int n, @javax.annotation.Nullable Vec3 xz) {
        int iff = 0;
        var near = com.yourname.radaraddon.radionet.RadioNetOps.findNear(p);
        if (near != null) iff = near.iff;
        if (iff <= 0) {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(p.serverLevel(), p.blockPosition());
            if (ship != null) iff = com.yourname.radaraddon.IffRegistry.get(p.serverLevel(), com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship));
        }
        Vec3 point = xz;
        if (point == null) point = AirdropOps.lookPoint(p);
        else {
            double ground = com.yourname.radaraddon.ai.tac.GaDriver.groundAt(p.serverLevel(), point.x, point.z);
            point = new Vec3(point.x, ground, point.z);
        }
        String msg = AirdropOps.summonAs(p, iff, point, n, false);
        p.displayClientMessage(net.minecraft.network.chat.Component.literal(msg == null ? "" : msg), false);
        return msg != null && msg.startsWith("§a") ? 1 : 0;
    }

    public static int spawn(ServerPlayer p, int n) {
        int code = ParaRules.spawnCode(n, alive(p).size());
        if (code != ParaRules.SPAWN_OK) {
            String key = code == ParaRules.SPAWN_BAD ? "para.radaraddon.spawn_bad" : code == ParaRules.SPAWN_TOO_MANY ? "para.radaraddon.spawn_too_many" : "para.radaraddon.spawn_full";
            p.displayClientMessage(Component.translatable(key, ParaRules.SPAWN_MAX, ParaRules.ALIVE_MAX), false);
            ParaCarrierTicker.log("spawn %d by %s refused (code %d)", n, p.getGameProfile().getName(), code);
            return 0;
        }
        ServerLevel level = p.serverLevel();
        Vec3 w = CrewSeats.worldPos(p);
        if (w == null || !ParaRules.inWorld(w.x, w.z)) return 0;
        int made = 0;
        for (int k = 0; k < n; k++) {
            ParatrooperEntity t = ParaContent.PARATROOPER.create(level);
            if (t == null) continue;
            double a = Math.PI * 2 * k / n, r = 1.5 + 0.3 * (k % 3);
            Vec3 at = CrewSeats.stand(level, w.x + Math.cos(a) * r, w.y + 1, w.z + Math.sin(a) * r);
            if (at == null) at = w;
            t.moveTo(at.x, at.y, at.z, (float) Math.toDegrees(a) + 90, 0);
            t.finalizeSpawn(level, level.getCurrentDifficultyAt(t.blockPosition()), MobSpawnType.COMMAND, null, null);
            t.setOwner(p.getUUID());
            t.setParaState(ParatrooperEntity.FOLLOW);
            if (level.addFreshEntity(t)) made++;
        }
        ParaCarrierTicker.log("spawn %d by %s at (%.1f, %.1f, %.1f): %d made", n, p.getGameProfile().getName(), w.x, w.y, w.z, made);
        p.displayClientMessage(Component.translatable("para.radaraddon.spawned", made), false);
        return made;
    }

    static int unboard(ServerPlayer p) {
        int n = ParaBoarding.unboard(p.serverLevel(), p);
        p.displayClientMessage(Component.translatable("para.radaraddon.unboarding", n), false);
        return n;
    }

    /**
     * PA-3 (card 3.1, L1): your loaded paratroopers standing by (IDLE) in this dimension follow you again - not those still
     * gathering. They walk (user 11-18: never teleported, however far).
     */
    static int follow(ServerPlayer p) {
        int n = 0;
        for (ParatrooperEntity t : p.serverLevel().getEntities(ParaContent.PARATROOPER, e -> e.isAlive() && p.getUUID().equals(e.owner()))) {
            if (t.paraState() != ParatrooperEntity.IDLE || ParaRally.busy(t.getUUID())) continue;
            t.setParaState(ParatrooperEntity.FOLLOW);
            n++;
        }
        p.displayClientMessage(Component.translatable(n == 0 ? "para.radaraddon.follow.none" : "para.radaraddon.rally.follow", n), false);
        ParaJumps.log("%s: follow -> %d paratroopers", p.getGameProfile().getName(), n);
        return n;
    }

    static int status(ServerPlayer p) {
        List<ParatrooperEntity> all = alive(p);
        int mine = 0, seated = 0, boarding = 0;
        for (ParatrooperEntity t : all) {
            if (!p.getUUID().equals(t.owner())) continue;
            mine++;
            if (t.getVehicle() instanceof CrewSeatEntity) seated++;
            else if (ParaBoarding.has(t.getUUID()) || t.getVehicle() instanceof ParaCarrierEntity) boarding++;
        }
        p.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                "[para] loaded paratroopers %d/%d (unloaded ones are not counted); yours %d: seated %d, boarding %d; orders %d, carriers %d",
                all.size(), ParaRules.ALIVE_MAX, mine, seated, boarding, ParaBoarding.size(), ParaCarrierTicker.size())));
        p.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "[para] drop zones here %d (memory only: cleared when the server stops)",
                ParaZones.in(p.level().dimension()).size())));
        for (String line : ParaJumps.describe()) p.sendSystemMessage(Component.literal("  drop: " + line));
        for (String line : ParaRally.describe()) p.sendSystemMessage(Component.literal("  " + line));
        for (ParatrooperEntity t : all) {
            if (!p.getUUID().equals(t.owner())) continue;
            ParaOrder o = ParaBoarding.get(t.getUUID());
            Vec3 w = CrewSeats.worldPos(t);
            p.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "  %s %s %s (%.1f, %.1f, %.1f) %.0f hp",
                    t.getStringUUID().substring(0, 8), stateName(t.paraState()), o == null ? "" : o.toString(),
                    w == null ? Double.NaN : w.x, w == null ? Double.NaN : w.y, w == null ? Double.NaN : w.z, t.getHealth())));
        }
        return mine;
    }

    /** Review 8.1 M6: the caller's world point (a player seated on a ship is in shipyard coordinates, TK-004). */
    public static int zoneSet(ServerPlayer p, double r) {
        Vec3 w = CrewSeats.worldPos(p);
        if (w == null || !ParaRules.inWorld(w.x, w.z)) {
            p.displayClientMessage(Component.translatable("para.radaraddon.zone.bad_pos"), false);
            return 0;
        }
        ParaZone z = ParaZones.set(p.level().dimension(), w.x, w.z, r);
        ParaCarrierTicker.log("zone set by %s: (%.1f, %.1f) r %.0f in %s", p.getGameProfile().getName(), z.x(), z.z(), z.r(), p.level().dimension().location());
        p.displayClientMessage(Component.translatable("para.radaraddon.zone.set", Math.round(z.x()), Math.round(z.z()), Math.round(z.r())), false);
        return 1;
    }

    static int zoneClear(ServerPlayer p) {
        int n = ParaZones.clear(p.level().dimension());
        ParaCarrierTicker.log("zone clear by %s: %d", p.getGameProfile().getName(), n);
        p.displayClientMessage(Component.translatable("para.radaraddon.zone.cleared", n), false);
        return n;
    }

    static int zoneList(ServerPlayer p) {
        List<ParaZone> l = ParaZones.in(p.level().dimension());
        if (l.isEmpty()) p.displayClientMessage(Component.translatable("para.radaraddon.zone.none"), false);
        for (ParaZone z : l)
            p.displayClientMessage(Component.translatable("para.radaraddon.zone.item", Math.round(z.x()), Math.round(z.z()), Math.round(z.r())), false);
        return l.size();
    }

    static String stateName(int s) {
        return switch (s) {
            case ParatrooperEntity.IDLE -> "IDLE";
            case ParatrooperEntity.BOARDING -> "BOARDING";
            case ParatrooperEntity.SEATED -> "SEATED";
            default -> "FOLLOW";
        };
    }

    public static int clear(ServerPlayer p) {
        int n = 0;
        for (ParatrooperEntity t : alive(p)) {
            if (!p.getUUID().equals(t.owner())) continue;
            ParaBoarding.forget((ServerLevel) t.level(), t.getUUID());
            Entity v = t.getVehicle();
            t.stopRiding();
            if (v instanceof ParaCarrierEntity c) c.discard();
            t.discard();
            n++;
        }
        ParaCarrierTicker.log("clear by %s: %d removed", p.getGameProfile().getName(), n);
        p.displayClientMessage(Component.translatable("para.radaraddon.cleared", n), false);
        return n;
    }
}
