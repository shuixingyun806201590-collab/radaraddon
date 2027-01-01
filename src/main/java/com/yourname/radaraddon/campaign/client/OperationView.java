package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import static com.yourname.radaraddon.campaign.OperationRequest.*;

public final class OperationView {
    static CompoundTag atlas=new CompoundTag(),plan=new CompoundTag();
    static long version,rev;
    static String notice="";
    static long until;
    static boolean available;
    private static final Map<Integer,ResourceLocation> tiles=new HashMap<>();
    private static final int[] COLORS={0,0x623c3418,0,0xff655746,0xffbed2c6,0xff88c9f1,0xff7772de,0xff746458};
    private static final int S=OperationGeometry.SIZE;
    private static final int[] SEA={0xff241a0d,0xff42341e,0xff829581,0xff494e38,0xff3c422f,0xff333729,0xff775933};
    private static void release(){
        for(var loc:tiles.values()) Minecraft.getInstance().getTextureManager().release(loc);
        tiles.clear();
    }
    static String cityLabel(CompoundTag c){
        String id="城"+c.getInt("id"),name=c.getString("name");
        return (c.getBoolean("capital")?"★ ":"")+id+(id.equals(name)?"":" "+name);
    }
    static void reset(){
        HallDeskIntel.reset();
        release();atlas=new CompoundTag();plan=new CompoundTag();version=rev=until=0;available=false;
    }
    static void message(String s){notice=s;until=System.currentTimeMillis()+3200;}
    public static void receive(CompoundTag t){
        if(!com.yourname.radaraddon.industry.Industry.ENABLED && (t.contains("industrialPark") || t.contains("minerals"))) return;
        if(t.contains("industrialPark")) { ParkScreen.receive(t.getCompound("industrialPark")); return; }
        if(t.contains("minerals")) { MineralScreen.receive(t.getIntArray("minerals")); return; }
        HallDeskIntel.chartReceived(Minecraft.getInstance().level);
        if(t.contains("atlas")){
            CompoundTag updated=t.getCompound("atlas");
            for(int id:new ArrayList<>(tiles.keySet())){
                CompoundTag previous=id<0?atlas.getCompound("relief"):city(id);
                CompoundTag next=id<0?updated.getCompound("relief"):null;
                for(Tag node:updated.getList("cities",10)){
                    CompoundTag candidate=(CompoundTag)node;
                    if(candidate.getInt("id")==id)next=candidate;
                }
                String field=id<0?"image":"tile";
                if(previous==null||next==null||previous.getBoolean("held")!=next.getBoolean("held")||!Objects.equals(previous.get(field),next.get(field)))
                    Minecraft.getInstance().getTextureManager().release(tiles.remove(id));
            }
            atlas=updated;version=t.getLong("version");
        }
        if(t.contains("plan")) {plan=t.getCompound("plan");rev=t.getLong("rev");}
        if(t.contains("left"))plan.putInt("left",t.getInt("left"));
        available=t.getBoolean("available");
        if(t.contains("msg")) message(t.getString("msg"));
    }
    public static void poll(){CampaignNetwork.operations(new OperationRequest(BlockPos.ZERO,READ,version,rev,0,new int[0],""));}
    static boolean mine(){
        var p=Minecraft.getInstance().player;
        return p!=null&&plan.hasUUID("owner")&&p.getUUID().equals(plan.getUUID("owner"));
    }
    static int target(){return plan.hasUUID("owner")?plan.getInt("target"):-1;}
    static CompoundTag city(int id) {
        for(Tag t:atlas.getList("cities",10)) if(((CompoundTag)t).getInt("id")==id)return (CompoundTag)t;
        return null;
    }
    private static ResourceLocation texture(CompoundTag city) {
        int id=city.getInt("id");
        ResourceLocation old=tiles.get(id);
        if(old!=null)return old;
        byte[] a=city.getByteArray("tile");
        if(a.length!=S*S)return null;
        int[] palette=COLORS.clone();
        if(city.getBoolean("held"))palette[6]=0xffffb36b;
        return upload(id,a,S,palette);
    }
    private static ResourceLocation upload(int id,byte[] a,int size,int[] colors){
        DynamicTexture tex=new DynamicTexture(size,size,true);
        for(int i=0;i<a.length;i++) tex.getPixels().setPixelRGBA(i%size,i/size,colors[a[i]]);
        tex.upload();
        ResourceLocation loc=new ResourceLocation("radaraddon","operations/city_"+id);
        Minecraft.getInstance().getTextureManager().register(loc,tex);
        tiles.put(id,loc);return loc;
    }
    void terrain(GuiGraphics g){
        CompoundTag t=atlas.getCompound("relief");
        int n=OperationGeometry.RELIEF;
        if(!t.contains("image")||v.pxPerBlock>.6)return;
        ResourceLocation loc=tiles.get(-1);
        if(loc==null){
            byte[] img=t.getByteArray("image");
            if(img.length!=n*n)return;
            loc=upload(-1,img,n,SEA);
        }
        int a=sx(t.getDouble("x")),b=sy(t.getDouble("z"));
        float opacity=(float)Math.min(1,Math.max(0,(.6-v.pxPerBlock)/.5));
        GuiShaderSafeMesh.blitTint(g,loc,a,b,(float)(t.getDouble("w")*v.pxPerBlock),
            (float)(t.getDouble("h")*v.pxPerBlock),0,0,1,1,1,1,1,opacity);
        g.flush();
    }
    final int x,y,w,h;
    final WorldMapView v;
    public OperationView(WorldMapView v,int x,int y,int w,int h){this.v=v;this.x=x;this.y=y;this.w=w;this.h=h;}
    int sx(double a){return x+(int)Math.round(w*.5+(a-v.camX)*v.pxPerBlock);}
    int sy(double b){return y+(int)Math.round(h*.5+(b-v.camZ)*v.pxPerBlock);}
    int wx(double a){return (int)Math.round(v.camX+(a-x-w*.5)/v.pxPerBlock);}
    int wz(double b){return (int)Math.round(v.camZ+(b-y-h*.5)/v.pxPerBlock);}
    static void quad(GuiGraphics g,float a,float b,float c,float d,float e,float f,float j,float k,int rgb){
        GuiShaderSafeMesh.quad(GuiShaderSafeMesh.quads(g),g.pose().last().pose(),a,b,c,d,e,f,j,k,
            ((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,(rgb>>>24)/255f);
    }
    void line(GuiGraphics g,double a,double b,double c,double d,int rgb,float width) {
        if(Math.max(a,c)<x-2||Math.min(a,c)>x+w+2||Math.max(b,d)<y-2||Math.min(b,d)>y+h+2)return;
        double len=Math.hypot(c-a,d-b);
        if(len<.01)return;
        float dx=(float)((b-d)*width*.5/len),dy=(float)((c-a)*width*.5/len);
        quad(g,(float)a-dx,(float)b-dy,(float)a+dx,(float)b+dy,(float)c+dx,(float)d+dy,(float)c-dx,(float)d-dy,rgb);
    }
    void trunks(GuiGraphics g) {
        int[] lines=atlas.getCompound("relief").getIntArray("trunks");
        for(int i=0;i+4<lines.length;i+=5) {
            int kind=lines[i+4];
            if(kind==1 && v.pxPerBlock<.1)continue;
            int a=sx(lines[i]),b=sy(lines[i+1]),u=sx(lines[i+2]),w=sy(lines[i+3]);
            if(Math.max(a,u)<x || Math.max(b,w)<y || Math.min(a,u)>x+this.w || Math.min(b,w)>y+h)continue;
            line(g,a,b,u,w,kind>=2?0xffffc581:kind==1?0xcd89b3bd:0xb3edce92,kind>=2?1.9f:1f);
        }
    }
    void path(GuiGraphics g,int[] p,boolean close,int c,float pen) {
        for(int i=close?0:2;i<p.length;i+=2){
            int j=i==0?p.length-2:i-2;
            line(g,sx(p[j]),sy(p[j+1]),sx(p[i]),sy(p[i+1]),c,pen);
        }
    }
    void district(GuiGraphics g,int[] p,boolean held){
        if(p.length<6)return;
        int[] hits=new int[p.length/2];
        int[] xs=new int[hits.length],ys=new int[hits.length];
        int top=y+h,bottom=y;
        for(int i=0;i<hits.length;i++){
            xs[i]=sx(p[i*2]);ys[i]=sy(p[i*2+1]);
            top=Math.min(top,ys[i]);bottom=Math.max(bottom,ys[i]);
        }
        int col=held?0x493881ed:0x35c34142;
        for(int row=Math.max(top,y);row<Math.min(bottom,y+h);row++){
            int count=0;
            for(int i=0,j=ys.length-1;i<ys.length;j=i++) {
                int a=ys[i],b=ys[j];
                if((a>row)==(b>row))continue;
                int left=xs[i];
                hits[count++]=left+(int)Math.round((row+.5-a)*(xs[j]-left)/(b-a));
            }
            Arrays.sort(hits,0,count);
            for(int i=1;i<count;i+=2){
                int a=Math.max(x,hits[i-1]),b=Math.min(x+w,hits[i]);
                if(a<b)quad(g,a,row,a,row+1,b,row+1,b,row,col);
            }
        }
        path(g,p,true,held?0xff71beff:0xffdd7871,1.2f);
    }
    void towns(GuiGraphics g,int selected,boolean names){
        var font=Minecraft.getInstance().font;
        for(Tag node:atlas.getList("cities",10)) {
            CompoundTag t=(CompoundTag)node;
            int id=t.getInt("id"),a=sx(t.getInt("x")),b=sy(t.getInt("z"));
            int r=Math.max(5,(int)Math.round(t.getInt("extent")*v.pxPerBlock));
            if(a+r<x||b+r<y||a-r>x+w||b-r>y+h)continue;
            int col=id==target()?0xffffc55c:t.getBoolean("held")?0xff70bcff:0xffff8980;
            ResourceLocation loc=texture(t);
            if(loc!=null)GuiShaderSafeMesh.blit(g,loc,a-r,b-r,2*r,2*r,0,0,1,1);
            if(r>=36&&SiegeClient.siege!=null&&SiegeClient.town==id&&SiegeClient.loops!=null){
                var sectors=SiegeClient.siege.getList("sectors",10);
                for(int i=0;i<Math.min(sectors.size(),SiegeClient.loops.size());i++){
                    int owner=sectors.getCompound(i).getByte("holder");
                    for(int[] loop:SiegeClient.loops.get(i))
                        path(g,loop,true,owner>0?0xff70bcff:owner<0?0xffff8980:0xffeed899,1.4f);
                }
            }
            if(r<12||loc==null) {
                g.fill(a-4,b-4,a+4,b+4,0xff141c20);g.renderOutline(a-4,b-4,8,8,col);
                if(loc!=null)g.fill(a-2,b-2,a+2,b+2,col);
            }
            if(id==selected||id==target()) {
                int q=r>40?(int)(r*.84):r+5;
                for(int i:new int[]{-1,1})for(int j:new int[]{-1,1}){
                    line(g,a+i*q,b+j*q,a+i*(q-5),b+j*q,0xfffbc554,2);
                    line(g,a+i*q,b+j*q,a+i*q,b+j*(q-5),0xfffbc554,2);
                }
            }
            if(names||id==target()){
                String s=cityLabel(t);
                int l=font.width(s)/2,k=b+(r>40?(int)(r*.84):r)+6;
                if(k+10>y+h) k=b-r-15;
                boolean legacy=id==target() && plan.getLong("site")==t.getLong("site") && !plan.getBoolean("bionicRoster");
                boolean hunter=t.contains("site") && CityDefense.forSite(id,t.getLong("site"),legacy).has(CityCorps.BIONIC);
                g.fill(a-l-(hunter?19:3),k-2,a+l+4,k+10,0xe312191e);
                if (hunter) GuiShaderSafeMesh.blit(g,BionicBadge.ICON,a-l-17,k-3,14,14,0,0,1,1);
                g.drawString(font,s,a-l,k,col,false);
            }
        }
    }
    /** One highlighted objective. A disabled depot is a local status, never a second objective. */
    void situation(GuiGraphics g) {
        HallSituation report = HallSituation.current();
        int pulse = (int) (60 + 50 * Math.sin(net.minecraft.Util.getMillis() * .005));
        BlockPos focus = report.focus();
        CompoundTag town = report.town() < 0 ? null : city(report.town());
        if (town != null) focus = new BlockPos(town.getInt("x"), 0, town.getInt("z"));
        if (report.shortage()) {
            int dx = sx(report.depot().getX()), dz = sy(report.depot().getZ());
            if (dx >= x && dx < x+w && dz >= y && dz < y+h) {
                g.fill(dx-5, dz-5, dx+6, dz+6, 0xff253137);
                g.fill(dx-3, dz-3, dx+4, dz+4, (145+pulse)<<24 | 0x00c8d0d4);
                g.drawString(Minecraft.getInstance().font,"缺粮",dx+7,dz+3,0xffd3d9dc,true);
            }
        }
        if (focus == null) return;
        int a = sx(focus.getX()), b = sy(focus.getZ());
        if (a < x || a >= x+w || b < y || b >= y+h) return;
        int col = report.alert() == 2 ? 0xffff7057 : 0xffffc05b;
        int halo = (145+pulse)<<24 | (col & 0xffffff);
        int radius = 11 + pulse/33;
        for (int i=-1; i<=1; i+=2) for (int j=-1; j<=1; j+=2) {
            line(g,a+i*radius,b+j*radius,a+i*(radius-6),b+j*radius,halo,2);
            line(g,a+i*radius,b+j*radius,a+i*radius,b+j*(radius-6),halo,2);
        }
        var font = Minecraft.getInstance().font;
        int half = font.width(report.marker())/2;
        int cx = Math.max(x+half+3,Math.min(x+w-half-4,a));
        int cy = b < y+42 ? b+24 : b-27;
        g.fill(cx-half-3,cy-2,cx+half+4,cy+10,0xed111e1e);
        g.drawString(font,report.marker(),cx-half,cy,col,false);
    }
    void mark(GuiGraphics g,int kind,int[] p,String label,int c) {
        if(p.length<2)return;
        int a=sx(p[0]),b=sy(p[1]);
        if(kind>=LABEL) {
            var font=Minecraft.getInstance().font;
            int width=font.width(label);
            g.fill(a-3,b-3,a+width+3,b+11,kind==STAMP?0xee235542:0xdf0a171c);
            g.drawString(font,label,a,b,c,false);return;
        }
        if(p.length<4)return;
        int j=sx(p[p.length-2]),k=sy(p[p.length-1]);
        if(kind==RING) {
            double r=Math.hypot(j-a,k-b);
            for(int i=0;i<48;i++){
                double t=i*Math.PI/24,u=(i+1)*Math.PI/24;
                line(g,a+r*Math.cos(t),b+r*Math.sin(t),a+r*Math.cos(u),b+r*Math.sin(u),c,1.6f);
            }
        } else if(kind==BOX) {
            line(g,a,b,j,b,c,1.6f);line(g,j,b,j,k,c,1.6f);line(g,j,k,a,k,c,1.6f);line(g,a,k,a,b,c,1.6f);
        } else {
            path(g,p,false,c,kind==ARROW?2.4f:1.6f);
            if(kind==ARROW) {
                int tail=p.length-4;
                while(tail>0 && Math.hypot(j-sx(p[tail]),k-sy(p[tail+1]))<6)tail-=2;
                double angle=Math.atan2(k-sy(p[tail+1]),j-sx(p[tail]));
                for(double t:new double[]{angle-.5,angle+.5})line(g,j,k,j-10*Math.cos(t),k-10*Math.sin(t),c,2.4f);
            }
        }
    }
    void marks(GuiGraphics g){
        for(Tag tag:plan.getList("marks",10)){
            CompoundTag t=(CompoundTag)tag;
            mark(g,t.getInt("kind"),t.getIntArray("points"),t.getString("label"),0xffffd876);
        }
    }
    public void tactical(GuiGraphics g){
        if(target()<0)return;
        towns(g,-1,false); marks(g);g.flush();
    }
}
