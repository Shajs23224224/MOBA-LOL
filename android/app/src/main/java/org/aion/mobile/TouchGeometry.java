package org.aion.mobile;

/** Map screenshot space to the accessibility display space, never dp. */
final class TouchGeometry {
    static boolean compatible(int w,int h,int dw,int dh){
        return w>0&&h>0&&dw>0&&dh>0&&(w>=h)==(dw>=dh)
            &&Math.abs((double)w/h/((double)dw/dh)-1)<.08;
    }
    static float map(float v,int source,int destination){
        if(source<=0||destination<=0)return v;
        return Math.max(1,Math.min(destination-2,v*destination/source));
    }
    static boolean startZone(int x,int y,int w,int h){
        return w>0&&h>0&&x>=w*.30&&x<=w*.45&&y>=h*.78&&y<=h*.89;
    }
    static boolean lobbyAllowed(MatchPolicy.Move move,int w,int h,boolean verifiedRoom){
        var c=move.control();String label=c.label();
        if(label.contains("FACEBOOK")||label.contains("VINCULAR")||label.contains("LINK ACCOUNT"))return false;
        if(move.name().equals("Buscar partida"))return startZone(c.x(),c.y(),w,h);
        if(move.name().equals("Aceptar partida"))return c.x()>=w*.30&&c.x()<=w*.70&&c.y()>=h*.20&&c.y()<=h*.915;
        if(verifiedRoom&&!move.name().equals("Cerrar aviso")&&!move.name().equals("Aceptar partida"))return false;
        return true;
    }
}
