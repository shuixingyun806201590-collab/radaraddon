package com.yourname.radaraddon.client;

/**
 * RLV-5 client state for one cold-ejected rack round (top-level record: used from the renderer).
 * {@code seat*} / {@code axis*} are shipyard coordinates of the aircraft {@code shipId}; {@code gameTime} is the client
 * level time when the packet arrived (for pruning).
 */
public record RackReleaseState(long shipId, double seatX, double seatY, double seatZ, double axisX, double axisY,
        double axisZ, int igniteTicks, float slide, long gameTime, ReleaseAnimationTime animation) {
    public RackReleaseState(long shipId, double seatX, double seatY, double seatZ, double axisX, double axisY,
            double axisZ, int igniteTicks, float slide, long gameTime) {
        this(shipId,seatX,seatY,seatZ,axisX,axisY,axisZ,igniteTicks,slide,gameTime,
                new ReleaseAnimationTime(MunitionFrameClock.receiptNanos(),0,1));
    }
}
