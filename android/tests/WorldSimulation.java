package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;
final class WorldSimulation {
    static final int W=1000;
    static List<Control> frame(double x,double y,int hp,boolean map,boolean terrain,double ex,double ey,int enemyHp,long now,long[] cool,int sig){
        var c=new ArrayList<Control>(List.of(new Control("PLAYER",500,220,40),new Control("JOYSTICK",185,405),new Control("ATTACK",840,410),new Control("HUD/HP_PERCENT",500,220,hp),new Control("HUD/RAGE_PERCENT",500,220,80)));
        for(int i=1;i<=3;i++){
            int sx=700+i*45,sy=470-i*55,ready=now>=cool[i]?100:28;
            c.add(new Control("HUD/DYRROTH_SLOT/"+i,sx,sy,ready));c.add(new Control("HUD/DYRROTH_SIG/"+i,sx,sy,i==2?sig:7));
            if(ready==100)c.add(new Control("HUD/DYRROTH_READY/"+i,sx,sy,100));
        }
        if(map){c.add(new Control("MAP_SELF",(int)x,(int)y,100));c.add(new Control("MAP_ALLY_CORE",170,830));c.add(new Control("MAP_ENEMY_CORE",830,170));if(enemyHp>0)c.add(new Control("MAP_ENEMY_HERO",(int)ex,(int)ey));}
        if(terrain)for(int i=0;i<16;i++){double a=i*Math.PI/8;int dx=(int)(Math.cos(a)*1000),dy=(int)(Math.sin(a)*1000);int score=24;if(x+25*dx/1000<100||x+25*dx/1000>900||y+25*dy/1000<100||y+25*dy/1000>900)score=-65;c.add(new Control("PATH/"+i,dx,dy,score));}
        double dist=Math.hypot(ex-x,ey-y);if(enemyHp>0&&dist<300){int sx=500+(int)((ex-x)*1.0),sy=220+(int)((ey-y)*1.0);c.add(new Control("ENEMY",sx,sy,Math.max(2,enemyHp*40/100)));c.add(new Control("VISION/BAR_CENTER",sx,sy,enemyHp));}
        return c;
    }
    // Synthetic, deterministic world texture: camera scroll by an even number
    // of pixels. It exercises the real scene-motion verifier, not the Android renderer.
    static MotionTrace.Scene scene(double x,double y){
        int w=384,h=192,ox=2*(int)Math.round(x*.15),oy=2*(int)Math.round(y*.15);
        int[] pixels=new int[w*h];
        for(int j=0;j<h;j++)for(int i=0;i<w;i++){
            int z=(i+ox)*73856093^(j+oy)*19349663;z^=z>>>13;z*=1274126177;z^=z>>>16;
            int v=z&255;pixels[j*w+i]=0xff000000|v*0x010101;
        }
        return new MotionTrace.Scene(pixels,w,h,w/2,h/2);
    }
    static double clamp(double v){return Math.max(100,Math.min(900,v));}
    static void run(String label,boolean map,boolean terrain,boolean blocked,boolean fight,boolean stale,int frames){
        var a=new SimulatedAgent();a.lockHero();double x=170,y=830,ex=300,ey=700,path=0;int hp=90,ehp=fight?100:0,swipes=0,skills=0,attacks=0,idle=0,zero=0,first=-1,kill=-1,visible=0,idleRun=0,maxIdle=0,sig=7;long now=2000;long[] cool=new long[4];long nanos=0;Map<String,Integer> actions=new TreeMap<>();
        for(int f=0;f<frames;f++){
            var c=frame(x,y,hp,map,terrain,ex,ey,ehp,now,cool,sig);
            if(get(c,"ENEMY")!=null)visible++;
            a.currentScene=!map&&terrain?scene(x,y):null;
            long start=System.nanoTime();var decision=a.frame(c,now,stale || label.equals("capture_recovery") && f<5 ?1500:25);nanos+=System.nanoTime()-start;
            if(decision==null){idle++;idleRun++;maxIdle=Math.max(maxIdle,idleRun);now+=400;if(f<8)System.out.printf("%s tick=%d WAIT %s%n",label,f,a.message);continue;}
            idleRun=0;if(first<0)first=f;String arm=decision.arm();actions.merge(arm,1,Integer::sum);
            var m=decision.move();double oldX=x,oldY=y;long duration=m.duration();
            if(SimulatedAgent.isStick(decision)){
                swipes++;
                boolean wrongProfile=label.equals("profile_recovery")&&!a.gestureBackend.continuous()&&a.gestureBackend.profile()!=1;
                if(!blocked && !(label.equals("gesture_recovery") && f<6) && !wrongProfile){x=clamp(x+m.dx()*duration*.075);y=clamp(y+m.dy()*duration*.075);}
                if(Math.hypot(x-oldX,y-oldY)<1)zero++;
            }else if(arm.equals("attack")){
                attacks++;if(ehp>0&&Math.hypot(ex-x,ey-y)<=160)ehp=Math.max(0,ehp-8);
            }else if(arm.startsWith("skill")){
                skills++;int slot=arm.startsWith("skill1")?1:arm.startsWith("skill2")?2:3;double d=Math.hypot(ex-x,ey-y);
                if(arm.equals("skill2")&&ehp>0&&d<180){
                    x=clamp(x+(ex-x)*.50);y=clamp(y+(ey-y)*.50);ehp=Math.max(0,ehp-10);sig=112;cool[2]=now;
                }else if(arm.equals("skill2b")&&ehp>0&&d<165){ehp=Math.max(0,ehp-18);cool[2]=now+5000;sig=7;}
                else if(slot==1&&ehp>0&&d<160){ehp=Math.max(0,ehp-15);cool[1]=now+3000;}
                else if(slot==3&&ehp>0&&d<140){ehp=Math.max(0,ehp-25);cool[3]=now+9000;}
                else if(arm.equals("skill2travel")){x=clamp(x+m.dx()*80);y=clamp(y+m.dy()*80);cool[2]=now+5000;}
            }
            if(fight&&ehp==0&&kill<0)kill=f;
            path+=Math.hypot(x-oldX,y-oldY);
            a.complete(now+duration,!blocked);if(f<8||fight&&f<20)System.out.printf("%s tick=%d %s (%+.2f,%+.2f) %dms position=(%.1f,%.1f) enemy=%d%n",label,f,arm,m.dx(),m.dy(),duration,x,y,ehp);
            now+=Math.max(400,duration+50);
        }
        if(label.equals("no_map_or_terrain")&&(idle!=0||swipes!=frames||skills!=0||attacks!=0))throw new AssertionError("HUD-only movement regressed");
        if(label.equals("no_map_or_terrain")&&(Math.hypot(x-170,y-830)<.60*path||a.motionTrace.verified()!=0||a.learner.brain.learning.verified()!=0))
            throw new AssertionError("closed-loop wandering or credit without observations");
        if(label.equals("stale_frame")&&idle!=frames)throw new AssertionError("stale frame touch");
        if(label.equals("capture_recovery")&&first!=5)throw new AssertionError("capture recovery");
        if(label.equals("profile_recovery")&&(zero<2||a.motionTrace.verified()==0))throw new AssertionError("alternate gesture profile did not unblock simulated driver");
        if(label.equals("profile_recovery")&&!a.gestureBackend.continuous())throw new AssertionError("did not retain the working profile");
        if(label.equals("gesture_no_displacement")&&a.motionTrace.verified()!=0)throw new AssertionError("false displacement");
        if(label.equals("combat_1v1")&&(kill<0||attacks==0||skills==0))throw new AssertionError("combat regression");
        if(label.equals("spawn_mapless")&&a.motionTrace.verified()==0)throw new AssertionError("scene displacement not verified");
        System.out.printf(Locale.ROOT,"RESULT %s frames=%d first=%d moves=%d basic=%d skills=%d idle=%d consecutiveIdle=%d noDisplacement=%d path=%.1f net=%.1f enemyHp=%d killTick=%d visible=%d verified=%d stationary=%d learned=%d computeMeanMs=%.3f actions=%s%n",label,frames,first,swipes,attacks,skills,idle,maxIdle,zero,path,Math.hypot(x-170,y-830),ehp,kill,visible,a.motionTrace.verified(),a.motionTrace.stationary(),a.learner.brain.learning.verified(),nanos/1e6/frames,actions);
    }
    static List<Control> middle(int hp,boolean enemy){
        return frame(500,500,hp,true,true,600,500,enemy?90:0,2000,new long[4],7);
    }
    static void check(boolean pass,String why){if(!pass)throw new AssertionError(why);}
    static void defensiveDecisions(){
        var a=new SimulatedAgent();a.lockHero();
        for(int i=0;i<4;i++){
            var low=middle(i==2?25:18,false);
            if(i==3){
                low.removeIf(c->c.label().equals("HUD/HP_PERCENT"));
                low.add(new Control("HUD/HP_UNKNOWN",500,220));
            }
            long t=2000+i*550;
            var m=a.frame(low,t,25);
            check(m!=null&&m.arm().equals("moveBack")&&m.move().dy()>m.move().dx(),"low HP must move toward allied core");
            a.complete(t+m.move().duration(),true);
        }
        var healthy=a.frame(middle(85,true),4200,25);
        check(!a.learner.tactics.defensive(4200)&&healthy!=null&&!healthy.arm().equals("moveBack"),"healthy re-engagement");
        var missing=middle(70,false);missing.removeIf(c->c.label().equals("PLAYER"));
        check(a.frame(missing,4800,25)==null,"missing hero stops normal movement");
        check(a.frame(middle(0,true),5400,25)==null,"no input on zero HP");
        var b=new SimulatedAgent();b.lockHero();
        var pressure=middle(40,true);pressure.add(new Control("ENEMY HERO",616,153,26));
        var out=b.frame(pressure,2000,25);
        check(out!=null&&out.arm().equals("moveBack")&&out.move().dx()<0,"disengage from two enemies");
        b.complete(2300,true);
        var escape=b.frame(pressure,2600,25);
        check(escape!=null&&escape.arm().equals("skill2escape")&&escape.move().dx()<0,"confirmed clear dash away");
        b.complete(2740,true);
        check(b.frame(pressure,3200,25).arm().equals("moveBack"),"do not repeat escape on cooldown");
        var blocked=middle(18,true);
        blocked.removeIf(c->c.label().startsWith("PATH/"));
        blocked.add(new Control("PATH/0",1000,0,35));
        blocked.add(new Control("PATH/8",-1000,0,-85));
        check(b.frame(blocked,3800,25)==null,"do not escape into wall or foe");
        var base=frame(170,830,18,true,true,300,710,0,4000,new long[4],7);
        check(b.frame(base,4300,25)==null&&b.frame(base,4850,25)==null,"wait through relocation and recovery at allied core");
        var duplicate=middle(40,true);duplicate.add(new Control("ENEMY HERO",604,222,26));
        var d=new SimulatedAgent();d.lockHero();d.frame(duplicate,2000,25);
        check(!d.learner.tactics.defensive(2000),"duplicate visual evidence cannot create numerical disadvantage");
        var supported=new ArrayList<>(pressure);supported.add(new Control("ALLY HERO",430,230,20));
        d.frame(supported,2550,25);
        check(!d.learner.tactics.defensive(2550),"nearby allied hero counts as support");
        var tower=middle(18,true);tower.add(new Control("ENEMY TURRET",550,220,33));
        var leave=d.frame(tower,3100,25);
        check(leave!=null&&leave.arm().equals("tower/retreat")&&leave.move().dx()<0,"tower exit takes precedence");
        System.out.println("Survival: critical health, transient HP loss, two-on-one, escape cooldown, walls, allied support and tower priority OK");
    }
    static void recallAndMenu(){
        var a=new SimulatedAgent();a.lockHero();
        var c=middle(18,false);
        c.add(new Control("RECALL",507,444));c.add(new Control("HUD/CONTROL/RECALL",507,444,95));
        var walk=a.frame(c,2000,25);a.complete(2000+walk.move().duration(),true);
        var recall=a.frame(c,2550,25);
        check(recall!=null&&recall.arm().equals("hud/recall"),"safe verified recall");
        a.complete(2640,true);
        check(a.frame(middle(27,false),3100,25)==null,"do not interrupt recall during small heal");
        var danger=a.frame(middle(20,true),3600,25);
        check(danger!=null&&danger.arm().equals("moveBack"),"new threat invalidates recall hold");
        var room=List.of(new Control("CLASIFICATORIA",170,20),new Control("COMENZAR JUEGO",380,415));
        var menu=new SimulatedAgent();menu.frame(room,4000,2500);menu.frame(room,4500,2500);
        check(menu.menu==null,"reject stale OCR before dispatch");
        menu.frame(room,5000,25);check(menu.menu==null,"old room cannot corroborate a new observation");menu.frame(room,5500,25);
        check(menu.menu!=null&&menu.menu.name().equals("Buscar partida"),"recover with fresh room observations");
        System.out.println("Recall: uninterrupted when safe, threat cancels. Menu: late OCR rejected and fresh start recovered");
    }
    static void overlayRecovery(){
        var a=new SimulatedAgent();a.lockHero();
        long[] cool=new long[4];
        var battle=frame(170,830,90,true,true,300,700,0,2000,cool,7);
        var first=a.frame(battle,2000,25);
        if(!SimulatedAgent.isStick(first))throw new AssertionError("initial joystick absent");
        a.complete(2000+first.move().duration(),true);
        var overlay=new ArrayList<>(battle);
        overlay.add(new Control("HUD/MODAL_CLOSE_X",910,80));
        if(a.frame(overlay,4000,25)!=null||a.menu!=null)throw new AssertionError("first overlay observation must suspend gameplay");
        if(a.frame(overlay,4400,25)!=null||a.menu==null||!a.menu.name().equals("Cerrar aviso"))throw new AssertionError("confirmed overlay must close before combat");
        if(a.prefetchClears!=2)throw new AssertionError("discard prefetched pre-overlay frames");
        var resumed=a.frame(battle,5000,25);
        if(!SimulatedAgent.isStick(resumed)||!a.lobby.inPlay())throw new AssertionError("resume same battle after dismissal");
        System.out.println("Overlay: confirmed close, stale prefetch discarded, same battle resumed");
    }
    // Optional real capture regression: derive controls from pixels, terrain,
    // map and the actual decision method; never bundle the person's capture.
    static void realCapture(String file)throws Exception{
        var img=javax.imageio.ImageIO.read(new java.io.File(file));
        int sw=img.getWidth(),sh=img.getHeight(),w=384,h=Math.round(w*sh/(float)sw);
        var small=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g=small.createGraphics();g.drawImage(img,0,0,w,h,null);g.dispose();
        int[] px=small.getRGB(0,0,w,h,null,0,w);
        var c=BattleVision.scan(px,w,h,sw,sh);
        Control hero=get(c,"PLAYER");if(hero==null||!HudControls.applyFixed(px,w,h,sw,sh,c))throw new AssertionError("real HUD recognition");
        c.addAll(ThreatVision.scan(px,w,h,sw,sh,hero,c));
        int mw=(int)(sh*.50),mh=(int)(sh*.41);
        c.addAll(new MiniMapVision.HudReader().read(img.getRGB(0,0,mw,mh,null,0,mw),mw,mh,sh));
        c.addAll(Navigation.terrain(px,w,h,hero.x()*w/sw,hero.y()*h/sh+h/8));
        if(!MiniMapVision.safeSpawn(c))throw new AssertionError("real safe spawn");
        var a=new SimulatedAgent();a.lockHero();a.frameWidth=sw;a.frameHeight=sh;
        var action=a.frame(c,2000,25);
        if(!SimulatedAgent.isStick(action)||action.move().control().x()!=Math.round(sw*303f/1536)||action.move().duration()<400)
            throw new AssertionError("real capture did not produce sustained joystick: "+action);
        System.out.println("Real screenshot: "+action.move());
    }
    // Optional private input: home, room, queue, found, then optionally
    // the unselected roster and Dyrroth preview. Do not inject OCR.
    static void lobbyCaptures(String[] args)throws Exception{
        check(args.length==5||args.length==7,"--lobby requires four or six capture paths");
        String[] expected={"Abrir Clasificatoria","Buscar partida",null,"Aceptar partida",
            "Seleccionar Dyrroth","Confirmar Dyrroth"};
        for(int w:new int[]{384,768}){
            var a=new SimulatedAgent();
            for(int i=0;i<args.length-1;i++){
                var img=javax.imageio.ImageIO.read(new java.io.File(args[i+1]));
                int sw=img.getWidth(),sh=img.getHeight(),h=Math.round(w*sh/(float)sw);
                a.frameWidth=sw;a.frameHeight=sh;
                var small=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);
                var g=small.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(img,0,0,w,h,null);g.dispose();
                var px=small.getRGB(0,0,w,h,null,0,w);
                check(LobbyVision.fixedPopup(px,w,h,sw,sh)==null,"false popup");
                var controls=LobbyVision.fixedControls(px,w,h,sw,sh);
                check(!LobbyPolicy.visiblePhase(controls).isEmpty(),"unrecognized frame "+i);
                check(!a.lobby.needsHomeLabel(controls)&&!a.lobby.needsRoomHeader(controls,sw,sh),"unnecessary OCR");
                if(i>=4)check(!LobbyPolicy.draftNeedsText(controls,sw,sh),"roster or preview missed");
                for(int n=0;n<(i==2?8:2);n++){
                    check(a.frame(controls,2000+5000*i+n*550,25)==null,"unexpected combat");
                    String actual=a.menu==null?null:a.menu.name();
                    int tapFrame=(i==3||i==5)?0:1;
                    check(Objects.equals(actual,n==tapFrame?expected[i]:null),"frame "+i+" "+actual+" "+a.message);
                    if(a.menu!=null&&i>=4){
                        Control target=a.menu.control();
                        int x=i==4?1284:1340,y=i==4?131:656;
                        check(Math.hypot(target.x()*1536.0/sw-x,target.y()*691.0/sh-y)<9,"wrong draft position");
                    }
                }
                System.out.println(w+" "+LobbyPolicy.visiblePhase(controls)+" "+expected[i]);
            }
        }
    }
    public static void main(String[] args)throws Exception{
        if(args.length>0&&args[0].equals("--lobby")){lobbyCaptures(args);return;}
        if(args.length>0)realCapture(args[0]);
        overlayRecovery();
        defensiveDecisions();
        recallAndMenu();
        run("spawn_full_map",true,true,false,false,false,50);
        run("spawn_mapless",false,true,false,false,false,50);
        run("combat_1v1",true,true,false,true,false,80);
        run("gesture_no_displacement",true,true,true,false,false,30);
        run("stale_frame",true,true,false,false,true,10);
        run("no_map_or_terrain",false,false,false,false,false,15);
        run("capture_recovery",true,true,false,false,false,20);
        run("gesture_recovery",true,true,false,false,false,20);
        run("profile_recovery",true,true,false,false,false,20);
    }
}

