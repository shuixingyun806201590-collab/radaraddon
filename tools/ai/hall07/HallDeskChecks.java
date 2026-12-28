package com.yourname.radaraddon.client.screen;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;

import static com.yourname.radaraddon.client.screen.HallDeskHotspot.*;

/** From the project root, run with Java 17, CameraRig, HallCanvas, HallDeskHotspot and HallMilu. */
public final class HallDeskChecks {
    private static final Path ASSETS=Path.of("src/main/resources/assets/radaraddon");
    private static final Path SCREENS=Path.of("src/main/java/com/yourname/radaraddon/client/screen");
    private static final long T=4_000_000_000L; // A long-running client must not wrap at Integer.MAX_VALUE.
    private static final Set<String> PORTRAITS=Set.of("milu_idle","milu_talk","milu_alert_smirk","milu_shadow_serious",
            "milu_yandere_frown","milu_yandere_smile","milu_yandere_gaze","milu_glitch_yandere",
            "milu_yandere_wide","milu_yandere_talk");
    private static final Set<String> CUES=Set.of("power","radar","terminal","map","folder","fax","glitch","alert");

    private static void expect(boolean ok,String reason) {
        if(!ok) throw new AssertionError(reason);
    }

    private static void checkSpeech() {
        var milu=new HallMilu();
        expect(milu.type("",T).isEmpty() && !milu.speaking(T),"initial silence");
        // The middle symbol uses a surrogate pair and must appear as one character.
        String line="战📡报";
        for(int ms=0;ms<=132;ms++) {
            String expected=ms<44 ? "战" : ms<88 ? "战📡" : line;
            expect(milu.type(line,T+ms).equals(expected),"typewriter at "+ms);
            expect(milu.speaking(T+ms)==(ms<132),"speech interval at "+ms);
        }
        expect(milu.type(new String(line),T+1000).equals(line) && !milu.speaking(T+1000),"same line restarted");
        expect(milu.type("正在同步",T+1010).equals("正") && milu.speaking(T+1010),"changed line");
        expect(milu.type("同步完毕",T+1020).equals("同"),"interrupted line");
        expect(milu.type("",T+1021).isEmpty() && !milu.speaking(T+1021),"clear line");
    }

    private static void checkCamera() {
        close(CameraRig.ease(-1),0,0,"ease lower bound");
        close(CameraRig.ease(2),1,0,"ease upper bound");
        // Known point at t=.5 on cubic-bezier(.22,1,.36,1). The input is x(t), not t.
        close(CameraRig.ease(.3425),.875,.000002,"Bezier inversion");
        var rig=new CameraRig();
        expect(!rig.push(null,T) && !rig.push(MILU,T) && !rig.push(RADAR,T) && !rig.active(),"direct actions");
        rig.pull(T);
        expect(!rig.active() && rig.dispatch(T+480)==null,"pull without destination");
        rig.hover(TERMINAL,T);
        close(rig.bracket(T),1,0,"hover opening");
        rig.hover(TERMINAL,T+60);
        expect(rig.bracket(T+60)>0 && rig.bracket(T+60)<1 && rig.bracket(T+120)==0,"hover easing");
        rig.hover(MAP,T+121);
        close(rig.bracket(T+121),1,0,"change hover");
        close(rig.research("a",.1f,T),.1,.00001,"initial progress");
        close(rig.research("a",.9f,T+180),.9-.8/Math.E,.00001,"CRT easing");
        close(rig.research("b",.3f,T+181),.3,.00001,"new research entry");

        for(int[] size:SIZES) {
            var base=HallCanvas.fit(size[0],size[1]);
            checkParallax(base);
            checkDevice(base,FOLDER,.180,.835,2.8);
            checkDevice(base,TERMINAL,.159,.532,4.8);
            checkDevice(base,MAP,.519,.796,2.4);
            checkDevice(base,NEWS,.870,.690,2.6);
        }
        for(var spot:new HallDeskHotspot[]{FOLDER,TERMINAL,MAP,NEWS})
            for(int at:new int[]{0,30,60,240,479}) checkCancel(spot,at);
        var slow=new CameraRig();
        expect(slow.push(MAP,T) && slow.dispatch(T+800)==MAP && slow.dispatch(T+801)==null,
                "frame skip dispatches exactly once");
    }

