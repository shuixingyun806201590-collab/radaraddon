package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.ChunkTicketCensus;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * CZ-3 census: counts ticket adds and removes by type, and whether each one changed how many tickets the position holds (a
 * moved ticket vs a refresh); PERF-4 also samples who adds UNKNOWN tickets. Every ticket (region, player, Forge forced, c2me no-tick) goes through these two. Observes only.
 * Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(DistanceManager.class)
public abstract class MixinDistanceManagerCensus {

    @Unique
    private int radaraddon$addBefore, radaraddon$removeBefore;

    @Inject(method = {"addTicket(JLnet/minecraft/server/level/Ticket;)V", "m_140784_(JLnet/minecraft/server/level/Ticket;)V"},
            at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$addHead(long pos, Ticket<?> ticket, CallbackInfo ci) {
        if (!ChunkTicketCensus.enabled()) return;
        radaraddon$addBefore = ChunkTicketCensus.ticketsAt(this, pos);
        // PERF-4: sampled callers of vanilla UNKNOWN tickets and of "forced"-named tickets (each budgeted inside the census)
        if (ticket == null) return;
        if (ticket.getType() == TicketType.UNKNOWN) ChunkTicketCensus.noteUnknown(this, pos);
        else if (ChunkTicketCensus.forcedNamed(ticket.getType())) ChunkTicketCensus.noteForcedTicket(ticket.getType());
    }

    @Inject(method = {"addTicket(JLnet/minecraft/server/level/Ticket;)V", "m_140784_(JLnet/minecraft/server/level/Ticket;)V"},
            at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$addReturn(long pos, Ticket<?> ticket, CallbackInfo ci) {
        if (!ChunkTicketCensus.enabled() || ticket == null) return;
        ChunkTicketCensus.noteAdd(ticket.getType(), pos, ticket.getTicketLevel(), ChunkTicketCensus.ticketsAt(this, pos) > radaraddon$addBefore);
    }

    @Inject(method = {"removeTicket(JLnet/minecraft/server/level/Ticket;)V", "m_140818_(JLnet/minecraft/server/level/Ticket;)V"},
            at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$removeHead(long pos, Ticket<?> ticket, CallbackInfo ci) {
        if (ChunkTicketCensus.enabled()) radaraddon$removeBefore = ChunkTicketCensus.ticketsAt(this, pos);
    }

    @Inject(method = {"removeTicket(JLnet/minecraft/server/level/Ticket;)V", "m_140818_(JLnet/minecraft/server/level/Ticket;)V"},
            at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$removeReturn(long pos, Ticket<?> ticket, CallbackInfo ci) {
        if (!ChunkTicketCensus.enabled() || ticket == null) return;
        ChunkTicketCensus.noteRemove(ticket.getType(), pos, ChunkTicketCensus.ticketsAt(this, pos) < radaraddon$removeBefore);
    }
}
