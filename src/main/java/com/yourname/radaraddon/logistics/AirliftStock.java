package com.yourname.radaraddon.logistics;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-thread reservation of an existing squad, or of an N90M and an available IL-76.
 * A pending build can outlive its transport. The canopy callback owns the tank until
 * it either accepts the order or rejects it. Parking never creates a replacement unit.
 */
public final class AirliftStock {
    public record Request(AirliftStock load, String refusal) {}

    private final SupplyBook book;
    private final SupplyPost origin, runway;
    private final SupplyUnit cargo, plane;
    private boolean flying, settled, returned;

    private AirliftStock(SupplyBook book, SupplyPost origin, SupplyUnit cargo,
                         SupplyPost runway, SupplyUnit plane) {
        this.book = book;
        this.origin = origin;
        this.cargo = cargo;
        this.runway = runway;
        this.plane = plane;
        cargo.state = "AIRLIFT";
        if (plane != null) plane.state = "AIRLIFT";
        book.setDirty();
    }

    public static Request reserve(ServerPlayer player, boolean armor) {
        String model = armor ? "n90m" : "infantry";
        var origin = RadioStock.nearest(player, model);
        var cargo = RadioStock.first(origin, model);
        if (cargo == null) return new Request(null, armor ? "附近基地无可用 N90M" : "附近 FOB/航母军营无可用步兵班组");
        var airport = armor ? RadioStock.nearest(player, "il76") : null;
        var plane = RadioStock.first(airport, "il76");
        if (armor && plane == null) return new Request(null, "缺少空闲 IL-76 运输机，请检查机场与库存");
        return new Request(new AirliftStock(SupplyBook.get(player.serverLevel()), origin, cargo, airport, plane), "");
    }

    /** Twelve seats are a carrying limit, not permission to create twelve soldiers. */
    public int personnel() {
        if (plane != null) return 0;
        if (cargo.roster.contains("resting")) return cargo.roster.getList("resting", 10).size();
        return com.yourname.radaraddon.campaign.soldier.SquadTemplate.common(cargo.roster.getInt("squadLot")).size();
    }

    private boolean owns(SupplyPost post, SupplyUnit unit) {
        return !book.locked() && book.posts.get(post.id) == post
                && post.pool.get(unit.id) == unit && unit.state.equals("AIRLIFT");
    }

    /** Men leave inventory at takeoff. Armor stays locked until its parachute really opens. */
    public boolean takeOff() {
        if (returned || settled || flying || !owns(origin, cargo)) return false;
        if (plane == null) return consume();
        if (!owns(runway, plane)) return false;
        flying = true;
        var bill = new CompoundTag();
        bill.putInt(SupplyRules.FUEL, 1);
        plane.roster.putUUID("returnBase", runway.id);
        plane.roster.put("returnCost", bill);
        plane.roster.remove("returnPrepaid");
        plane.stay = true;
        book.setDirty();
        return true;
    }

    public boolean consume() {
        if (settled || plane != null && !flying || !owns(origin, cargo)) return false;
        origin.pool.remove(cargo.id);
        settled = true;
        book.setDirty();
        return true;
    }

    public void cancelCargo() {
        if (settled) return;
        settled = true;
        if (owns(origin, cargo)) {
            cargo.state = "PARK";
            book.setDirty();
        }
    }

    public void finish(boolean lost, boolean pendingBuild, long now) {
        if (returned) return;
        returned = true;
        // Loss in flight includes cargo still aboard. A detached pallet belongs to its canopy callback.
        if (!pendingBuild && lost && flying) consume();
        else if (!pendingBuild) cancelCargo();
        if (plane == null || !owns(runway, plane)) return;
        if (!flying) {
            plane.state = "PARK";
        } else if (lost) {
            runway.pool.remove(plane.id);
        } else {
            plane.state = "WAIT_STOCK";
            if (runway.airfield()) Supplies.settleDeparture(runway, plane, now);
        }
        book.setDirty();
    }
}