    private static void checkParallax(HallCanvas base) {
        var rig=new CameraRig();
        int w=base.width(),h=base.height();
        rig.view(base,w/2,h/2,T);
        for(int i=0;i<4;i++) {
            var c=rig.view(base,(i&1)*w,(i>>1)*h,T+(i+1)*100L);
            expect(c.scale()>=base.scale() && c.scale()<=base.scale()*1.006,"bounded mouse pan");
            for(var spot:values()) {
                int x=Math.round(c.x((spot.l+spot.r)/2)),y=Math.round(c.y((spot.t+spot.b)/2));
                expect(x>=0 && x<w && c.hit(x,y)==spot,"parallax picking "+spot+" on "+c);
            }
        }
    }

    private static void checkDevice(HallCanvas base,HallDeskHotspot spot,double cx,double cy,double zoom) {
        var rig=new CameraRig();
        int w=base.width(),h=base.height();
        var wide=rig.view(base,w/2,h/2,T);
        close(wide.scale()/base.scale(),1,.00001,"centred wide");
        expect(rig.push(spot,T) && rig.pushing() && rig.target()==spot,"start push "+spot);
        expect(!rig.push(spot,T+1) && !rig.push(spot==MAP ? NEWS : MAP,T+2),"reject repeated clicks");
        double prev=0;
        for(int ms=0;ms<=480;ms+=16) {
            long now=T+ms;
            if(ms==480) expect(rig.dispatch(now-1)==null && rig.pushing(),"no early dispatch "+spot);
            double k=rig.progress(now);
            expect(k>=prev && k<=1,"monotonic push "+spot);
            prev=k;
            var c=rig.view(base,w/2,h/2,now);
            double scale=wide.scale()+(zoom*base.scale()-wide.scale())*k;
            close(c.scale(),scale,.00001,"zoom interpolation "+spot);
            close(c.x(cx),wide.x(cx)*(1-k)+w*.5*k,.01,"no lateral overshoot "+spot);
            close(c.y(cy),wide.y(cy)*(1-k)+h*.5*k,.01,"no vertical overshoot "+spot);
        }
        expect(rig.dispatch(T+480)==spot && rig.held() && !rig.pushing(),"480 ms dispatch "+spot);
        long back=T+60_000;
        expect(rig.dispatch(back)==null && !rig.push(TERMINAL,back),"held once "+spot);
        var held=rig.view(base,0,0,back);
        close(held.scale()/base.scale(),zoom,.00001,"held zoom "+spot);
        close(held.x(cx),w*.5,.01,"held device x "+spot);
        close(held.y(cy),h*.5,.01,"held device y "+spot);
        expect(held.hit(w*.5,h*.5)==spot && rig.unfold(back)==1,"hold target "+spot);
        rig.pull(back);
        expect(rig.active() && !rig.held() && !rig.pushing() && rig.target()==spot,"return "+spot);
        close(rig.progress(back),1,0,"continuous pull start");
        rig.pull(back+5);
        expect(!rig.push(MAP,back+10) && rig.dispatch(back+100)==null,"no action during return");
        close(rig.progress(back+200),1-CameraRig.ease(.5),.000001,"400 ms pull "+spot);
        for(int ms=0;ms<400;ms+=5) {
            var c=rig.view(base,w/2,h/2,back+ms);
            double k=rig.progress(back+ms);
            close(c.x(cx),wide.x(cx)*(1-k)+w*.5*k,.01,"reverse x drift "+spot);
            close(c.y(cy),wide.y(cy)*(1-k)+h*.5*k,.01,"reverse y drift "+spot);
        }
        rig.view(base,w/2,h/2,back+399);
        expect(rig.active() && rig.unfold(back+399)==0,"pull still active at 399 ms");
        var restored=rig.view(base,w/2,h/2,back+400);
        close(restored.scale(),wide.scale(),.00001,"restored room");
        expect(!rig.active() && rig.target()==null && rig.push(spot,back+401),"ready at 400 ms "+spot);
    }

    private static void checkCancel(HallDeskHotspot spot,int at) {
        var rig=new CameraRig();
        var base=HallCanvas.fit(1920,1080);
        expect(rig.push(spot,T),"start "+spot);
        long cancel=T+at;
        var before=rig.view(base,960,540,cancel);
        double unfold=rig.unfold(cancel);
        rig.pull(cancel);
        var after=rig.view(base,960,540,cancel);
        close(after.left(),before.left(),.001,"no jump on cancel x");
        close(after.top(),before.top(),.001,"no jump on cancel y");
        close(after.scale(),before.scale(),.00001,"no jump on cancel zoom");
        close(rig.unfold(cancel),unfold,.00001,"no jump on cancel "+spot+" at "+at);
        expect(rig.dispatch(cancel+399)==null && !rig.held(),"cancelled dispatch at "+at);
        rig.view(base,960,540,cancel+400);
        expect(!rig.active() && rig.target()==null && rig.dispatch(cancel+500)==null,"cancelled return at "+at);
    }

