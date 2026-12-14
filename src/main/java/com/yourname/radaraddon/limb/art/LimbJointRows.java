package com.yourname.radaraddon.limb.art;

/** Column-major affine matrices to three GLSL vec4 rows. UV2.x indexes the body. */
final class LimbJointRows {
    static final int LIMIT=4, STRIDE=12*LimbHingePose.COUNT;
    static void write(float[] rows,int joint,int body,double[] m) {
        int at=joint*STRIDE+body*12;
        for(int r=0;r<3;r++) for(int c=0;c<4;c++) rows[at++]=(float)m[c*4+r];
    }
}
