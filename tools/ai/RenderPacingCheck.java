import com.yourname.radaraddon.client.perf.RenderPacing;
import java.util.ArrayDeque;
import java.nio.file.*;

public class RenderPacingCheck {
    public static void main(String[] args) throws Exception {
        boolean off = Boolean.getBoolean("radaraddon.disableRenderPacing");
        RenderPacing.frame(1, true);
        RenderPacing.frame(40_000_001, false);
        assert !RenderPacing.stressed();
        RenderPacing.frame(80_000_001, false);
        assert RenderPacing.stressed() == !off;
        assert RenderPacing.yieldLight(8, 2, 1_250_000) == !off;
        assert !RenderPacing.yieldLight(8, 1, 5_000_000);
        assert !RenderPacing.yieldLight(8, 8, 5_000_000);
        assert !RenderPacing.yieldLight(500, 24, 5_000_000);
        assert !RenderPacing.yieldLight(512, 50, 5_000_000);
        for (int i=1;i<=25;i++) RenderPacing.frame(80_000_001L+i*16_000_000L,false);
        assert !RenderPacing.stressed();
        assert !RenderPacing.yieldLight(8, 2, 2_499_999);
        assert RenderPacing.yieldLight(8, 2, 2_500_000) == !off;
        for (int n : new int[]{1,2,3,10,99,200,511,512,999,1000,3000}) {
            var q = new ArrayDeque<Integer>();
            for (int i=0;i<n;i++) q.add(i);
            int expected=0;
            while (!q.isEmpty()) {
                int size=q.size(), max=size>=1000?size:Math.max(10,size/10);
                for (int i=0;i<max && !q.isEmpty();i++) {
                    if (RenderPacing.yieldLight(size,i,i*2_000_000L)) break;
                    int value=q.remove();
                    assert value==expected++;
                }
                assert q.size()<size;
            }
            assert expected==n;
        }
        long now=1;
        RenderPacing.frame(now,true);
        int total=0, active=0, slow=0, covered=0;
        var lines=Files.readAllLines(Path.of(args[0]));
        for (String line:lines.subList(1,lines.size())) {
            long dt=Math.round(Double.parseDouble(line.split(",",3)[1])*1e6);
            total++;
            if (dt>50_000_000L) slow++;
            if (RenderPacing.stressed()) {
                active++;
                if (dt>50_000_000L) covered++;
            }
            RenderPacing.frame(now+=dt,false);
        }
        System.out.printf("off=%s active=%d/%d covered=%d/%d%n",off,active,total,covered,slow);
    }
}
