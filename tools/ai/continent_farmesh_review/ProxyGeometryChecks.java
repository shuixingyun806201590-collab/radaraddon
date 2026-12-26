package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.Arrays;
import java.util.function.LongFunction;

/** No level or graphics driver. Use the same mapped Minecraft classpath as ObjectLodChecks. */
public final class ProxyGeometryChecks {
    private static int checks;

    private static void check(boolean yes, String label) {
        if (!yes) throw new AssertionError(label);
        checks++;
    }

    private static LongFunction<DhGroundTile> terrain(int h) {
        short[] y = new short[DhGroundTile.LATTICE * DhGroundTile.LATTICE];
        Arrays.fill(y, (short)h);
        return key -> DhGroundTile.keyTier(key) != 1 ? null :
                new DhGroundTile(1, DhGroundTile.keyX(key), DhGroundTile.keyZ(key),
                        (short)63, (short)-64, y, new short[64]);
    }

    public static void main(String[] args) {
        int unknown = Integer.MIN_VALUE;
        var map = terrain(71);
        var city = new DhGroundProxyGeometry(-5000,-9000,true,true,map);
        city.box(-7050,-9100,-7020,-9070,unknown,18,0xab9481,0x58575e);
        city.box(4000,-9100,4020,-9070,unknown,18,1,2);
        city.strip(-7050,-9110,-7000,-9110,unknown,9,0x676767,false);
        city.light(-7035,-9075,unknown+20,0xffaa66,false);
        city.light(4000,-9075,unknown+20,0xffaa66,false);
        city.light(4000,-9075,unknown+20,0xffaa66,true);
        var out = city.finish();
        int[] wall = out[0].words(), points = out[4].words();
        check(wall.length == 28 && points.length == 8,"five faces, two strips, two lights");
        check((short)wall[0] == -2050 && wall[0] >> 16 == -100, "negative xz");
        check((wall[2] >> 16) == 4*90 && (short)wall[2] == 4*69, "ground plus height");
        check(wall[3] == 0x58575e && wall[7] == 0x01ab9481, "roof and wall");
        check(wall[23] >>> 24 == 10 && wall[27] >>> 24 == 10,"road width");
        check(points[2] >> 16 == 4*92 && points[7] >>> 24 == 1, "height sentinel and horizon");

        var coast = new DhGroundProxyGeometry(0,0,true,false,terrain(44));
        coast.box(500,200,510,220,unknown,22,1,2);
        coast.strip(-3000,0,-2936,0,unknown,9,0xbbad8f,false);
        coast.light(2100,0,75,0xffffff,true);
        var water = coast.finish();
        check(water[4] == null && water[0].words().length == 28,"two decks and pier, no sea house or day light");
        check((water[0].words()[2] >> 16) > 4*66, "elevated crossing");
        var empty = new DhGroundProxyGeometry(0,0,true,true, key -> null);
        empty.box(-500,200,-480,220,120,22,1,2);
        empty.strip(-3000,0,-2936,0,79,9,0xbbad8f,true);
        empty.light(2000,0,75,0xffffff,true);
        check(empty.missing && Arrays.stream(empty.finish()).allMatch(v -> v == null),"no invented ground");

        var stress = new DhGroundProxyGeometry(0,0,true,true,map);
        for (int i=0; i<9000; i++) {
            stress.box(900+i%5000,30,921+i%5000,45,unknown,12,0xaba59c,0x645e5e);
            stress.light(4000,800,90,0xffaa66,false);
        }
        int bytes = 0;
        for (var part : stress.finish()) {
            check(part.bytes() <= 128*1024,"page limit");
            bytes += part.bytes();
        }
        check(bytes <= 576*1024 && bytes > 575*1024, "live proxy data cap");
        System.out.println("PASS proxy geometry " + checks + " checks, max fixture " + bytes + " bytes");
    }
}
