package nodepreview;

import com.yourname.radaraddon.campaign.NodeDesign;

/** The reviewed TK-017 node layout and the corresponding 70 degree camera pairs. */
public final class NodePreview {
    private NodePreview() {}
    public static final int COUNT = NodeDesign.COUNT;

    private record Site(int x, int z, int eyeX, int eyeY, int eyeZ,
                        int aimX, int aimY, int aimZ) {}
    private static final Site[] SITES = {
        new Site(   0,  -46, -17, 19, 46,  0, 10, 0),
        new Site(-129, -104,  10, 21, 38,  0,  1, 0),
        new Site( 133, -115, -10, 14, 37, -2,  2, 2),
        new Site( 120,  104,  14, 17, 40,  1,  2, 1),
        new Site(-122,  114, -14, 11, 38, -2,  2, 3)
    };

    public static int x(int index) { return SITES[index].x(); }
    public static int z(int index) { return SITES[index].z(); }

    /** Node-relative eye and point of interest. The presentation side is south (+Z). */
    public static int[] camera(int index) {
        Site s = SITES[index];
        return new int[]{s.x + s.eyeX, s.eyeY, s.z + s.eyeZ,
                         s.x + s.aimX, s.aimY, s.z + s.aimZ};
    }

    public static int[] cameraHigh(int index) {
        Site s = SITES[index];
        int height = index == 0 ? 62 : index == 3 ? 51 : 48;
        return new int[]{s.x + (s.eyeX > 0 ? -5 : 5), height, s.z + 24,
                         s.x + (index == 0 ? 4 : 0), index == 0 ? 13 : index == 3 ? 6 : 4, s.z + 2};
    }

    public static int[] core(int index) { return new int[]{x(index), 1, z(index)}; }

    public static void build(int index, NodeDesign.Sink out) {
        Site s = SITES[index];
        NodeDesign.visit(index, (x,y,z,state) -> out.put(x + s.x, y, z + s.z, state));
    }
}
