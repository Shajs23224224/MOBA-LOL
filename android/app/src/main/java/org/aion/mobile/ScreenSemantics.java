package org.aion.mobile;
import java.util.*;
import java.util.regex.*;
import static org.aion.mobile.MatchPolicy.*;

/** Full-screen OCR records all recognized text; only explicit, location-consistent
 * commands become actionable. Numeric HUD observations never become tap targets. */
final class ScreenSemantics {
    record Line(String text,int left,int top,int right,int bottom){
        int x(){return (left+right)/2;}int y(){return (top+bottom)/2;}
    }
    static List<Control> interpret(List<Line> lines,int w,int h){
        ArrayList<Control> out=new ArrayList<>();
        for(Line line:lines){
            String s=normalize(line.text());if(s.isEmpty())continue;
            int x=line.x(),y=line.y();
            if(x<0||x>=w||y<0||y>=h)continue;
            if(s.length()>120)s=s.substring(0,120);
            out.add(new Control("TEXT/"+s,x,y));
            double xx=x/(double)w,yy=y/(double)h;
            if(yy>.67&&xx>.33&&xx<.73){
                if(s.matches("REGRESAR|RECALL|REGRESAR A BASE|RETIRADA"))out.add(new Control("HUD/TEXT/RECALL",x,y));
                if(s.matches("REGEN\\.?|REGENERAR|REGENERATION|RECUPERAR"))out.add(new Control("HUD/TEXT/REGEN",x,y));
            }
            if(s.matches("VIDA BAJA|LOW HEALTH|LOW HP|HP CRITICO"))out.add(new Control("LOW HEALTH",x,y));
            if(yy<.23&&xx>.73&&s.matches("COMPRAR RECOMENDADO|BUY RECOMMENDED|COMPRAR EQUIPO|BUY EQUIPMENT"))
                out.add(new Control("BUY RECOMMENDED",x,y));
            if(yy<.12&&xx>.68){
                Matcher kda=Pattern.compile("^KDA[: ]+([0-9]{1,2})\\s*/\\s*([0-9]{1,2})\\s*/\\s*([0-9]{1,2})$").matcher(s);
                if(kda.matches()){out.add(new Control("HUD/KILLS",x,y,Integer.parseInt(kda.group(1))));out.add(new Control("HUD/DEATHS",x,y,Integer.parseInt(kda.group(2))));out.add(new Control("HUD/ASSISTS",x,y,Integer.parseInt(kda.group(3))));}
            }
            if(yy<.16&&xx<.45){
                Matcher ping=Pattern.compile("^([0-9]{1,4})\\s*MS$").matcher(s);
                if(ping.matches()&&Integer.parseInt(ping.group(1))<=999)out.add(new Control("HUD/PING_MS",x,y,Integer.parseInt(ping.group(1))));
            }
            if(yy<.30){
                Matcher gold=Pattern.compile("^[\\$]\\s*([0-9]{1,6})$").matcher(s);
                if(gold.matches())out.add(new Control("HUD/GOLD",x,y,Integer.parseInt(gold.group(1))));
                Matcher time=Pattern.compile("^(\\d{1,2}):(\\d{2})$").matcher(s);
                if(time.matches()&&Integer.parseInt(time.group(2))<60)out.add(new Control("HUD/TIME",x,y,Integer.parseInt(time.group(1))*60+Integer.parseInt(time.group(2))));
            }
        }return out;
    }
    static String summary(List<Line> lines){
        StringBuilder s=new StringBuilder();for(Line line:lines){if(s.length()>1600)break;if(s.length()>0)s.append('\n');s.append(line.text());}return s.toString();
    }
}
