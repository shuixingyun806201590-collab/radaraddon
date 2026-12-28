package com.yourname.radaraddon.client.screen;
/** Exercise packed vehicle schematics with the real projection pass. No client or GL context required. */
public class BlueprintAssemblyCheck {
    static void check(String id, TechProjection drawing) {
        drawing.draw();
        int[] visible=new int[3];
        for(int i=0;i<3;i++) {
            for(int y=drawing.v[i];y<drawing.v[i]+drawing.h[i];y++)
                for(int x=drawing.u[i];x<drawing.u[i]+drawing.w[i];x++)
                    if ((drawing.pixels[y*TechProjection.WIDTH+x]>>>24)!=0) visible[i]++;
            if(visible[i]<32) throw new AssertionError(id+" empty view "+i);
        }
        System.out.println(id+" "+drawing.faces()+" faces "+java.util.Arrays.toString(visible));
    }
    static void site(int type,int x,int z,int height) throws Exception {
        var drawing=TechBlueprintAssembly.site(type,x,z,height,null);
        check("site"+type+" "+x+"x"+z,drawing);
        if (drawing.length!=16*Math.max(x,z) || drawing.span!=16*Math.min(x,z))
            throw new AssertionError("site dimensions "+type);
    }

    public static void main(String[] args) throws Exception {
        if (TechBlueprintAssembly.vehicle("unmapped")!=null) throw new AssertionError("unexpected vehicle");
        for(String key:"truck ifv8 n54 n90m z90m n1000 ch53 rseji rseji-AGM rseji-aa rseji-rk rseji-tv rseji-kh38 attack fighter il76".split(" "))
            check(key,TechBlueprintAssembly.vehicle(key));
        int[] side={15,9,12,11,15},height={8,5,6,5,8};
        for (int i=0;i<5;i++) {
            site(i,side[i],side[i],height[i]);
            site(i,side[i]+11,side[i]+3,height[i]+2);
            site(i,side[i]+3,side[i]+11,height[i]+2);
        }
    }
}
