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
    /** Blend from the cabin pose to a hanging stance, then flex both knees before release.
     * Local +X leans the chest back, lifts the thighs forward. Hands are solved in SoldierFlourish. */
    public static void rappel(float[] f,int pelvis,int spine,int[] limbs,float line,float brake,float swing){
        if(pelvis>=0) f[pelvis*9+1]=-.69f*(1-line)-.235f*brake;
        if(spine>=0) {
            int j=spine*9;
            f[j+3]+=(24+3*swing-48*brake-f[j+3])*line;
            f[j+5]=3*swing*line;
        }
        for(int i=0;i<4;i++){
            if(limbs[i]<0)continue;
            int j=limbs[i]*9;
            float side=i%2==0?-1:1;
            float angle=i<2?56+side*9*swing-8*brake:-30-side*12*swing-66*brake;
            f[j+3]+=(angle-f[j+3])*line;
            f[j+4]=0;
            f[j+5]+=(side*7-f[j+5])*line;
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
