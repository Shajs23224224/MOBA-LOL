package org.aion.mobile;
import java.util.*;

/** Raw YOLO detection head decoder. Accepts [1,4+C,N] or [1,N,4+C],
 * or 5+C with objectness. Coordinates explicitly defined by the model bundle. */
final class YoloDecoder {
    record Detection(String label,float confidence,float left,float top,float right,float bottom){
        int x(){return Math.round((left+right)/2);}int y(){return Math.round((top+bottom)/2);}
    }
    static List<Detection> decode(float[] raw,int[] shape,List<String> classes,boolean objectness,boolean normalized,
                                  int inputW,int inputH,int sourceW,int sourceH,float threshold){
        int channels=classes.size()+(objectness?5:4);
        if(shape.length!=3||shape[0]!=1||channels<5||raw.length!=shape[1]*shape[2])
            throw new IllegalArgumentException("YOLO output shape");
        boolean transposed=shape[1]==channels;
        if(!transposed&&shape[2]!=channels)throw new IllegalArgumentException("YOLO classes mismatch");
        int rows=transposed?shape[2]:shape[1];if(rows<1||rows>50000)throw new IllegalArgumentException("YOLO row budget");
        double scale=Math.min(inputW/(double)sourceW,inputH/(double)sourceH);
        int resizedW=Math.round((float)(sourceW*scale)),resizedH=Math.round((float)(sourceH*scale));
        float padX=(inputW-resizedW)/2f,padY=(inputH-resizedH)/2f;
        ArrayList<Detection> candidates=new ArrayList<>();
        int start=objectness?5:4;
        for(int i=0;i<rows;i++){
            float obj=objectness?get(raw,transposed,rows,channels,i,4):1;
            if(!Float.isFinite(obj)||obj<0||obj>1)continue;
            int best=-1;float conf=0;
            for(int j=0;j<classes.size();j++){
                float p=get(raw,transposed,rows,channels,i,start+j)*obj;
                if(Float.isFinite(p)&&p>conf&&p<=1){best=j;conf=p;}
            }
            if(best<0||conf<threshold)continue;
            float x=get(raw,transposed,rows,channels,i,0),y=get(raw,transposed,rows,channels,i,1);
            float w=get(raw,transposed,rows,channels,i,2),h=get(raw,transposed,rows,channels,i,3);
            if(!Float.isFinite(x+y+w+h)||w<=0||h<=0)continue;
            if(normalized){x*=inputW;w*=inputW;y*=inputH;h*=inputH;}
            float left=clamp((float)((x-w/2-padX)/scale),sourceW),right=clamp((float)((x+w/2-padX)/scale),sourceW);
            float top=clamp((float)((y-h/2-padY)/scale),sourceH),bottom=clamp((float)((y+h/2-padY)/scale),sourceH);
            if(right-left<3||bottom-top<3)continue;
            candidates.add(new Detection(classes.get(best),conf,left,top,right,bottom));
        }
        candidates.sort((a,b)->Float.compare(b.confidence,a.confidence));
        ArrayList<Detection> kept=new ArrayList<>();
        for(Detection c:candidates){
            boolean overlap=false;for(Detection k:kept)if(k.label.equals(c.label)&&iou(c,k)>.45){overlap=true;break;}
            if(!overlap)kept.add(c);if(kept.size()>=48)break;
        }
        return kept;
    }
    private static float get(float[] a,boolean t,int n,int c,int row,int channel){return a[t?channel*n+row:row*c+channel];}
    private static float clamp(float a,int n){return Math.max(0,Math.min(n-1,a));}
    static float iou(Detection a,Detection b){
        float x=Math.max(0,Math.min(a.right,b.right)-Math.max(a.left,b.left)),y=Math.max(0,Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top));
        float area=x*y;return area/Math.max(1,(a.right-a.left)*(a.bottom-a.top)+(b.right-b.left)*(b.bottom-b.top)-area);
    }
}
