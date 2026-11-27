import com.yourname.radaraddon.munition.runtime.MunitionPresentationPolicy;
import com.yourname.radaraddon.weaponecho.*;
import java.util.UUID;

public final class HseVisPolicyChecks {
    private static int checks;
    private static void check(boolean result,String name){if(!result)throw new AssertionError(name);checks++;}
    public static void main(String[] args){
        for(int mask=0;mask<8;mask++){
            boolean on=(mask&1)!=0,off=(mask&2)!=0,def=(mask&4)!=0;
            check(MunitionPresentationPolicy.enabled(on,off,def)==((mask&1)!=0||mask==4),"saved default "+mask);
        }
        for(boolean loaded:new boolean[]{false,true}){
            for(double d:new double[]{0,1,4095,4096,4097,9216,250000,2250000})
                check(MunitionPresentationPolicy.detachedFx(d,loaded)==(!loaded||d>4096),"visibility threshold");
            for(double d:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY})
                check(!MunitionPresentationPolicy.detachedFx(d,loaded),"invalid distance");
        }
        for(boolean nativePresent:new boolean[]{false,true})for(boolean logical:new boolean[]{false,true}){
            for(long since:new long[]{0,1,9,10,11,60,Long.MAX_VALUE})
                check(WeaponEchoPolicy.wantsEcho(nativePresent,logical,since)==(!nativePresent&&!logical&&since>=10),"tracking hysteresis");
            check(WeaponEchoPolicy.nativeDraw(nativePresent,logical)==(nativePresent||logical),"one renderer");
        }
        for(long age:new long[]{0,1,59,60,61,100})check(WeaponEchoPolicy.expired(age)==(age>60),"expiration");
        check(WeaponEchoPolicy.fraction(-10,0,10)==0,"clamp before");
        check(WeaponEchoPolicy.fraction(5,0,10)==.5,"interpolate");
        check(WeaponEchoPolicy.fraction(20,0,10)==1,"clamp after");
        check(WeaponEchoPolicy.fraction(0,5,5)==1,"same tick");
        check(WeaponEchoPolicy.MAX_ACTIVE==2048&&WeaponEchoPolicy.MAX_BATCH==64&&WeaponEchoPolicy.MAX_PROXIES==128,"limits");
        UUID id=new UUID(0,1);
        for(byte f=0;f<8;f++)check(new WeaponEchoRow(id,1,0,0,0,1,2,3,4,5,f).valid()==(f<=1),"flags");
        check(!new WeaponEchoRow(null,1,0,0,0,1,2,3,4,5,(byte)0).valid(),"null id");
        check(!new WeaponEchoRow(id,-1,0,0,0,1,2,3,4,5,(byte)0).valid(),"negative type");
        for(double x:new double[]{Double.NaN,Double.POSITIVE_INFINITY,3e7+1,-3e7-1})
            check(!new WeaponEchoRow(id,1,x,0,0,1,2,3,4,5,(byte)0).valid(),"invalid x");
        check(!new WeaponEchoRow(id,1,0,0,0,Float.NaN,2,3,4,5,(byte)0).valid(),"invalid velocity");
        check(!new WeaponEchoRow(id,1,0,0,0,1,2,3,4,Float.POSITIVE_INFINITY,(byte)0).valid(),"invalid angle");
        System.out.println("HSE-VIS policy: "+checks+" assertions passed");
    }
}
