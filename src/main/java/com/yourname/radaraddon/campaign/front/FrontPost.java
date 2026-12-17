package com.yourname.radaraddon.campaign.front;

/** Top marker in the plan. X/Z are world coordinates, Y is relative to the level foundation. */
public record FrontPost(int x, int dy, int z, FrontRole role) {}
