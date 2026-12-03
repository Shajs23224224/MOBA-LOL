package org.aion.mobile;
import java.io.*;
final class ModelCapacity {
    private ModelCapacity(){}
    static void readExpanded(DataInputStream in,float[] target,int oldIn,int inputs,int oldHidden,int hidden,int outputs)throws IOException{
        java.util.Arrays.fill(target,0);
        for(int j=0;j<oldHidden;j++){int base=j*(inputs+1);for(int i=0;i<oldIn;i++)target[base+i]=AdaptiveBrain.readWeight(in);target[base+inputs]=AdaptiveBrain.readWeight(in);}
        for(int k=0;k<outputs;k++){int base=(inputs+1)*hidden+k*(hidden+1);for(int j=0;j<oldHidden;j++)target[base+j]=AdaptiveBrain.readWeight(in);target[base+hidden]=AdaptiveBrain.readWeight(in);}
    }
    static void readWidened(DataInputStream in,float[] target,int inputs,int oldHidden,int hidden,int outputs)throws IOException{
        float[] old=new float[(inputs+1)*oldHidden+(oldHidden+1)*outputs];
        AdaptiveBrain.read(in,old);widen(old,target,inputs,oldHidden,hidden,outputs);
    }
    static void widen(float[] old,float[] target,int inputs,int oldHidden,int hidden,int outputs){
        int oldOffset=(inputs+1)*oldHidden,offset=(inputs+1)*hidden;
        System.arraycopy(old,0,target,0,oldOffset);
        for(int k=0;k<outputs;k++){
            int a=oldOffset+k*(oldHidden+1),b=offset+k*(hidden+1);
            java.util.Arrays.fill(target,b,b+hidden+1,0);
            System.arraycopy(old,a,target,b,oldHidden);
            target[b+hidden]=old[a+oldHidden];
        }
    }
    static float feature(float[] s,int i){
        if(i<s.length)return s[i];if(i==s.length)return 1;
        int j=i-s.length-1;
        if(j==s.length)return s[1]-s[2];
        return s[j]*(2*s[(j+3)%s.length]-1);
    }
    static void readRows(DataInputStream in,float[] a,int rows,int oldD,int newD)throws IOException{
        java.util.Arrays.fill(a,0);
        for(int r=0;r<rows;r++)for(int j=0;j<oldD;j++)a[r*newD+j]=AdaptiveBrain.readWeight(in);
    }
}
