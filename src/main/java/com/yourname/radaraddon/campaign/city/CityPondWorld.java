package com.yourname.radaraddon.campaign.city;

public interface CityPondWorld {
    boolean loaded(CityPondPos p);
    boolean inside(CityPondPos p);
    boolean editable(CityPondPos p);
    int fluid(CityPondPos p);
    boolean seal(CityPondPos p);
    boolean water(CityPondPos p);
}
