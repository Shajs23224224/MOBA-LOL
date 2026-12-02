package org.aion.mobile;

import android.graphics.Bitmap;
import java.util.List;

/** Conservative geometry fallback for landscape HUDs with a left stick and right attack ring. */
final class HudVision {
    private final int[] rgb;
    private final int w,h;
    private HudVision(Bitmap b) {
        w=b.getWidth();h=b.getHeight();rgb=new int[w*h]; b.getPixels(rgb,0,w,0,0,w,h);
    }
    private int luma(int x,int y) {
        int v=rgb[y*w+x];return (3*((v>>16)&255)+6*((v>>8)&255)+(v&255))/10;
    }
    private int[] ring(double left,double right,double top,double bottom,int maxRadius) {
        int best=0; int[] point=null;
        for(int r=Math.max(5,h/24);r<=maxRadius;r+=2){
            int[] xi=new int[20],yi=new int[20],xo=new int[20],yo=new int[20];
            for(int k=0;k<20;k++){
                double a=k*Math.PI/10;
                xi[k]=(int)Math.round((r-2)*Math.cos(a)); yi[k]=(int)Math.round((r-2)*Math.sin(a));
                xo[k]=(int)Math.round((r+1)*Math.cos(a)); yo[k]=(int)Math.round((r+1)*Math.sin(a));
            }
            for(int y=Math.max(r+2,(int)(h*top));y<Math.min(h-r-2,h*bottom);y+=3)
                for(int x=Math.max(r+2,(int)(w*left));x<Math.min(w-r-2,w*right);x+=3){
                    int score=0,pos=0,neg=0;
                    for(int k=0;k<20;k++){
                        int delta=luma(x+xi[k],y+yi[k])-luma(x+xo[k],y+yo[k]);
                        if(delta>14)pos++; if(delta< -14)neg++;
                        score+=Math.min(65,Math.abs(delta));
                    }
                    if(Math.max(pos,neg)>=14 && score>best){ best=score;point=new int[]{x,y}; }
                }
        }
        return point;
    }
    // Scan the action cluster for rings smaller than the primary attack button.
    private void icons(Bitmap source,int[] attack,List<MatchPolicy.Control> out){
        java.util.ArrayList<int[]> peaks=new java.util.ArrayList<>();
        int[] cx={10,7,0,-7,-10,-7,0,7},cy={0,7,10,7,0,-7,-10,-7};
        for(int r=Math.max(9,h/17);r<=h/13;r+=2){
            for(int y=Math.max(r+2,(int)(h*.43));y<Math.min(h-r-2,h*.95);y+=3)
                for(int x=(int)(w*.59);x<Math.min(w-r-2,w*.97);x+=3){
                    if(Math.hypot(x-attack[0],y-attack[1])<h*.13)continue;
                    int up=0,down=0;
                    for(int k=0;k<8;k++){
                        int d=luma(x+cx[k]*(r-1)/10,y+cy[k]*(r-1)/10)
                            -luma(x+cx[k]*(r+2)/10,y+cy[k]*(r+2)/10);
                        if(d>20)up+=Math.min(70,d);
                        if(d< -20)down+=Math.min(70,-d);
                    }
                    int score=Math.max(up,down);
                    int color=rgb[y*w+x],red=(color>>16)&255,green=(color>>8)&255,blue=color&255;
                    boolean yellowUpgrade=red>170&&green>125&&blue<100&&red>green*1.08;
                    if(score>=300&&!yellowUpgrade)peaks.add(new int[]{x,y,r,score});
                }
        }
        peaks.sort((a,b)->Integer.compare(b[3],a[3]));
        java.util.ArrayList<int[]> accepted=new java.util.ArrayList<>();
        for(int[] c:peaks){
            boolean overlaps=false;
            for(int[] prev:accepted)if(Math.hypot(prev[0]-c[0],prev[1]-c[1])<prev[2]+c[2])overlaps=true;
            if(overlaps)continue;
            int[] samples=new int[4];int sum=0;
            for(int k=0;k<4;k++){
                samples[k]=luma(c[0]+cx[2*k]*c[2]/20,c[1]+cy[2*k]*c[2]/20);
                sum+=samples[k];
            }
            int brightness=sum/4,pattern=0;
            for(int k=0;k<4;k++)if(samples[k]>brightness+6)pattern|=1<<k;
            String id="ICON/"+Math.round(c[0]/14f)+"/"+Math.round(18f*c[1]/h)+"/"+pattern;
            out.add(new MatchPolicy.Control(id,c[0]*source.getWidth()/w,c[1]*source.getHeight()/h,brightness));
            accepted.add(c);
            if(accepted.size()==5)break;
        }
    }
    private int[] mobileStickAnchor(Bitmap source){
        int x=(int)(w*.196),y=(int)(h*.782),count=0;
        int left=Math.max(0,x-h/14),right=Math.min(w,x+h/14);
        int top=Math.max(0,y-h/14),bottom=Math.min(h,y+h/14);
        for(int yy=top;yy<bottom;yy+=2)for(int xx=left;xx<right;xx+=2){
            int color=rgb[yy*w+xx],r=(color>>16)&255,g=(color>>8)&255,b=color&255;
            if(g>r*1.35&&b>r*1.35&&Math.abs(g-b)<100)count++;
        }
        return count>=12?new int[]{x,y}:null;
    }
    private int[] sword(){
        // The cyan sword sits below the skill arc. Its asymmetric silhouette is not a ring.
        int n=0,sx=0,sy=0;
        for(int y=(int)(h*.75);y<h*.96;y++)for(int x=(int)(w*.78);x<w*.89;x++){
            int color=rgb[y*w+x],r=(color>>16)&255,g=(color>>8)&255,b=color&255;
            if(g>145 && b>165 && b>r+55 && g>r+45){n++;sx+=x;sy+=y;}
        }
        return n>=w*h*.0009?new int[]{sx/n,sy/n}:null;
    }
    private boolean barPixel(int color,boolean green){
        int r=(color>>16)&255,g=(color>>8)&255,b=color&255;
        return green?g>90 && g>r*1.35 && g>b*1.35:r>110 && r>g*1.6 && r>b*1.4;
    }
    private List<int[]> bars(boolean green,int ax,int ay) {
        List<int[]> found=new java.util.ArrayList<>();
        for(int y=h/7;y<3*h/4;y++) {
            for(int x=w/12;x<11*w/12;){
                int begin=x;
                while(x<11*w/12 && barPixel(rgb[y*w+x],green)) x++;
                int len=x-begin;
                if(len>=8 && len<=w/8) {
                    int cx=(begin+x)/2;
                    if(barPixel(rgb[(y-3)*w+cx],green)||barPixel(rgb[(y+3)*w+cx],green)) continue;
                    int[] same=null;
                    for(int[] b:found)if(Math.abs(b[1]-y)<=4 && Math.abs(b[0]-cx)<=(len+b[2])/2+2){same=b;break;}
                    if(same==null)found.add(new int[]{cx,y,len});
                    else if(len>same[2]){same[0]=cx;same[1]=y;same[2]=len;}
                }
                if(len==0)x++;
            }
        }
        found.sort(java.util.Comparator.comparingDouble(b->Math.hypot(b[0]-ax,b[1]-ay)));
        return found;
    }
    static void add(Bitmap source,List<MatchPolicy.Control> out) {
        if(source.getWidth()<source.getHeight() || source.getWidth()<256) return;
        int h=Math.round(384f*source.getHeight()/source.getWidth());
        if(h<96)return;
        Bitmap b=Bitmap.createScaledBitmap(source,384,h,true);
        try {
            HudVision v=new HudVision(b);
            List<int[]> allies=v.bars(true,192,h/2);
            if(allies.isEmpty())return;
            int[] player=allies.get(0);
            int[] stick=v.ring(.07,.28,.57,.94,Math.max(h/8,(int)(h*.23)));
            int[] attack=v.sword();
            if(attack==null)attack=v.ring(.77,.96,.59,.94,Math.max(h/8,(int)(h*.16)));
            if(stick==null)stick=v.mobileStickAnchor(source);
            if(stick==null || attack==null)return;
            List<int[]> enemies=v.bars(false,player[0],player[1]);
            for(int[] enemy:enemies)out.add(new MatchPolicy.Control("ENEMY",enemy[0]*source.getWidth()/384,enemy[1]*source.getHeight()/h,enemy[2]));
            v.icons(source,attack,out);
            // Direction between friendly and opposing markers on a top-left minimap.
            int green=0,red=0,gx=0,gy=0,rx=0,ry=0;
            for(int y=2;y<h*.23;y++)for(int x=2;x<h*.23;x++){
                int color=v.rgb[y*v.w+x];
                int blue=color&255, g=(color>>8)&255, r=(color>>16)&255;
                if(blue>130 && blue>r*1.6 && g>r*1.3){green++;gx+=x;gy+=y;}
                else if(v.barPixel(color,false)){red++;rx+=x;ry+=y;}
            }
            if(green>=4 && red>=4){
                int dx=rx/red-gx/green,dy=ry/red-gy/green;
                if(Math.hypot(dx,dy)>h*.055)out.add(new MatchPolicy.Control("OBJECTIVE",
                    (player[0]+dx*4)*source.getWidth()/384,(player[1]+dy*4)*source.getHeight()/h));
            }
            String[] names={"PLAYER","JOYSTICK","ATTACK"};
            int[][] pts={player,stick,attack};
            for(int i=0;i<pts.length;i++)if(pts[i]!=null)
                out.add(new MatchPolicy.Control(names[i],pts[i][0]*source.getWidth()/384,pts[i][1]*source.getHeight()/h,pts[i].length==3?pts[i][2]:-1));
        } finally { if(b!=source)b.recycle(); }
    }
}
