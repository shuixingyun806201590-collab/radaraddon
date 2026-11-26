package com.yourname.radaraddon.dhground.client;

/** Pure Java regression check for the projection bound; no Minecraft or GL. */
public final class FarBoundCheck {
    public static void main(String[] args) {
        int cases = 0;
        for (double reach : new double[]{4096, 8192, 16384, 32768, 65536, 98304, 131072, 262144})
            for (int cells : new int[]{16, 32, 48, 64, 128, 256})
                for (int tileCells : new int[]{8, 16})
                for (double radius : new double[]{300000, 3000000, 5000000, 6371000})
                    for (double start : new double[]{0, 512, 8192, 32768, 131072})
                        for (int height = 0; height <= 100000; height += 250) {
                            double curve = DhGroundHighAir.smooth(500,5000,height)/(2*DhGroundHighAir.visualRadius(radius,height));
                            double margin = Math.sqrt(2)*reach*tileCells/cells;
                            double far = DhGroundHighAir.meshFarPlane(reach,height,curve,start,DhGroundHighAir.weight(height),margin);
                            double corner = Math.sqrt(2)*reach + margin;
                            double past = Math.max(0,corner-start);
                            double bound = Math.hypot(corner,height+curve*past*past+4096);
                            if (!Double.isFinite(far) || far < bound || far < reach*1.5)
                                throw new AssertionError("clipping bound");
                            cases++;
                        }
        if (!Double.isFinite(DhGroundHighAir.meshFarPlane(Double.NaN,0,0,0,0,0))) throw new AssertionError("invalid reach");
        System.out.println("FarBoundCheck PASS: " + cases + " scenarios");
    }
}
