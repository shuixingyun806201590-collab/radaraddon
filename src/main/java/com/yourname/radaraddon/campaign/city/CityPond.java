package com.yourname.radaraddon.campaign.city;

public record CityPond(CityPondStatus status, java.util.List<CityPondPos> blocks) {
    public CityPond { blocks = java.util.List.copyOf(blocks); }
}
