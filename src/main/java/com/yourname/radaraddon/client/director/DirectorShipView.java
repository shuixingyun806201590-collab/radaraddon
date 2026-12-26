package com.yourname.radaraddon.client.director;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ClientShipTransformProvider;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.impl.game.ships.ShipObjectClient;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;

/** Scope the VS 2.3 render override to one frame. Null simulation transform keeps the default provider. */
final class DirectorShipView implements ClientShipTransformProvider {
    private final ShipObjectClient ship;
    private final ShipTransform render;
    private final ShipTransform previous;
    private boolean restoring;

    DirectorShipView(ShipObjectClient ship, DirectorActor actor) {
        this.ship = ship;
        previous = ship.getRenderTransform();
        render = new ShipTransformImpl(vector(actor.pos()), vector(actor.pivot()), actor.quat(), vector(actor.scale()));
    }

    private static Vector3d vector(Vec3 p) { return new Vector3d(p.x, p.y, p.z); }

    void apply() {
        ship.setTransformProvider(this);
        ship.updateRenderShipTransform(0);
    }

    void restore() {
        if (ship.getTransformProvider() != this) return;
        restoring = true;
        try { ship.updateRenderShipTransform(0); }
        finally { ship.setTransformProvider(null); }
    }

    @Override public ShipTransform provideNextTransform(ShipTransform prev, ShipTransform current, ShipTransform next) {
        return null;
    }

    @Override public ShipTransform provideNextRenderTransform(ShipTransform prev, ShipTransform current, double partial) {
        return restoring ? previous : render;
    }
}
