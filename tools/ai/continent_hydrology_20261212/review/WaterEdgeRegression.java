import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import java.io.*;
import java.nio.file.*;
/** Precise wide-channel/lake intersection counterexample discovered by independent cross-section sampling. */
public final class WaterEdgeRegression {
    public static void main(String[] args)throws Exception{
        ContinentGuide guide;
        try(var input=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[0]))))){guide=ContinentGuide.read(input);}
        if(guide==null)throw new AssertionError("unsupported fixture");
        double[] body=new double[6];int x=-11841,z=12718;
        if(!guide.water(x,z,body)||body[0]>=0)throw new AssertionError("missing test-point water");
        int level=(int)body[2],max=0;
        for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}})if(guide.water(x+d[0],z+d[1],body)&&body[0]<0){
            int step=Math.abs(level-(int)body[2]);max=Math.max(max,step);
            System.out.printf("NEIGHBOUR x=%d z=%d centreY=%d neighbourY=%.0f step=%d kind=%.0f%n",x+d[0],z+d[1],level,body[2],step,body[5]);
        }
        if(max>4)throw new AssertionError("Wide river meets lake with unblended "+max+"-block water wall");
    }
}
