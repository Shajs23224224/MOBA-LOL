package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Color-component minimap interpreter. Coordinates are normalized MAP coordinates, never tap targets.
 * The map is trusted only when multiple team markers are present. No visible self marker means no map direction.
 */
final class MiniMapVision {
    record Component(int x,int y,int width,int height,int area,int centerX,int centerY,double rim,double core,int sectors){}
    static boolean safeSpawn(List<MatchPolicy.Control> map){
        var self=MatchPolicy.get(map,"MAP_SELF");var ally=MatchPolicy.get(map,"MAP_ALLY_CORE");var enemy=MatchPolicy.get(map,"MAP_ENEMY_CORE");
        return self!=null&&ally!=null&&enemy!=null
            &&Math.hypot(self.x()-ally.x(),self.y()-ally.y())<=150
            &&Math.hypot(ally.x()-enemy.x(),ally.y()-enemy.y())>650
            &&map.stream().noneMatch(c->c.label().startsWith("MAP_ENEMY")&&!c.label().equals("MAP_ENEMY_CORE")
                &&Math.hypot(self.x()-c.x(),self.y()-c.y())<220);
    }
    private static int color(int p){
        int r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
        if(r>140&&r>g*1.30&&r>b*1.18&&r-g>40)return 1;
        if(g>125&&g>r*1.35&&g>b*1.15)return 3;
        if(b>140&&g>100&&b>r+40&&g>r+38&&b-g<82)return 2;
        return 0;
    }
    private static List<Component> components(byte[] mask,int w,int h,int kind){
        ArrayList<Component> result=new ArrayList<>();int[] queue=new int[w*h];
        boolean[] visited=new boolean[w*h];
        for(int i=0;i<mask.length;i++)if(mask[i]==kind&&!visited[i]){
            int head=0,tail=0,minX=i%w,maxX=minX,minY=i/w,maxY=minY,sumX=0,sumY=0;
            queue[tail++]=i;visited[i]=true;
            while(head<tail){
                int p=queue[head++],x=p%w,y=p/w;sumX+=x;sumY+=y;
                minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    int xx=x+dx,yy=y+dy;if(xx<0||xx>=w||yy<0||yy>=h)continue;
                    int j=yy*w+xx;if(!visited[j]&&mask[j]==kind){visited[j]=true;queue[tail++]=j;}
                }
            }
            if(tail>=4){
                double cx=(minX+maxX)*.5,cy=(minY+maxY)*.5;
                int cw=maxX-minX+1,ch=maxY-minY+1,rim=0,core=0,sectors=0;
                for(int k=0;k<tail;k++){
                    double dx=(queue[k]%w-cx)*2/cw,dy=(queue[k]/w-cy)*2/ch;
                    double d=dx*dx+dy*dy;
                    if(d<.2025)core++;
                    if(d>=.4225&&d<=1.44){
                        rim++;int sector=(int)((Math.atan2(dy,dx)+Math.PI)*12/(2*Math.PI))%12;
                        sectors|=1<<sector;
                    }
                }
                result.add(new Component(sumX/tail,sumY/tail,cw,ch,tail,(int)Math.round(cx),(int)Math.round(cy),
                    (double)rim/tail,(double)core/tail,Integer.bitCount(sectors)));
            }
        }
        return result;
    }
    static List<Control> scan(int[] rgb,int w,int h){
        ArrayList<Control> out=new ArrayList<>();
        if(w<64||h<52||rgb.length!=w*h)return out;
        byte[] mask=new byte[rgb.length];for(int i=0;i<rgb.length;i++)mask[i]=(byte)color(rgb[i]);
        List<Component> red=components(mask,w,h,1),blue=components(mask,w,h,2),green=components(mask,w,h,3);
        int allies=0,hostiles=0;
        for(Component c:blue)if(core(c,w,h)){allies++;out.add(marker("MAP_ALLY_CORE",c,w,h));}
        else if(tower(c,h)){allies++;out.add(marker("MAP_ALLY_STRUCTURE",c,w,h));}
        for(Component c:red)if(core(c,w,h)){hostiles++;out.add(marker("MAP_ENEMY_CORE",c,w,h));}
        else if(tower(c,h)||enemyPortrait(c,h)||partialEnemyPortrait(c,w,h)){
            hostiles++;
            out.add(marker(enemyPortrait(c,h)?"MAP_ENEMY_HERO":partialEnemyPortrait(c,w,h)?"MAP_ENEMY_HERO_HINT":"MAP_ENEMY_STRUCTURE",c,w,h));
        }
        // Components of the large core icon must not become extra nearby turrets.
        ArrayList<Control> cores=new ArrayList<>();for(Control c:out)if(c.label().endsWith("_CORE"))cores.add(c);
        out.removeIf(c->c.label().endsWith("_STRUCTURE")&&cores.stream().anyMatch(k->k.label().contains("ENEMY")==c.label().contains("ENEMY")&&Math.hypot(k.x()-c.x(),k.y()-c.y())<48));
        Control allyCore=get(out,"MAP_ALLY_CORE"),enemyCore=get(out,"MAP_ENEMY_CORE");
        boolean opposingCores=allyCore!=null&&enemyCore!=null&&Math.hypot(allyCore.x()-enemyCore.x(),allyCore.y()-enemyCore.y())>650;
        if((hostiles+allies<4&&!opposingCores)||allies<1||hostiles<1)return Collections.emptyList();
        Component self=null;double quality=-1,second=-1;List<Component> rings=new ArrayList<>();
        for(Component c:green)if((portrait(c,h)||edgePortrait(c,w,h))&&selfRing(c)){
            double ratio=(double)Math.min(c.width,c.height)/Math.max(c.width,c.height);
            double q=ratio*c.area*c.rim*(c.sectors/12.0)*(1-c.core)*(portrait(c,h)?1:.7);
            rings.add(c);if(q>quality){second=quality;quality=q;self=c;}else second=Math.max(second,q);
        }
        if(self!=null&&second<quality*.78){
            Control me=marker("MAP_SELF",self,w,h);
            // Red/blue pixels inside the player's portrait belong to its artwork, not the opposing team.
            double radius=Math.max(self.width()*500.0/w,self.height()*500.0/h);
            // Portrait artwork can itself satisfy the tower glyph geometry. Suppress
            // overlapping fresh map proposals (including structures); an independently
            // observed tower remains in the temporal inventory.
            out.removeIf(c->!c.label().endsWith("_CORE")&&Math.hypot(c.x()-me.x(),c.y()-me.y())<radius+12);
            out.add(me);
        }else if(self!=null){for(Component c:rings)out.add(new Control("MAP_SELF_CANDIDATE",c.centerX()*1000/w,c.centerY()*1000/h,c.area));}
        // Tile costs are soft observations: black/dark rock is expensive, road/base/river are cheaper.
        // Team markers do not become terrain or direct taps.
        for(int gy=0;gy<18;gy++)for(int gx=0;gx<18;gx++){
            int n=0,blocked=0;
            for(int yy=gy*h/18;yy<(gy+1)*h/18;yy+=2)for(int xx=gx*w/18;xx<(gx+1)*w/18;xx+=2){
                int p=rgb[yy*w+xx],r=p>>16&255,g=p>>8&255,b=p&255;
                if(mask[yy*w+xx]!=0)continue;n++;
                if(g<79&&b<96&&r<75)blocked++;
            }
            if(n>=4)out.add(new Control("MAP_TERRAIN",(gx*1000+500)/18,(gy*1000+500)/18,Math.round(100f*blocked/n)));
        }
        // A wave requires at least two compact, nearby colored dots, away from portraits and towers.
        for(int k=1;k<=2;k++){
            List<Component> team=k==1?red:blue;ArrayList<Control> dots=new ArrayList<>();
            for(Component c:team)if(c.width>=2&&c.height>=2&&c.width<=h*.038&&c.height<=h*.038&&c.area>=5&&c.area<h*h*.0011){
                Control d=marker(k==1?"MAP_ENEMY_WAVE":"MAP_ALLY_WAVE",c,w,h);
                boolean near=false;for(Control q:out)if(!q.label().equals("MAP_TERRAIN")&&Math.hypot(q.x()-d.x(),q.y()-d.y())<60)near=true;
                if(!near)dots.add(d);
            }
            for(Control a:dots)for(Control b:dots)if(a!=b&&Math.hypot(a.x()-b.x(),a.y()-b.y())<80){
                out.add(new Control(a.label(),(a.x()+b.x())/2,(a.y()+b.y())/2));break;
            }
        }
        return out;
    }
    /** Bounded, sticky search of plausible top-left HUD viewports. A layout
     * change is marked as an unconfirmed self observation for one frame. */
    static final class HudReader {
        private static final double[][] BOXES={
            {.055,0,.45,.345}, {.015,0,.410,.345}, {.055,.025,.450,.370}, {.025,0,.475,.390}
        };
        private int layout,misses;
        void reset(){layout=misses=0;}
        private static List<Control> crop(int[] rgb,int w,int h,int screenH,int index){
            double[] b=BOXES[index];
            int l=(int)(screenH*b[0]),t=(int)(screenH*b[1]),r=Math.min(w,(int)(screenH*b[2])),bottom=Math.min(h,(int)(screenH*b[3]));
            int cw=r-l,ch=bottom-t;
            if(cw<64||ch<52||l<0||t<0||rgb.length!=w*h)return List.of();
            int[] map=new int[cw*ch];
            for(int y=0;y<ch;y++)System.arraycopy(rgb,(y+t)*w+l,map,y*cw,cw);
            return scan(map,cw,ch);
        }
        private static int quality(List<Control> c){
            if(c.isEmpty())return -1;
            int score=get(c,"MAP_SELF")==null?0:50;
            for(Control m:c)if(m.label().matches("MAP_(ALLY|ENEMY)_(CORE|STRUCTURE)"))score+=3;
            if(MapOrientation.infer(c)!=null)score+=12;
            return score;
        }
        List<Control> read(int[] rgb,int w,int h,int screenH){
            List<Control> result=crop(rgb,w,h,screenH,layout);
            int original=layout;
            if(get(result,"MAP_SELF")!=null)misses=0;
            else if(++misses>=2){
                misses=0;int best=quality(result);
                for(int i=0;i<BOXES.length;i++)if(i!=original){
                    List<Control> option=crop(rgb,w,h,screenH,i);int q=quality(option);
                    if(q>best+8){best=q;result=option;layout=i;}
                }
            }
            if(result.isEmpty())return result;
            var out=new ArrayList<>(result);
            if(layout!=original){
                Control self=get(out,"MAP_SELF");
                if(self!=null){out.remove(self);out.add(new Control("MAP_SELF_CANDIDATE",self.x(),self.y(),self.barWidth()));}
            }
            out.add(new Control("HUD/MAP_LAYOUT",0,0,layout));
            return out;
        }
    }
    private static boolean core(Component c,int w,int h){
        double x=c.x/(double)w,y=c.y/(double)h;
        boolean corner=x>.72&&y<.24||x<.28&&y>.72;
        return corner&&c.width>=h*.08&&c.width<=h*.17&&c.height>=h*.04&&c.height<=h*.09
            &&c.width>=c.height*1.35&&c.area>=h*h*.0018&&c.area<=h*h*.008;
    }
    // A green portrait outline, not a green buff dot or rectangular terrain/UI marker.
    private static boolean selfRing(Component c){return c.rim>=.70&&c.core<=.12&&c.sectors>=8;}
    private static boolean partialEnemyPortrait(Component c,int w,int h){
        // A clipped ring has a high annular fraction but is smaller than a full portrait.
        return (c.centerY-c.height*.5<3||c.centerY+c.height*.5>h-3||
            c.centerX-c.width*.5<3||c.centerX+c.width*.5>w-3)
            &&c.rim>=.68&&c.core<=.14&&c.sectors>=6&&c.width>=h*.04&&c.height>=h*.04
            &&c.width<=h*.14&&c.height<=h*.14&&Math.min(c.width,c.height)>=.65*Math.max(c.width,c.height);
    }
    private static boolean enemyPortrait(Component c,int h){return portrait(c,h)&&c.rim>=.62&&c.core<=.18&&c.sectors>=7;}
    private static boolean tower(Component c,int h){
        return c.width>=h*.032&&c.width<=h*.095&&c.height>=h*.052&&c.height<=h*.105&&
            c.width<=c.height*1.15&&c.area>=h*h*.00065&&c.area<=h*h*.004&&!enemyPortrait(c,h);
    }
    private static boolean edgePortrait(Component c,int w,int h){
        boolean corner=(c.x<w*.16||c.x>w*.84)&&(c.y<h*.16||c.y>h*.84);
        return corner&&c.width>=h*.055&&c.height>=h*.055&&c.width<=h*.17&&c.height<=h*.17&&
            Math.min(c.width,c.height)>=.55*Math.max(c.width,c.height)&&c.area>=h*h*.0017&&c.area<=h*h*.013;
    }
    private static boolean portrait(Component c,int h){
        return c.width>=h*.081&&c.width<=h*.17&&c.height>=h*.081&&c.height<=h*.17&&
            Math.min(c.width,c.height)>=.68*Math.max(c.width,c.height)&&c.area>=h*h*.0024&&c.area<=h*h*.013;
    }
    private static Control marker(String name,Component c,int w,int h){return new Control(name,(name.equals("MAP_SELF")?c.centerX:c.x)*1000/w,(name.equals("MAP_SELF")?c.centerY:c.y)*1000/h,c.area);}
}
