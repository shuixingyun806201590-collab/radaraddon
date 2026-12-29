package com.yourname.radaraddon.cannon.seat;

/** Physical edges start bursts. Sampling a held button only renews an already accepted press. */
final class SeatInput {
    private int seatId = -1, heartbeat;
    private boolean requireRelease;

    SeatTriggerPacket press(int seat) {
        if (seat < 0 || seatId >= 0 || requireRelease) return null;
        seatId = seat;
        heartbeat = 0;
        return new SeatTriggerPacket(seatId, true, false);
    }

    SeatTriggerPacket release() {
        requireRelease = false;
        return stop(false);
    }

    SeatTriggerPacket cancel() {
        if (seatId >= 0) requireRelease = true;
        return stop(true);
    }

    private SeatTriggerPacket stop(boolean cancel) {
        if (seatId < 0) return null;
        var packet = new SeatTriggerPacket(seatId, false, cancel);
        seatId = -1;
        return packet;
    }

    boolean watching() { return seatId >= 0 || requireRelease; }

    SeatTriggerPacket tick(int currentSeat, boolean down) {
        if (seatId != currentSeat && seatId >= 0) return cancel();
        if (!down) return release();
        if (seatId < 0 || ++heartbeat < SeatTrigger.HEARTBEAT) return null;
        heartbeat = 0;
        return new SeatTriggerPacket(seatId, true, false);
    }
}
