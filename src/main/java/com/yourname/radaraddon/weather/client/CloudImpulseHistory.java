package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.WeatherImpulse;
import com.yourname.radaraddon.weather.WeatherTimeline;
import java.util.Arrays;

/** Optical tail only. No extension to server pressure, regional precipitation or packet validity. */
public final class CloudImpulseHistory {
    public static final int SECONDS = 240;
    private final WeatherImpulse[] events = new WeatherImpulse[WeatherTimeline.LIMIT];
    private int size;

    public int size() { return size; }
    public WeatherImpulse get(int index) { return events[index]; }

    void clear() {
        Arrays.fill(events,null);
        size=0;
    }

    void update(long serverTick, WeatherImpulse[] snapshot) {
        int valid=0;
        for (int i=0; i<size; ++i) {
            double age=events[i].age(serverTick,0);
            if (age>=0 && age<SECONDS) events[valid++]=events[i];
        }
        Arrays.fill(events,valid,size,null);
        size=valid;
        for (var event:snapshot) remember(event);
    }

    private void remember(WeatherImpulse event) {
        for (int i=0; i<size; ++i) {
            var old=events[i];
            if (old.born()==event.born() && old.x()==event.x() && old.y()==event.y() && old.z()==event.z()) {
                if (event.strength()>old.strength()) events[i]=event;
                return;
            }
        }
        if (size==events.length) {
            System.arraycopy(events,1,events,0,--size);
        }
        events[size++]=event;
    }
}
