package com.yourname.radaraddon.client.hmd;

/** java -ea. Verify the advisory release cues without a level or Forge. */
public final class GroundSightCheck {
    public static void main(String[] args) {
        assert GroundSightMath.release(1,1,0,0,2)==null;
        assert "CCRP NOW".equals(GroundSightMath.release(0,0,2,0,2));
        assert "CCRP 1.0s".equals(GroundSightMath.release(40,0,2,0,2));
        assert "CCRP PAST".equals(GroundSightMath.release(-40,0,2,0,2));
        assert "CCRP ALIGN".equals(GroundSightMath.release(1,9,2,0,2));
        System.out.println("PASS CCRP crossing, alignment and release cues");
    }
}