    private static void checkHotspots() {
        var order=new HallDeskHotspot[]{FOLDER,TERMINAL,MAP,NEWS,RADAR,MILU};
        expect(java.util.Arrays.equals(values(),order),"folder > terminal > map > fax > radar > Milu");
        double[][] boxes={{.088,.755,.275,.915},{.032,.410,.295,.752},{.276,.680,.762,.912},
                {.765,.578,.975,.815},{.765,.088,.962,.438}};
        for(int i=0;i<order.length;i++) {
            var h=order[i];
            expect(h.l>=0 && h.t>=0 && h.r<=1 && h.b<=1 && !h.title.isBlank() && !h.hint.isBlank(),"bounds/hint "+h);
            if(i<boxes.length) {
                double[] b=boxes[i];
                expect(h.l==b[0] && h.t==b[1] && h.r==b[2] && h.b==b[3],"calibrated rectangle "+h);
            }
            double x=(h.l+h.r)/2,y=(h.t+h.b)/2;
            expect(at(h.l,y)==h && at(x,h.t)==h && at(h.r,y)!=h && at(x,h.b)!=h,"half-open edges "+h);
        }
        // The map overlaps the keyboard. Its upper left corner belongs to the terminal.
        expect(at(.276,.680)==TERMINAL && at(.2949,.7519)==TERMINAL,"keyboard over map");
        expect(at(.295,.680)==MAP && at(.276,.752)==MAP,"map immediately beyond keyboard");
        expect(at(.270,.754)==null && at(.270,.755)==FOLDER && at(.275,.800)==null,"folder margins");
        expect(at(.5,HallCanvas.DESK_Y-.0001)==MILU && at(.5,HallCanvas.DESK_Y)==null,"Milu clipped at desk edge");
    }

    private static void close(double actual,double expected,double tolerance,String area) {
        expect(Math.abs(actual-expected)<=tolerance,area+" expected "+expected+", found "+actual);
    }

    private static void checkCalibration() {
        var c=HallCanvas.fit(1920,1080);
        close(c.y(HallCanvas.DESK_Y),718,.1,"portrait cut at desk edge");
        close(c.x(HallCanvas.CRT_L),198,.1,"CRT left");
        close(c.x(HallCanvas.CRT_R),414,.1,"CRT right");
        close(c.y(HallCanvas.CRT_T),487,.1,"CRT top");
        close(c.y(HallCanvas.CRT_B),662,.1,"CRT bottom");
        for(int row=0;row<=8;row++) {
            double v=row/8d;
            close(HallCanvas.mapY(v),.690+.210*v,.00001,"map row");
            for(int col=0;col<=8;col++) {
                double u=col/8d;
                double x=HallCanvas.mapX(u,v);
                close(x,(.350+.305*u)*(1-v)+(.265+.480*u)*v,.00001,"perspective map column");
                // The left edge of the paper runs behind the folder and its narrow margin.
                if(col>0) expect(at(x,HallCanvas.mapY(v))==MAP,"flag outside map at "+u+","+v);
            }
        }
    }

    private static final int[][] SIZES={{320,240},{427,240},{540,960},{854,480},{960,540},{1280,720},
            {1365,767},{1920,1080},{2560,1080},{3840,2160}};
    private static void checkCanvas() {
        checkHotspots();
        checkCalibration();
        for(int[] size:SIZES) {
            int w=size[0],h=size[1];
            var c=HallCanvas.fit(w,h);
            double vw=c.x(1)-c.x(0),vh=c.y(1)-c.y(0);
            expect(c.scale()>0 && c.width()==w && c.height()==h,"invalid viewport "+c);
            close(vw,1920*c.scale(),.001,"room width");
            close(vh,1080*c.scale(),.001,"room height");
            close(vw/vh,16d/9,.00001,"room aspect ratio");
            close(c.x(.5),w*.5,.51,"room center x");
            close(c.y(.5),h*.5,.51,"room center y");
            if(Math.abs(w/(double)h-16d/9)<.003)
                expect(vw>=w-.01 && vh>=h-.01,"cover near 16:9 "+c);
            expect(vw>=w-.51 || vh>=h-.51,"unexpected border on all sides "+c);
            for(var spot:values()) {
                int x=(int)Math.round(c.x((spot.l+spot.r)/2)),y=(int)Math.round(c.y((spot.t+spot.b)/2));
                expect(x>=0 && x<w && y>=20 && y<h-(h<280?19:23) && c.hit(x,y)==spot,"click "+spot+" "+c);
            }
            // Independent artwork landmarks in original 1920 x 1080 pixels.
            anchor(c,300,565,TERMINAL);
            anchor(c,548,754,TERMINAL);
            anchor(c,348,902,FOLDER);
            anchor(c,950,850,MAP);
            anchor(c,1710,762,NEWS);
            anchor(c,1600,283,RADAR);
            anchor(c,960,390,MILU);
            anchor(c,1400,546,null);
            expect(c.hit(w/2d,19)==null && c.hit(c.x(.20),h-(h<280?19:23))==null
                    && c.hit(0,h/2d)==null && c.hit(-1,0)==null,"HUD and margins "+c);
        }
    }

