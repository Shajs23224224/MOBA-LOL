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
    static float startX(int w){return w*578f/1536;}
    static float startY(int h){return h*575f/691;}
    static boolean freshMenu(MatchPolicy.Move move,long age){
        return age>=0&&age<=(move.name().equals("Cerrar aviso")?3500:2000);
    }
    private static boolean social(String label){
        return label.contains("FACEBOOK")||label.contains("FACE BOOK")||label.contains("VINCULAR")
            ||label.contains("VINCULA TU CUENTA")||label.contains("LINK ACCOUNT")||label.contains("LINK YOUR ACCOUNT");
    }
    static boolean socialConflict(MatchPolicy.Move move,java.util.List<MatchPolicy.Control> controls,int w,int h){
        var c=move.control();
        if(social(c.label()))return true;
        boolean start=move.name().equals("Buscar partida");
        // Check both the observed label and the actual calibrated dispatch point.
        for(var other:controls)if(social(other.label())){
            if(Math.abs(c.x()-other.x())<=w*.07&&Math.abs(c.y()-other.y())<=h*.052)return true;
            if(start&&Math.abs(startX(w)-other.x())<=w*.07&&Math.abs(startY(h)-other.y())<=h*.052)return true;
        }
        return false;
    }
    static boolean lobbyAllowed(MatchPolicy.Move move,int w,int h,boolean verifiedRoom){
        var c=move.control();String label=c.label();
        if(social(label)||w<=0||h<=0||c.x()<=0||c.x()>=w||c.y()<=0||c.y()>=h)return false;
        if(move.name().equals("Buscar partida"))return startZone(c.x(),c.y(),w,h);
        if(move.name().equals("Aceptar partida"))return c.x()>=w*.30&&c.x()<=w*.70&&c.y()>=h*.20&&c.y()<=h*.915;
        if(verifiedRoom&&!move.name().equals("Cerrar aviso")&&!move.name().equals("Aceptar partida"))return false;
        if(label.equals("HUD/DYRROTH_PORTRAIT"))return move.name().equals("Seleccionar Dyrroth")
            &&c.x()>=w*.73&&c.x()<=w*.98&&c.y()>=h*.05&&c.y()<=h*.83;
        if(label.equals("HUD/PROFILE_LOCK"))return move.name().equals("Confirmar Dyrroth")
            &&c.x()>=w*.80&&c.x()<=w*.95&&c.y()>=h*.88&&c.y()<=h*.99;
        return true;
    }
}
