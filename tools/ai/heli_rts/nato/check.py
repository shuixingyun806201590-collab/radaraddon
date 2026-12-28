"""Compare actual symbol draw operations to the integrated radio before the air-frame change."""
from pathlib import Path
from tempfile import TemporaryDirectory
from subprocess import run,check_output

root=Path("src/main/java/com/yourname/radaraddon")
drawer=root/"client/worldmap/RadioNatoSymbology.java"
source=drawer.read_text(encoding="utf8")
old=check_output(["git","show","6fb1e57da86a:"+drawer.as_posix()]).decode("utf8")
marks=(root/"radionet/RadioMarkSnap.java").read_text(encoding="utf8")
marks=marks[marks.index("public final class"):marks.index("public void ")]
marks=marks.split("public UUID")[0]
with TemporaryDirectory(dir="build") as d:
    work=Path(d)
    def write(name,s):
        (work/(name+".java")).write_text(s,encoding="utf8")
    write("RadioMarkSnap",marks+"public byte affiliation,function,source;public int code;}")
    for name,s in (("Original",old),("Current",source)):
        write(name,s[s.index("public final class"):].replace("RadioNatoSymbology",name))
    write("Check",r"""
import java.util.*;
class RadioCopChrome {static void thickLine(GuiGraphics g,int... a){}}
class RadioNatoType {String zh;}
class RadioNatoCatalog {static RadioNatoType byFn(byte f){return null;}}
class Font {int width(String s){return s.length()*6;}}
class GuiGraphics {
    List<String> calls=new ArrayList<>();
    Set<String> blue=new HashSet<>();
    void fill(int x,int y,int xx,int yy,int col){
        calls.add(x+","+y+","+xx+","+yy+","+col);
        if(col==Current.COL_FRIEND)
            for(int i=x;i<xx;i++)for(int j=y;j<yy;j++)blue.add(i+","+j);
    }
    void drawString(Font f,String s,int x,int y,int color,boolean shadow){
        calls.add(s+"@"+x+","+y+","+color);
    }
}
public class Check {
    public static void main(String[] a){
        Font f=new Font();
        int n=0;
        for(int aff=0;aff<4;aff++)for(int fn=0;fn<256;fn++)for(int r:new int[]{5,6,9,10,18}){
            GuiGraphics before=new GuiGraphics(),after=new GuiGraphics();
            Original.drawSymbol(before,f,0,0,(byte)aff,(byte)fn,"12","L",r);
            Current.drawSymbol(after,f,0,0,(byte)aff,(byte)fn,"12","L",r);
            if(aff==RadioMarkSnap.AFF_FRIEND && fn==RadioMarkSnap.FN_RW_A){
                assert after.calls.stream().anyMatch(s->s.startsWith("A@") && s.endsWith(","+Current.COL_FRIEND));
                assert after.blue.contains("0,"+(-r));
                assert after.blue.contains(r+","+(r-1)) && after.blue.contains(-r+","+(r-1));
                assert !after.blue.contains("0,"+(r-1));
                for(String dot:after.blue){
                    String[] xy=dot.split(",");
                    assert after.blue.contains(-Integer.parseInt(xy[0])+","+xy[1]):dot;
                }
                if(r==10){
                    for(int i=1;i<=7;i++)assert after.blue.contains("6,"+i);
                    assert after.blue.contains("0,4");
                }
            }else{
                assert before.calls.equals(after.calls):"aff="+aff+" fn="+fn+" r="+r;
                n++;
            }
        }
        System.out.println("PASS unchanged="+n+" friendly gunship=5");
    }
}
""")
    run(["javac","-J-Xmx128m","-J-XX:ActiveProcessorCount=1","-encoding","UTF-8","-proc:none","-d",work,*work.glob("*.java")],check=True)
    run(["java","-Xmx64m","-XX:ActiveProcessorCount=1","-ea","-cp",work,"Check"],check=True)
