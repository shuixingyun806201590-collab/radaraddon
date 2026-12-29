"""Exercise the real radio symbol primitives, catalogue and clock without launching a client."""
from pathlib import Path
from tempfile import TemporaryDirectory
from subprocess import run

root = Path("src/main/java/com/yourname/radaraddon")
world = root / "client/worldmap"
radio = root / "radionet"
with TemporaryDirectory(dir="build") as d:
    work = Path(d)
    def write(name, source):
        (work / (name + ".java")).write_text(source, encoding="utf8")

    for folder, name in ((world, "RadioNatoSymbology"), (world, "RadioNatoGlyph"),
                         (radio, "RadioMarkSnap"), (radio, "RadioNatoCatalog"),
                         (radio, "RadioNatoType"), (radio, "AirSupportClock")):
        text = (folder / (name + ".java")).read_text(encoding="utf8")
        text = "\n".join(line for line in text.splitlines()
                         if not line.startswith(("package ", "import net.", "import com.")))
        if name == "RadioMarkSnap":
            text = text[:text.index("public void write")] + "}"
        write(name, text)
    menu = (world / "RadioNatoMenu.java").read_text(encoding="utf8")
    def section(start, end):
        return menu[menu.index(start):menu.index(end, menu.index(start))]
    # Keep the real cell bounds, click handling and dial. Substitute network output with a counter.
    write("MenuCheck", "class MenuCheck {\n" +
          section("    private static final int PANEL", "    private static final BlockPos[]") +
          section("    public static boolean click", "    public static void frame") +
          section("    private static void goDial", "    private static void drawDial") +
          menu[menu.index("    // Cell bounds"):menu.rindex("}")] + r"""
    static void close(){open=false;}
    static void goRoot(){stage=ST_ROOT;}
    static boolean empty(int i){return false;}
    static int chosen;
    static void activate(int kind,int arg,byte fn){chosen=arg;}
    static void verify(){
        for(int width:new int[]{320,400,533,800,1280}){
            Minecraft.w=width;Minecraft.h=Math.max(240,width*9/16);
            for(int px:new int[]{0,width/2,width-1})for(int py:new int[]{0,Minecraft.h/2,Minecraft.h-1}){
                clickX=targetX=px;clickY=targetY=py;
                for(int mode:new int[]{ST_AFF,ST_CAT,ST_TYPE,ST_SUMMON,ST_CALL_TO}){
                    stage=mode;open=true;scroll=0;
                    rowN=switch(mode){case ST_AFF->6;case ST_CAT->19;case ST_TYPE->15;case ST_SUMMON->13;default->32;};
                    finishRows();
                    assert x>=4 && y>=4 && x+panelW*scale<=width-3.99 && y+panelH*scale<=Minecraft.h-3.99;
                    boolean[] seen=new boolean[rowN];
                    for(int page=0;page<=scrollMax;page++){
                        for(int i=0;i<rowN;i++){
                            Rect2i c=cells[i];if(c==null)continue;
                            seen[i]=true;
                            assert c.x()>=0 && c.y()>=0 && c.x()+c.w()<=panelW && c.y()+c.h()<=panelH;
                            for(int j=0;j<i;j++){
                                Rect2i b=cells[j];if(b==null)continue;
                                assert c.x()+c.w()<=b.x() || b.x()+b.w()<=c.x() || c.y()+c.h()<=b.y() || b.y()+b.h()<=c.y();
                            }
                            rowArg[i]=i;chosen=-1;
                            click(x+(c.x()+c.w()*.5)*scale,y+(c.y()+c.h()*.5)*scale,0);
                            assert chosen==i;
                        }
                        scroll(x+2,y+2,-1);
                    }
                    for(boolean hit:seen)assert hit;
                }
                markCode=42;open=true;goDial();
                assert barX>=0 && barY>=0 && barX+BAR_W<=width && barY+24<=Minecraft.h;
                RadioNetChannel.sent=0;
                click(dialX-25,dialY+43,0);
                assert selectedHour==7 && open;
                click(barX+60,barY+10,0);assert loadout.equals("jh17-cbu");
                click(barX+100,barY+10,0);assert loadout.equals("noxes-jdam");
                assert RadioNetChannel.sent==0;
                click(barX+180,barY+10,0);
                assert !open && RadioNetChannel.sent==1 && RadioNetChannel.msg.equals("42:7:noxes-jdam");
                open=true;goDial();click(dialX,dialY,0);assert selectedHour==0;
                click(dialX,dialY,1);assert stage==ST_ROOT && RadioNetChannel.sent==1;
            }
        }
    }
}
class BlockPos{static BlockPos ZERO=new BlockPos();}
class Component{}
class Minecraft{
    static int w,h;
    static Minecraft getInstance(){return new Minecraft();}
    Minecraft getWindow(){return this;}
    int getGuiScaledWidth(){return w;}
    int getGuiScaledHeight(){return h;}
}
record Rect2i(int x,int y,int w,int h){
    boolean contains(int a,int b){return a>=x && b>=y && a<x+w && b<y+h;}
}
class RadioNetChannel{
    static int sent;static String msg;
    static void sendToServer(String m){sent++;msg=m;}
}
class RadioNetOpPacket{
    static String supportStrike(BlockPos pos,int id,int hour,String filter){return id+":"+hour+":"+filter;}
}
""")
    write("Check", r"""
import java.util.*;
class RadioCopChrome { static void thickLine(GuiGraphics g,int... a){} }
class Font { int lineHeight=9; int width(String s){return s.length()*6;} }
class GuiGraphics {
    final int[] pixels=new int[41*41];
    final Set<String> labels=new HashSet<>();
    int at(int x,int y){return pixels[41*(20+y)+20+x];}
    void fill(int x,int y,int xx,int yy,int color){
        assert x>=-20 && xx<=21 && y>=-20 && yy<=21;
        for(int j=y;j<yy;j++)for(int i=x;i<xx;i++)pixels[41*(20+j)+20+i]=color;
    }
    void renderOutline(int x,int y,int w,int h,int color){
        fill(x,y,x+w,y+1,color);fill(x,y+h-1,x+w,y+h,color);
        fill(x,y,x+1,y+h,color);fill(x+w-1,y,x+w,y+h,color);
    }
    float tx,ty,s=1;
    GuiGraphics pose(){return this;}
    void pushPose(){}
    void popPose(){tx=ty=0;s=1;}
    void translate(float x,float y,float z){tx=x;ty=y;}
    void scale(float x,float y,float z){s=x;}
    void drawString(Font font,String text,int x,int y,int color,boolean shadow){
        assert !shadow;
        labels.add(text);
        if(x==0 && y==0)fill(Math.round(tx),Math.round(ty),
                Math.round(tx+s*font.width(text)),Math.round(ty+s*font.lineHeight),color);
    }
}
public class Check {
    public static void main(String[] args){
        MenuCheck.verify();
        Font f=new Font();
        int n=0;
        for(byte aff=0;aff<4;aff++)for(int r:new int[]{5,6,9,10,11,14,16,17,18}){
            int col=RadioNatoSymbology.color(aff);
            GuiGraphics frame=new GuiGraphics();
            RadioNatoSymbology.drawFrame(frame,0,0,aff,r);
            assert frame.at(r,0)==col;
            assert frame.at(r,r)==(aff==RadioMarkSnap.AFF_NEUTRAL?col:0);
            if(aff==0)for(int y=-20;y<=20;y++)for(int x=-20;x<=20;x++){
                int d=Math.abs(x)+Math.abs(y);
                assert (frame.at(x,y)!=0)==(d<=r+1);
                assert (frame.at(x,y)==col)==(d==r);
            }
            for(int fn=0;fn<256;fn++){
                GuiGraphics g=new GuiGraphics();
                RadioNatoSymbology.drawSymbol(g,f,0,0,aff,(byte)fn,"??","\uFFFD",r);
                assert !g.labels.contains("??") && !g.labels.contains("\uFFFD");
                if(aff==RadioMarkSnap.AFF_FRIEND && fn==RadioMarkSnap.FN_RW_A){
                    assert g.labels.contains("A") && g.at(0,-r)==col;
                    assert g.at(r,r-1)==col && g.at(-r,r-1)==col && g.at(0,r-1)!=col;
                    for(int y=0;y<r;y++)for(int x=1;x<=r;x++)
                        assert g.at(x,y)==g.at(-x,y);
                    if(r==10){
                        for(int i=1;i<=7;i++)assert g.at(6,i)==col;
                        assert g.at(0,4)==col;
                    }
                }else{
                    for(int i=0;i<g.pixels.length;i++){
                        if(frame.pixels[i]==0 || frame.pixels[i]==col)
                            assert frame.pixels[i]==g.pixels[i] : aff+"/"+fn+" r="+r+" off-frame "+i;
                    }
                }
                if(fn==RadioMarkSnap.FN_TMD || fn==RadioMarkSnap.FN_HIMAD){
                    assert g.labels.isEmpty();
                    if(r>=9 && aff==0)assert g.at(0,fn==RadioMarkSnap.FN_TMD?5:3)==col;
                }
                n++;
            }
        }
        assert RadioNatoSymbology.displayLabel(null).isEmpty();
        assert RadioNatoSymbology.displayLabel("??").isEmpty();
        assert RadioNatoSymbology.displayLabel("RECON").equals("RECON");
        var g=new GuiGraphics();
        RadioNatoSymbology.drawMark(g,f,0,0,new RadioMarkSnap(),14);
        RadioNatoSymbology.drawStation(g,f,0,0,"  ",14);
        assert g.labels.isEmpty();
        RadioNatoSymbology.drawStation(g,f,0,0,"KILO",14);
        assert g.labels.contains("KILO");
        for(var t: RadioNatoCatalog.ALL)assert !RadioMarkSnap.shortCode(t.fn).isBlank():t.zh;
        assert RadioNatoCatalog.cats().length==18;
        String[] codes={"AD","AAA","SAM","H/M","G/M","DIR","TMD"};
        for(int i=0;i<7;i++)assert codes[i].equals(RadioMarkSnap.shortCode((byte)(i+10)));
        for(int h=1;h<=12;h++){
            double a=AirSupportClock.screenAngle(h);
            assert AirSupportClock.hourAt(50*Math.cos(a),50*Math.sin(a),0,0,16,74)==h;
            assert AirSupportClock.bearing(h)==h*30%360;
        }
        assert AirSupportClock.hourAt(0,16,0,0,16,74)==0;
        assert AirSupportClock.hourAt(0,75,0,0,16,74)==-1;
        assert AirSupportClock.accepts("","jh17");
        assert AirSupportClock.accepts(AirSupportClock.JDAM,"noxes-jdam");
        assert !AirSupportClock.accepts(AirSupportClock.JDAM,"jh17-cbu");
        assert AirSupportClock.accepts(AirSupportClock.CLUSTER,"jh17-cbu");
        assert !AirSupportClock.accepts("invalid","invalid");
        System.out.println("PASS menu layouts=225, dial flows=45, symbol cases="+n+", categories=18, codes="+RadioNatoCatalog.ALL.length+", clock=12, loadouts=5");
    }
}
""")
    run(["javac", "-J-Xmx128m", "-encoding", "UTF-8", "-proc:none", "-d", work, *work.glob("*.java")],check=True)
    run(["java", "-Xmx64m", "-ea", "-cp", work, "Check"],check=True)
