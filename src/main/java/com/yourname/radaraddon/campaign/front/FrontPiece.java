package com.yourname.radaraddon.campaign.front;

import java.util.List;

/** One independent placement, with an optional level foundation for a building. */
public record FrontPiece(int part, int stage, boolean level, List<FrontBlock> blocks, FrontPost post) {
    public FrontPiece(int part, int stage, boolean level, List<FrontBlock> blocks) {
        this(part,stage,level,blocks,null);
    }
}
