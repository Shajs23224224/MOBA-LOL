package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Estimate the allied-to-hostile map axis from independent team structures, not a fixed direction. */
final class MapOrientation {
    record Axis(float x,float y,double allyX,double allyY,double enemyX,double enemyY){
        double progress(Control c){return (c.x()-allyX)*x+(c.y()-allyY)*y;}
        double length(){return Math.hypot(enemyX-allyX,enemyY-allyY);}
    }
    static Axis infer(List<Control> controls){
        Control ac=get(controls,"MAP_ALLY_CORE"),ec=get(controls,"MAP_ENEMY_CORE");
        if(ac!=null&&ec!=null){double dx=ec.x()-ac.x(),dy=ec.y()-ac.y(),len=Math.hypot(dx,dy);
            if(len>400)return new Axis((float)(dx/len),(float)(dy/len),ac.x(),ac.y(),ec.x(),ec.y());}
        double ax=0,ay=0,ex=0,ey=0;int a=0,e=0;
        for(Control c:controls)if(c.label().equals("MAP_ALLY_STRUCTURE")||c.label().equals("MAP_ALLY_CORE")){ax+=c.x();ay+=c.y();a++;}
            else if(c.label().equals("MAP_ENEMY_STRUCTURE")||c.label().equals("MAP_ENEMY_CORE")){ex+=c.x();ey+=c.y();e++;}
        if(a<2||e<2)return null;ax/=a;ay/=a;ex/=e;ey/=e;
        double dx=ex-ax,dy=ey-ay,len=Math.hypot(dx,dy);
        if(len<170)return null;return new Axis((float)(dx/len),(float)(dy/len),ax,ay,ex,ey);
    }
    static Control frontier(Axis axis,Control self){
        if(axis==null||self==null)return null;
        // Aim beyond the centre toward hostile territory, not directly into the enemy base.
        double advance=axis.length()*.68;
        int x=(int)Math.round(axis.allyX+axis.x*advance),y=(int)Math.round(axis.allyY+axis.y*advance);
        return new Control("MAP_FRONTIER",Math.max(200,Math.min(800,x)),Math.max(200,Math.min(800,y)));
    }
    static int heading(float x,float y){return Math.floorMod((int)Math.round(Math.atan2(y,x)*8/Math.PI),16);}
    static String terrainKey(Control map,int heading){return "nav/v2/"+Math.max(0,Math.min(9,map.x()/100))+"/"+Math.max(0,Math.min(9,map.y()/100))+"/"+heading;}
}
