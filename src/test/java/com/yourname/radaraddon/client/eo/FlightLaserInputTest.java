package com.yourname.radaraddon.client.eo;

import org.junit.Test;
import static org.junit.Assert.*;

public final class FlightLaserInputTest {
    @Test public void waitsForFirstConfirmedSnapshotAndSendsOnce() {
        var state = new EoLaserCommandState();
        assertFalse(state.toggle(true, false, true));
        for (int i = 0; i < 8; ++i) assertFalse(state.toggle(false, false, true));
        assertTrue(state.queued());
        assertTrue(state.toggle(false, true, true));
        assertFalse(state.toggle(false, true, true));
        state.command(true, 7);
        assertTrue(state.enabled(false, 6));
        assertTrue(state.enabled(true, 7));
        assertFalse(state.awaiting(7));
        assertTrue(state.toggle(true, true, true));
    }

    @Test public void duplicateTapFocusLossAndExitNeverLeaveALateToggle() {
        var state = new EoLaserCommandState();
        assertFalse(state.toggle(true, false, true));
        assertFalse(state.toggle(true, false, true));
        assertFalse(state.toggle(false, true, true));
        state.toggle(true, false, true);
        assertFalse(state.toggle(true, true, false));
        assertFalse(state.toggle(false, true, true));
        state.toggle(true, false, true);
        state.reset();
        assertFalse(state.toggle(false, true, true));
    }
}
