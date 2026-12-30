package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.bread.block.FlightWireSeatBlock;
import com.yourname.radaraddon.testflight.craft.DriveByWireSeatCompat;
import edn.stratodonut.drivebywire.wire.MultiChannelWireSource;
import org.spongepowered.asm.mixin.Mixin;

import java.util.List;

/** Only the pilot's seat is a source. The gunner's seat shares its base class. */
@Mixin(value = FlightWireSeatBlock.class, remap = false)
public abstract class MixinDriveByWireSeat implements MultiChannelWireSource {
    @Override
    public List<String> wire$getChannels() {
        return DriveByWireSeatCompat.CHANNELS;
    }

    @Override
    public String wire$nextChannel(String current, boolean forward) {
        List<String> channels = wire$getChannels();
        int index = current == null ? -1 : channels.indexOf(current);
        if (index < 0) return channels.get(0);
        return channels.get(Math.floorMod(index + (forward ? 1 : -1), channels.size()));
    }
}
