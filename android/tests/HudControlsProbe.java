package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Synthetic HUD scene: no user screenshots or personal information in repo. */
final class HudControlsProbe {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static void disc(int[] px,int w,int h,int x,int y,int r,int color){
        for(int yy=y-r;yy<=y+r;yy++)for(int xx=x-r;xx<=x+r;xx++){
            if(yy<0||yy>=h||xx<0||xx>=w)continue;
            if(Math.hypot(xx-x,yy-y)<=r)px[yy*w+xx]=color;
        }
    }
    public static void main(String[] args){
        int w=768,h=346;int[] px=new int[w*h];Arrays.fill(px,0xff4d6957);
        disc(px,w,h,157,101,7,0xffbbc7c5);
        disc(px,w,h,390,309,15,0xff568ce9);
        disc(px,w,h,438,309,15,0xff64bc26);
        disc(px,w,h,488,309,15,0xff5ccb43);
        Control player=new Control("PLAYER",778,267,28),stick=new Control("JOYSTICK",302,540),attack=new Control("ATTACK",1280,590);
        List<Control> frame=new ArrayList<>(List.of(player,stick,attack,new Control("HUD/HP_PERCENT",778,267,100),
            new Control("HUD/DYRROTH_SLOT/1",1092,604,83),new Control("HUD/DYRROTH_READY/1",1092,604,83),
            new Control("HUD/DYRROTH_SLOT/2",1164,475,44),new Control("HUD/DYRROTH_SLOT/3",1291,404,39)));
        List<Control> found=HudControls.scan(px,w,h,1536,692,frame);
        check(found.stream().filter(c->c.label().startsWith("HUD/CONTROL/")).count()==9,"nine visually grounded controls");
        check(get(found,"HUD/CONTROL/SKILL_2").barWidth()==0&&get(found,"HUD/CONTROL/SKILL_3").barWidth()==0,"dark abilities not ready");
        check(get(found,"HUD/CONTROL/SKILL_1").barWidth()>0,"ready skill");
        check(Math.abs(get(found,"RECALL").x()-780)<12&&Math.abs(get(found,"RECALL").y()-618)<12,"icon center not caption");
        var missing=frame.stream().filter(c->!c.label().equals("PLAYER")).toList();
        check(HudControls.scan(px,w,h,1536,692,missing).isEmpty(),"no actions when profile isn't confirmed");
        int[] blank=new int[w*h];Arrays.fill(blank,0xff4d6957);
        check(get(HudControls.scan(blank,w,h,1536,692,frame),"REGEN")==null,"no guessed regen coordinates");
        frame.addAll(found);var policy=new HudActionPolicy();
        var state=OnlinePolicy.State.from(frame,1536);
        policy.observe(frame,state,1000);policy.observe(frame,state,1400);
        check(policy.recover(frame,state,1400,false,false,false)==null,"do not heal at full health");
        frame.removeIf(c->c.label().equals("HUD/HP_PERCENT"));frame.add(new Control("HUD/HP_PERCENT",778,267,50));
        state=OnlinePolicy.State.from(frame,1536);
        policy.observe(frame,state,1800);var regen=policy.recover(frame,state,1800,false,false,false);
        check(regen!=null&&regen.arm().equals("hud/regen"),"use regen under health threshold");
        policy.completed(regen,1800,frame);
        check(policy.recover(frame,state,1900,false,false,false)==null,"no repeated resource tap");
        frame.removeIf(c->c.label().equals("HUD/HP_PERCENT"));frame.add(new Control("HUD/HP_PERCENT",778,267,60));
        policy.observe(frame,state,2400);check(policy.status().contains("efectos vistos 1"),"visual outcome counted separately");
        frame.removeIf(c->c.label().equals("HUD/HP_PERCENT"));frame.add(new Control("HUD/HP_PERCENT",778,267,25));
        frame.add(new Control("ENEMY",850,270,32));state=OnlinePolicy.State.from(frame,1536);
        policy.observe(frame,state,2800);policy.observe(frame,state,3200);
        var heal=policy.recover(frame,state,3200,true,false,true);
        check(heal!=null&&heal.arm().equals("hud/revitalize"),"emergency spell, not recall");
        check(policy.map(frame,state,3200,false)==null,"do not expand in combat");
        System.out.println("HUD 0.45: nine controls, unavailable skills, no guessed taps, recovery feedback, safety OK");
    }
}