    private static void anchor(HallCanvas c,int x,int y,HallDeskHotspot expected) {
        double sx=c.x(x/1920d),sy=c.y(y/1080d);
        close(sx,c.left()+x*c.scale(),.001,"screen x");
        close(sy,c.top()+y*c.scale(),.001,"screen y");
        expect(c.hit(Math.round(sx),Math.round(sy))==expected,"desk point "+x+","+y+" on "+c);
    }

    private static Set<String> names(Path dir,String suffix) throws IOException {
        var ids=new HashSet<String>();
        if(Files.exists(dir)) try(var paths=Files.walk(dir)) {
            for(Path path:paths.filter(Files::isRegularFile).toList()) {
                String file=dir.relativize(path).toString();
                if(file.endsWith(suffix)) ids.add(file.substring(0,file.length()-suffix.length()));
            }
        }
        return ids;
    }

    private static long checkPortrait(Path path) throws IOException {
        var image=ImageIO.read(path.toFile());
        expect(image!=null && image.getWidth()==768 && image.getHeight()==1024 && image.getColorModel().hasAlpha(),
                "portrait size/alpha "+path);
        int clear=0,ink=0,green=0;
        var crc=new CRC32();
        for(int y=0;y<1024;y++) for(int x=0;x<768;x++) {
            int pixel=image.getRGB(x,y);
            int a=pixel>>>24,r=(pixel>>>16)&255,g=(pixel>>>8)&255,b=pixel&255;
            if(a==0) clear++;
            if(a==255 && g<40) ink++;
            if(a>192 && g>160 && g>r+50 && g>b+20) green++;
            crc.update(a);
            crc.update(r);
            crc.update(g);
            crc.update(b);
        }
        expect(clear>300_000 && ink>300_000 && green>10_000,"transparent surround / dark fill / green lines "+path);
        checkSampling(path);
        return crc.getValue();
    }

    private static void checkSampling(Path path) throws IOException {
        String metadata=Files.readString(Path.of(path+".mcmeta")).replaceAll("\\s+","");
        expect(metadata.contains("\"blur\":true") && metadata.contains("\"clamp\":true"),"sampling "+path);
    }

    private static void checkRoom(Path path) throws IOException {
        var room=ImageIO.read(path.toFile());
        expect(room!=null && room.getWidth()==2720 && room.getHeight()==1530 && !room.getColorModel().hasAlpha(),
                "clean 2720 x 1530 room RGB texture");
        // The clean supplied file must not be replaced by the annotated or pre-composited example.
        var crc=new CRC32();
        crc.update(Files.readAllBytes(path));
        expect(crc.getValue()==0xd62a2f17L,"room must match the supplied high-resolution room_3d.png");
        checkSampling(path);
    }

    private static void checkTextures() throws IOException {
        ImageIO.setUseCache(false);
        Path dir=ASSETS.resolve("textures/gui/company_hall");
        var textures=new HashSet<>(PORTRAITS);
        textures.add("room_3d");
        expect(names(dir,".png").containsAll(textures) && names(dir,".png.mcmeta").containsAll(textures),
                "room and portrait inventory");
        checkRoom(dir.resolve("room_3d.png"));
        var distinct=new HashSet<Long>();
        for(String id:PORTRAITS) expect(distinct.add(checkPortrait(dir.resolve(id+".png"))),"duplicate portrait "+id);
    }

