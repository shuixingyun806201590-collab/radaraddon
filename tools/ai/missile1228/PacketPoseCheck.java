package com.yourname.radaraddon.munition;
public class PacketPoseCheck {
    public static void main(String[] args) {
        if(!MissilePacketPose.reset(true,100,1,-10) || MissilePacketPose.reset(true,400,4,40)
                || MissilePacketPose.reset(false,4,0,0) || !MissilePacketPose.reset(false,1e12,4,0))
            throw new AssertionError();
        System.out.println("PASS packet position reset");
    }
}
