package com.yourname.radaraddon.campaign.front;

import java.util.List;

/** One independent placement, with an optional level foundation for a building. */
public record FrontPiece(int part, int stage, boolean level, List<FrontBlock> blocks) {}
