import com.yourname.radaraddon.testflight.craft.DistressWindow;

public class DistressCheck {
    static int checks;
    static void check(boolean value){if(!value)throw new AssertionError("check "+checks);checks++;}
    public static void main(String[] args){
        for(int start=0;start<128;start++){
            DistressWindow w=new DistressWindow();
            check(!w.sample(start,10000));
            check(!w.sample(start+1,200)); // build edit alone
            w.damage(start+2,0);
            check(w.sample(start+2,4500));
            check(!w.sample(start+2,4501));
            check(!w.sample(start+2,Double.NaN));
            check(!w.sample(start+2,0));
            check(!w.sample(start+12,1));
            w.damage(start+13,.3);
            w.damage(start+13,.1);
            check(!w.sample(start+13,1000));
            // The mass debit and the blocks are observations of the same damage.
            check(!w.sample(start+14,700));
            w.damage(start+20,.15);
            check(w.sample(start+20,700));
            check(!w.sample(start+21,700));
            w.damage(start+22,Double.NaN);
            check(!w.sample(start+22,Double.NaN));
            w.damage(start+23,.75);
            check(w.sample(start+23,Double.NaN));
        }
        System.out.println("PASS "+checks+" damage checks");
    }
}
