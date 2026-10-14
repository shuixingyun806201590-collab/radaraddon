package com.yourname.radaraddon.eo;

import java.util.UUID;

/** Monotonic intent stream. A reopened station gets a new identity, never a reset sequence. */
public final class EoControlSession {
    private UUID id = UUID.randomUUID();
    private UUID operator;
    private long sequence = -1;
    private final java.util.LinkedHashSet<UUID> retired = new java.util.LinkedHashSet<>();
    public UUID open(UUID user) { return open(user, UUID.randomUUID()); }
    public UUID open(UUID user, UUID nonce) {
        if(user==null||nonce==null||retired.contains(nonce))return null;
        if(operator!=null&&operator.equals(user)&&id.equals(nonce))return id;
        if(operator!=null)retire();
        id=nonce;operator=user;sequence=-1;return id;
    }
    private void retire(){retired.add(id);while(retired.size()>128)retired.remove(retired.iterator().next());}
    public boolean accept(UUID user, UUID session, long next) {
        if (operator == null || !operator.equals(user) || !id.equals(session) || next < 0 || next <= sequence) return false;
        sequence = next; return true;
    }
    public UUID id() { return id; }
    public UUID operator() { return operator; }
    public long sequence() { return sequence; }
    public void close() { if(operator!=null)retire();operator = null; id = UUID.randomUUID(); sequence = -1; }
}
