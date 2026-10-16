package com.yourname.radaraddon.munition.stress;

import java.util.UUID;

/** One queued round plus the player who ordered it. Server thread only. */
public final class MunitionSalvoPending {
    public final MunitionSalvoShot shot;
    public final UUID owner;

    public MunitionSalvoPending(MunitionSalvoShot shot, UUID owner) {
        this.shot = shot;
        this.owner = owner;
    }
}
