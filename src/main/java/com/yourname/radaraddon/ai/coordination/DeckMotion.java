package com.yourname.radaraddon.ai.coordination;

/** Reversible climb. Lift outside the hull before crossing the edge and turning to sit. */
public final class DeckMotion {
    private DeckMotion(){}
    private static float smooth(float t){
        t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);
    }
    public static float lift(float t){return smooth(t/.58f);}
    public static float cross(float t){return smooth((t-.48f)/.36f);}
    public static float turn(float t){return smooth((t-.54f)/.31f);}
    public static float sit(float t){return smooth((t-.77f)/.23f);}
    /** Stand and reach, alternate grips on the line, then absorb the landing. */
    public static void rappel(float[] f,int pelvis,int spine,int[] limbs,int frame,float partial){
        float t=smooth((frame+partial)/14f),land=frame>=100?1:0;
        float swing=(float)Math.sin((frame+partial)*Math.PI/12);
        if(pelvis>=0)f[pelvis*9+1]=-.69f*(1-t)-.24f*land;
        if(spine>=0)f[spine*9+3]=-12*t+34*land;
        for(int i=0;i<6;i++){
            if(limbs[i]<0)continue;
            int j=limbs[i]*9,sign=(i%2==0?1:-1);
            float angle=i<2?42+sign*14*swing+23*land:i<4?-58-sign*19*swing-30*land:143+sign*23*swing-97*land;
            f[j+3]+=(angle-f[j+3])*t;
            f[j+4]=0;f[j+5]=sign*(i>=4?12:8)*t;
        }
    }
    public static void pose(float[] f,int pelvis,int spine,int[] limbs,float t){
        float seated=sit(t),pull=smooth(t/.16f)*(1-smooth((t-.5f)/.3f));
        float step=(float)Math.sin(t*5*Math.PI)*pull;
        if(pelvis>=0){
            int j=pelvis*9;
            f[j+1]=-.69f*seated-.08f*pull;
            f[j+3]=f[j+4]=f[j+5]=0;
        }
        if(spine>=0){int j=spine*9;f[j+3]=16*pull-6*seated;f[j+4]=f[j+5]=0;}
        for(int i=0;i<6;i++){
            if(limbs[i]<0)continue;
            int j=limbs[i]*9,side=i%2==0?1:-1;
            f[j+3]=i<2?99*seated+51*pull+side*step*34:
                i<4?-94*seated-64*pull-side*step*32:27*seated+119*pull-side*step*23;
            f[j+4]=0;
            f[j+5]=side*(i<2?7*seated:i>=4?11*pull+9*seated:0);
        }
    }
}
