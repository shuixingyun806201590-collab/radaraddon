package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-UI1 (card 3): the server side of the crew command wheel. Everything the packet says is checked here: the sender's own,
 * living crew in this dimension; a single target within {@link CrewCommandRules#TARGET_MAX}; a pointed block finite, loaded,
 * within {@link CrewCommandRules#POINT_MAX}; at most {@link CrewCommandRules#RATE_PER_S} commands a second. Rejected
 * commands are dropped and logged. Server thread. Top-level.
 */
public final class CrewCommandOps {
    private CrewCommandOps() {}

    private static final Map<UUID, ArrayDeque<Long>> RATE = new HashMap<>();

    public static void apply(ServerPlayer sp, byte op, @Nullable UUID target, @Nullable BlockPos pos) {
        ServerLevel level = sp.serverLevel();
        long now = level.getGameTime();
        if (!CrewCommandRules.validOp(op)) {
            CrewSeats.log("command from %s rejected: op %d", sp.getGameProfile().getName(), op);
            return;
        }
        if (!CrewCommandRules.allow(RATE.computeIfAbsent(sp.getUUID(), k -> new ArrayDeque<>()), now)) {
            CrewSeats.log("command from %s rejected: rate", sp.getGameProfile().getName());
            return;
        }
        List<CrewMember> crew = crew(level, sp, target);
        if (crew.isEmpty()) {
            CrewSeats.log("command %d from %s: no crew (target %s)", op, sp.getGameProfile().getName(), target);
            return;
        }
        CrewSeats.log("command %d from %s for %s (%d crew)%s", op, sp.getGameProfile().getName(), target == null ? "all" : target,
                crew.size(), pos == null ? "" : " at " + pos.toShortString());
        switch (op) {
            case CrewCommandRules.OP_FOLLOW -> follow(level, sp, crew);
            case CrewCommandRules.OP_HOLD -> hold(level, sp, crew);
            case CrewCommandRules.OP_POINT -> point(level, sp, crew, pos, target == null);
            case CrewCommandRules.OP_OFF -> off(level, sp, crew, target == null);
            case CrewCommandRules.OP_DISMISS -> {
                if (target != null) CrewRecruit.dismiss(sp, crew.get(0));
            }
            default -> { }
        }
    }

    /** The sender's own living crew in this dimension: one (within reach) or all. */
    static List<CrewMember> crew(ServerLevel level, ServerPlayer sp, @Nullable UUID target) {
        List<CrewMember> out = new ArrayList<>();
        for (UUID id : CrewRoster.get(level.getServer()).crewOf(sp.getUUID())) {
            if (target != null && !target.equals(id)) continue;
            Entity e = level.getEntity(id);
            if (!(e instanceof CrewMember m) || !m.isAlive() || !sp.getUUID().equals(m.owner())) continue;
            if (target != null) {
                Vec3 w = CrewSeats.worldPos(m);
                if (w == null || !CrewCommandRules.targetOk(w.distanceTo(sp.position()))) continue;
            }
            out.add(m);
        }
        return out;
    }

    private static boolean seated(CrewMember m) {
        return m.getVehicle() instanceof CrewSeatEntity;
    }

    /** A walking / lining-up order is called off (not a seated man's, not one already getting out). */
    private static void cancelOrder(ServerLevel level, CrewMember m) {
        CrewOrder o = CrewOrders.get(m.getUUID());
        if (o != null && !o.exit && !seated(m)) CrewBoarding.end(level, m, null);
    }

    static void follow(ServerLevel level, ServerPlayer sp, List<CrewMember> crew) {
        int n = 0;
        for (CrewMember m : crew) {
            m.setHold(null, CrewCommandRules.ORDER_FOLLOW);
            if (!seated(m)) {
                cancelOrder(level, m);
                n++;
            }
        }
        ack(sp, crew, "crew.radaraddon.ack_follow", n);
    }

    static void hold(ServerLevel level, ServerPlayer sp, List<CrewMember> crew) {
        int n = 0;
        for (CrewMember m : crew) {
            if (seated(m)) continue;
            cancelOrder(level, m);
            m.getNavigation().stop();
            m.setHold(m.blockPosition(), CrewCommandRules.ORDER_HOLD);
            n++;
        }
        ack(sp, crew, "crew.radaraddon.ack_hold", n);
    }

    /** The pointed block: a vehicle (a crew seat, or any block of a ship that has crew seats) → board it; ground → go there. */
    static void point(ServerLevel level, ServerPlayer sp, List<CrewMember> crew, @Nullable BlockPos pos, boolean all) {
        if (pos == null || !level.isLoaded(pos)) return;
        Vec3 c = VsPhysics.shipAt(level, pos) != null ? VsPhysics.pointToWorld(VsPhysics.shipAt(level, pos), Vec3.atCenterOf(pos), false) : Vec3.atCenterOf(pos);
        if (c == null || !CrewCommandRules.pointOk(sp.getX(), sp.getY(), sp.getZ(), c.x, c.y, c.z)) {
            sp.displayClientMessage(Component.translatable("crew.radaraddon.cmd_far"), true);
            return;
        }
        boolean seatBlock = level.getBlockState(pos).getBlock() instanceof CrewSeatBlock;
        boolean onShip = VsPhysics.shipAt(level, pos) != null;
        if (seatBlock || onShip) {
            List<BlockPos> seats = CrewBoarding.vehicleSeats(level, pos);
            if (seats.isEmpty()) {
                sp.displayClientMessage(Component.translatable("crew.radaraddon.cmd_no_seats"), true);
                return;
            }
            BlockPos seat = seatBlock ? pos : seats.get(0);
            List<PathfinderMob> go = new ArrayList<>();
            for (CrewMember m : crew) {
                if (seated(m)) continue;
                m.setHold(null, CrewCommandRules.ORDER_FOLLOW);
                cancelOrder(level, m);
                go.add(m);
            }
            int n = go.isEmpty() ? 0 : CrewBoarding.board(level, seat, go, sp);
            ack(sp, crew, "crew.radaraddon.ack_board", n);
            return;
        }
        List<CrewMember> walk = new ArrayList<>();
        for (CrewMember m : crew) if (!seated(m)) walk.add(m);
        int n = 0;
        for (int k = 0; k < walk.size(); k++) {
            CrewMember m = walk.get(k);
            double[] d = CrewCommandRules.spread(k, walk.size());
            Vec3 at = CrewSeats.stand(level, pos.getX() + 0.5 + d[0], pos.getY() + 1, pos.getZ() + 0.5 + d[1]);
            if (at == null) at = CrewSeats.stand(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
            if (at == null) continue;
            cancelOrder(level, m);
            m.setHold(BlockPos.containing(at), CrewCommandRules.ORDER_GOTO);
            n++;
        }
        if (n == 0) sp.displayClientMessage(Component.translatable("crew.radaraddon.cmd_no_ground"), true);
        else ack(sp, crew, "crew.radaraddon.ack_goto", n);
    }

    static void off(ServerLevel level, ServerPlayer sp, List<CrewMember> crew, boolean all) {
        int n = 0;
        if (all) {
            Set<Long> ships = new HashSet<>();
            for (CrewMember m : crew) {
                if (!(m.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null) continue;
                Object ship = VsPhysics.shipAt(level, se.seatPos());
                long key = ship == null ? se.seatPos().asLong() : VsPhysics.shipId(ship);
                if (ships.add(key)) n += CrewBoarding.allOff(level, se.seatPos(), sp);
            }
        } else {
            CrewMember m = crew.get(0);
            if (m.getVehicle() instanceof CrewSeatEntity se && se.seatPos() != null) {
                m.setHold(null, CrewCommandRules.ORDER_FOLLOW);
                if (CrewBoarding.leaveByRoute(level, se, m, se.seatPos(), sp) || CrewSeats.standOne(level, se, m)) n = 1;
                else sp.displayClientMessage(Component.translatable("crew.radaraddon.no_spot", m.getDisplayName()), false);
            }
        }
        ack(sp, crew, "crew.radaraddon.ack_off", n);
    }

    /** "Name: Yes! …" for one, "Crew: Yes! … (n)" for several. */
    private static void ack(ServerPlayer sp, List<CrewMember> crew, String key, int n) {
        Component who = crew.size() == 1 ? crew.get(0).getDisplayName() : Component.translatable("crew.radaraddon.all_crew");
        sp.displayClientMessage(Component.translatable(key, who, n), true);
    }

    public static void forget(UUID player) {
        RATE.remove(player);
    }

    public static void clear() {
        RATE.clear();
    }
}
