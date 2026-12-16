package com.yourname.radaraddon.crew;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/**
 * CREW-P2 (card 3.1, TK-018 4b): the power back end a crew driver's intent goes to. The role layer ({@code crew/*}) never
 * touches tracks / wheels; the one production back end is {@code crew/backend/TrackDriveBackend} (our tracks and CT-1 tyres via
 * GroundDriveOverride); a walker or aircraft back end later implements the same three calls. Server thread. Top-level.
 */
public interface CrewDriveBackend {
    default boolean scriptController(net.minecraft.world.level.block.entity.BlockEntity be) { return false; }
    default boolean isDriveUnit(net.minecraft.world.level.block.entity.BlockEntity be) { return false; }

    /** The vehicle drives itself (a ground AI core): the crew must not write (one driver per ship). */
    boolean aiCore(ServerLevel level, Object ship);

    /** One tick of driving, {@code forward} = the driver seat's facing (ship frame). False: nothing here to drive. */
    boolean drive(ServerLevel level, Object ship, Direction forward, CrewDriveIntent in, long tick);

    /** Stop and hold (TK-018 #7: an interrupted driver parks the vehicle instead of letting it run on). */
    void park(ServerLevel level, Object ship, Direction forward, long tick);

    /** Before a back end is installed (and in a test bench without one): drives nothing. */
    CrewDriveBackend NONE = new CrewDriveBackend() {
        @Override
        public boolean aiCore(ServerLevel level, Object ship) {
            return false;
        }

        @Override
        public boolean drive(ServerLevel level, Object ship, Direction forward, CrewDriveIntent in, long tick) {
            return false;
        }

        @Override
        public void park(ServerLevel level, Object ship, Direction forward, long tick) {
        }
    };
}
