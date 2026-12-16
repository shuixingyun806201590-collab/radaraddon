package com.yourname.radaraddon.campaign.soldier;

/** Integer feet coordinates. A stair is indexed by the top of its high half. */
public record RoomStep(int x, int y, int z, int surface, RoomStep previous, int depth, int window) {
    public boolean stair(){return surface>=HouseRooms.STAIR;}
    public int[] cell(){return new int[]{x,y,z};}
    public int[] spot(){return new int[]{x,y,z,HouseRooms.D[window],HouseRooms.D[window+1]};}
}
