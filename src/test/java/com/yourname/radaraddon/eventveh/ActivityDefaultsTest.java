package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.activity.ActivityGateData;
import com.yourname.radaraddon.eventplatform.EventPlatformSavedData;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;
import static org.junit.Assert.*;

public class ActivityDefaultsTest {
    @Test public void freshAndMissingFlagsAreOff() {
        assertFalse(new ActivityGateData().enabled);
        assertFalse(ActivityGateData.load(new CompoundTag()).enabled);
        for (var data : new EventVehSavedData[]{new EventVehSavedData(),EventVehSavedData.load(new CompoundTag())}) {
            assertFalse(data.enabled);
            assertFalse(data.nonOpAllowed);
            assertFalse(data.captureMode);
        }
        var platform = new EventPlatformSavedData();
        assertFalse(platform.active);
        assertFalse(platform.continent);
        assertFalse(platform.submissions);
    }

    @Test public void explicitSwitchesSurviveButMissingCaptureDoesNotOptIn() {
        var gate = new ActivityGateData();
        gate.setEnabled(true);
        assertTrue(ActivityGateData.load(gate.save(new CompoundTag())).enabled);
        gate.setEnabled(false);
        assertFalse(ActivityGateData.load(gate.save(new CompoundTag())).enabled);
        var tag = new CompoundTag();
        tag.putBoolean("Enabled", true);
        tag.putBoolean("NonOp", true);
        var data = EventVehSavedData.load(tag);
        assertTrue(data.enabled);
        assertTrue(data.nonOpAllowed);
        assertFalse(data.captureMode);
        data.captureMode = true;
        assertTrue(EventVehSavedData.load(data.save(new CompoundTag())).captureMode);
    }

    @Test public void closingStopsCaptureUntilExplicitlyReenabled() {
        var data = new EventVehSavedData();
        data.setEnabled(true);
        data.captureMode = true;
        data.setEnabled(false);
        assertTrue(data.isDirty());
        assertFalse(data.enabled);
        assertFalse(data.captureMode);
        var saved = data.save(new CompoundTag());
        assertFalse(saved.getBoolean("Capture"));
        saved.putBoolean("Capture", true);
        var restored = EventVehSavedData.load(saved);
        restored.setEnabled(true);
        assertFalse(restored.captureMode);
        for (int flags = 0; flags < 8; flags++) {
            String denial = EventVehRules.canCapture((flags&1)!=0, (flags&2)!=0, (flags&4)!=0);
            assertEquals(flags==7, denial==null);
        }
    }
}
