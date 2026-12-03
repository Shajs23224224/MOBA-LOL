package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Color-component minimap interpreter. Coordinates are normalized MAP coordinates, never tap targets.
 * The map is trusted only when multiple team markers are present. No visible self marker means no map direction.
 */
final class MiniMapVision {
    record Component(int x,int y,int width,int height,int area,int centerX,int centerY,double rim,double core,int sectors){}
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
        for(Component c:blue)if(tower(c,h)){allies++;out.add(marker("MAP_ALLY_STRUCTURE",c,w,h));}
        for(Component c:red)if(tower(c,h)||enemyPortrait(c,h)){
            hostiles++;
            out.add(marker(enemyPortrait(c,h)?"MAP_ENEMY_HERO":"MAP_ENEMY_STRUCTURE",c,w,h));
        }
        if(hostiles+allies<4||allies<1||hostiles<1)return Collections.emptyList();
        Component self=null;double quality=-1;
        for(Component c:green)if((portrait(c,h)||edgePortrait(c,w,h))&&selfRing(c)){
            double ratio=(double)Math.min(c.width,c.height)/Math.max(c.width,c.height);
            double q=ratio*c.area*c.rim*(c.sectors/12.0)*(1-c.core)*(portrait(c,h)?1:.7);
            if(q>quality){quality=q;self=c;}
        }
        if(self!=null){
            Control me=marker("MAP_SELF",self,w,h);
            // Red/blue pixels inside the player's portrait belong to its artwork, not the opposing team.
            out.removeIf(c->Math.hypot(c.x()-me.x(),c.y()-me.y())<75);
            out.add(me);
        }
        return out;
    }
    // A green portrait outline, not a green buff dot or rectangular terrain/UI marker.
    private static boolean selfRing(Component c){return c.rim>=.70&&c.core<=.12&&c.sectors>=8;}
    private static boolean enemyPortrait(Component c,int h){return portrait(c,h)&&c.rim>=.62&&c.core<=.18&&c.sectors>=7;}
    private static boolean tower(Component c,int h){
        return c.width>=h*.032&&c.width<=h*.095&&c.height>=h*.035&&c.height<=h*.105&&
            c.area>=h*h*.00065&&c.area<=h*h*.004&&!enemyPortrait(c,h);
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
