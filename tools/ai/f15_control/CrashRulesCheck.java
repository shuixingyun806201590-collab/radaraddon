import com.yourname.radaraddon.testflight.craft.CrashRules;
import java.util.UUID;
public class CrashRulesCheck {
    public static void main(String[] args){
        UUID me=new UUID(5,1),other=new UUID(6,1);
        UUID[] cases={null,me,other};
        int count=0;
        for(boolean local:new boolean[]{true,false})for(UUID a:cases)for(UUID b:cases)for(UUID c:cases){
            boolean otherOwner=a==other || b==other || c==other;
            boolean verified=local || a==me || b==me || c==me;
            if(CrashRules.owner(me,local,a,b,c)!=(verified&&!otherOwner))throw new AssertionError();
            count++;
        }
        if(CrashRules.contact(70,Double.NaN,true) || CrashRules.contact(70,69,true)
            || CrashRules.contact(70,70,false) || !CrashRules.contact(70.2,70,true)
            || !CrashRules.contact(68,70,true))throw new AssertionError();
        System.out.println("PASS "+count+" owner checks and 5 contact checks");
    }
}
