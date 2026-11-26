import com.yourname.radaraddon.dhground.DhGroundMacroData;
public class MacroCheck {
    static int n;
    static final int NONE=Integer.MIN_VALUE;
    static void check(boolean v){n++;if(!v)throw new AssertionError("case "+n);}
    static int[][] samples(boolean water,int h){int[][] a=new int[5][];for(int i=0;i<5;i++)a[i]=new int[]{h-(water?10:0),water?h:NONE};return a;}
    public static void main(String[] args){
        for(int mask=0;mask<32;mask++){
            int[][] a=samples(false,70);for(int i=0;i<5;i++)if((mask&(1<<i))!=0)a[i][1]=63;
            var p=DhGroundMacroData.classify(-7,4,a,NONE);
            check((p!=null)==(mask==0||mask==31));
            if(p!=null){check(p.water()==(mask==31));check(p.rgba()>>>24==166);check(p.gx()==-7&&p.gz()==4);}
        }
        for(int mask=1;mask<32;mask++){
            int[][] a=samples(true,63);for(int i=0;i<5;i++)if((mask&(1<<i))!=0)a[i]=null;
            check(DhGroundMacroData.classify(0,0,a,NONE)==null);
        }
        for(int delta=0;delta<=1024;delta++)for(boolean w:new boolean[]{false,true}){
            int[][] a=samples(w,63);a[4][w?1:0]+=delta;
            check((DhGroundMacroData.classify(0,0,a,NONE)!=null)==(delta<=(w?8:512)));
        }
        for(int h=-4096;h<=16384;h++)for(boolean wet:new boolean[]{false,true}){
            int p=DhGroundMacroData.encode(h,wet);
            check(DhGroundMacroData.decodeHeight(p)==h);
            check((p>>>24)==166);
            check(((p>>>16)&255)==(wet?166:0));
            check((p&255)<=166&&((p>>>8)&255)<=166);
        }
        var data=new DhGroundMacroData();
        for(int i=0;i<5000;i++){data.put(DhGroundMacroData.classify(i,-i,samples(false,70),NONE));check(data.size()<=4096);}
        check(data.size()==4096);check(!data.contains(0,0));check(data.contains(4999,-4999));
        data.clear();
        for(int x=-70;x<=70;x++)for(int z=-70;z<=70;z++)if((x+z)%11==0)data.put(DhGroundMacroData.classify(x,z,samples(false,70),NONE));
        for(int c=-80;c<=80;c+=10){var r=data.raster(c,-c);int known=0;for(int z=0;z<128;z++)for(int x=0;x<128;x++){int pix=r.rgba()[z*128+x];boolean expected=data.contains(r.gx()+x,r.gz()+z);check((pix!=0)==expected);if(pix!=0)known++;}check(known==r.count());}
        data.clear();check(data.raster(0,0).count()==0);check(DhGroundMacroData.key(-1,0)!=DhGroundMacroData.key(0,-1));
        System.out.println("MacroCheck passed "+n+" assertions");
    }
}
