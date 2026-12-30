package com.yourname.radaraddon.eventplatform;

import com.yourname.radaraddon.eventplatform.air.client.AirClient;
import com.yourname.radaraddon.eventplatform.client.EventClient;

public final class EventReceive {
    private EventReceive() {}
    public static void accept(EventUpdate update) {
        if (update.type().startsWith("air_")) AirClient.receive(update.type(),update.data());
        else {
            if ("reset".equals(update.type())) AirClient.clear();
            EventClient.receive(update.type(),update.data());
        }
    }
}