    // Walk the Ogg lacing tables to check for truncated pages and a usable final sample count.
    private static long checkCue(Path path) throws IOException {
        byte[] bytes=Files.readAllBytes(path);
        var data=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int rate=0;
        long samples=0;
        boolean ended=false;
        for(int p=0;p<bytes.length;) {
            expect(!ended && p+27<=bytes.length && data.getInt(p)==0x5367674f,"Ogg header "+path);
            int segments=bytes[p+26]&255;
            int payload=p+27+segments;
            expect(payload<=bytes.length,"Ogg segment table "+path);
            int next=payload;
            for(int i=p+27;i<payload;i++) next+=bytes[i]&255;
            expect(next<=bytes.length,"truncated Ogg "+path);
            if(p==0) {
                expect(next-payload>=30 && data.getInt(payload)==0x726f7601 && data.getInt(payload+3)==0x73696272,
                        "Vorbis identification "+path);
                rate=data.getInt(payload+12);
                expect(bytes[payload+11]==1 && rate>=22050 && rate<=96000,"mono cue/sample rate "+path);
            }
            ended=(bytes[p+5]&4)!=0;
            samples=data.getLong(p+6);
            p=next;
        }
        expect(ended && samples>rate/20 && samples<rate*5,"short complete UI cue "+path);
        var crc=new CRC32();
        crc.update(bytes);
        return crc.getValue();
    }

    private static void checkSounds() throws IOException {
        Path dir=ASSETS.resolve("sounds/hall07");
        expect(names(dir,".ogg").equals(CUES),"cue inventory");
        String catalog=Files.readString(ASSETS.resolve("sounds.json")).replaceAll("\\s+","");
        String audio=Files.readString(SCREENS.resolve("HallAudio.java")).replaceAll("\\s+","");
        String screen=Files.readString(SCREENS.resolve("CompanyHallScreen.java")).replaceAll("\\s+","");
        expect(screen.contains("if(target==HallDeskHotspot.RADAR)returntrue;") && !screen.contains("refreshSituation(")
                && !screen.contains("btnRefresh") && !screen.contains("syncUntil"),"display-only radar and no manual sync");
        expect(!RADAR.hint.contains("点击") && RADAR.hint.contains("自动"),"automatic radar hint");
        String reader=Files.readString(SCREENS.resolve("FieldDispatchScreen.java"));
        expect(!reader.contains("GLFW_KEY_R ") && !reader.contains("按 R") && reader.contains("requestMissing()"),
                "automatic newspaper delivery, no R key");
        var distinct=new HashSet<Long>();
        for(String id:CUES) {
            String key="\"hall07."+id+"\"";
            String name=id.toUpperCase(Locale.ROOT);
            expect(catalog.contains(key+":{\"sounds\":[\"radaraddon:hall07/"+id+"\"]}")
                    && catalog.indexOf(key)==catalog.lastIndexOf(key),"sound mapping "+id);
            expect(audio.contains(name+"(\""+id+"\",") && screen.contains("HallAudio."+name+".play()"),"unused "+id);
            expect(distinct.add(checkCue(dir.resolve(id+".ogg"))),"duplicate audio "+id);
        }
    }

    private static void checkLegacyRemoved() throws IOException {
        expect(names(ASSETS.resolve("textures/gui/hall"),".png").isEmpty(),"old static desk / frames still bundled");
        expect(names(ASSETS.resolve("hall_cutscenes"),".json").isEmpty(),"old storyboards still bundled");
        String art=Files.readString(SCREENS.resolve("HallDeskArt.java")).replaceAll("\\s+","");
        expect(art.contains("\"textures/gui/company_hall/room_3d.png\"")
                && art.contains(".blit(ROOM,0,0,W,H,0f,0f,2720,1530,2720,1530)"),
                "full-resolution 3D room source rectangle");
        expect(!art.contains("voidroom(") && !art.contains("voidtable(")
                && !art.contains(".bezel(") && !art.contains(".trapezoid("),"obsolete wireframe shells");
        expect(!art.contains("声望") && !art.contains("RouletteScreen"),"retired HUD elements");
        for(String file:Set.of("CompanyHallScreen.java","HallDeskArt.java","HallMilu.java","SpriteSheetPlayer.java")) {
            String source=Files.readString(SCREENS.resolve(file));
            expect(!source.contains("textures/gui/hall/") && !source.contains("HallCutscene")
                    && !source.contains("hall_cutscenes/"),"old desk reference in "+file);
            for(String id:PORTRAITS) if(!id.equals("milu_idle") && !id.equals("milu_talk"))
                expect(!source.contains(id),"archived portrait still referenced in "+file);
        }
    }

    public static void main(String[] args) throws IOException {
        checkSpeech();
        checkCamera();
        checkCanvas();
        checkTextures();
        checkSounds();
        checkLegacyRemoved();
        System.out.println("PASS typewriter, 4 camera targets, 480 ms push, single dispatch, hold, cancellation, 400 ms pull, "
                +SIZES.length+" 16:9 projections, 6 hotspots, CRT, map trapezoid, desk clipping, "
                +"2720 x 1530 room, 10 portraits, 8 Vorbis cues, retired effects excluded");
    }
}
