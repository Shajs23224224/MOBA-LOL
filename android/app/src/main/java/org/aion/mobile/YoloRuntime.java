package org.aion.mobile;

import android.graphics.*;
import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Tensor;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.util.*;
import java.util.zip.*;

/** Real on-device TFLite interpreter; optional user-supplied, validated trained YOLO bundle. */
final class YoloRuntime implements AutoCloseable {
    static final String FILE="aion-yolo.zip";
    static final int MAX_MODEL=48*1024*1024;
    private final Interpreter engine;
    private final List<String> labels;
    private final boolean normalized,objectness;
    private final int w,h;private final int[] outputShape;
    private final Tensor input,output;
    private final ByteBuffer in,out;
    private final int[] pixels;
    private YoloRuntime(byte[] model,JSONObject manifest)throws IOException,JSONException{
        JSONArray classes=manifest.getJSONArray("labels");ArrayList<String> names=new ArrayList<>();
        if(classes.length()<1||classes.length()>100)throw new IOException("1–100 etiquetas requeridas");
        for(int i=0;i<classes.length();i++){String name=classes.getString(i);if(!name.matches("[a-z0-9_]{1,40}"))throw new IOException("Etiqueta inválida");names.add(name);}
        labels=Collections.unmodifiableList(names);
        String coords=manifest.getString("coordinates");if(!coords.matches("normalized|pixels"))throw new IOException("coordinates");
        normalized=coords.equals("normalized");objectness=manifest.optBoolean("objectness",false);
        ByteBuffer modelBuffer=ByteBuffer.allocateDirect(model.length).order(ByteOrder.nativeOrder());modelBuffer.put(model).rewind();
        Interpreter local=new Interpreter(modelBuffer,new Interpreter.Options().setNumThreads(2));
        try{
            if(local.getInputTensorCount()!=1||local.getOutputTensorCount()!=1)throw new IOException("Se necesita una sola entrada y una salida YOLO sin NMS");
            input=local.getInputTensor(0);output=local.getOutputTensor(0);
            int[] shape=input.shape();outputShape=output.shape();
            if(shape.length!=4||shape[0]!=1||shape[3]!=3||shape[1]<96||shape[2]<96||shape[1]>640||shape[2]>640)
                throw new IOException("Forma de entrada NHWC no compatible");
            h=shape[1];w=shape[2];
            int c=labels.size()+(objectness?5:4);
            if(outputShape.length!=3||outputShape[0]!=1||(outputShape[1]!=c&&outputShape[2]!=c)||output.numElements()>1_200_000)
                throw new IOException("Salida YOLO incompatible con etiquetas");
            if(!numeric(input)||!numeric(output))throw new IOException("Solo float32, uint8 o int8");
            in=ByteBuffer.allocateDirect(input.numBytes()).order(ByteOrder.nativeOrder());
            out=ByteBuffer.allocateDirect(output.numBytes()).order(ByteOrder.nativeOrder());pixels=new int[w*h];
        }catch(IOException|RuntimeException e){local.close();throw e;}
        engine=local;
    }
    private static boolean numeric(Tensor t){return t.dataType()==DataType.FLOAT32||((t.dataType()==DataType.UINT8||t.dataType()==DataType.INT8)&&t.quantizationParams().getScale()>0);}
    static YoloRuntime open(InputStream stream)throws IOException,JSONException{
        byte[] model=null,metadata=null;
        try(ZipInputStream zip=new ZipInputStream(stream)){
            ZipEntry e;int count=0;
            while((e=zip.getNextEntry())!=null){
                if(++count>8)throw new IOException("Demasiadas entradas");
                if(e.isDirectory())continue;
                if(!e.getName().equals("model.tflite")&&!e.getName().equals("manifest.json"))throw new IOException("Entrada inesperada");
                int limit=e.getName().endsWith(".json")?16384:MAX_MODEL;
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
                while((n=zip.read(buf))!=-1){if(bytes.size()+n>limit)throw new IOException("Modelo excede presupuesto móvil");bytes.write(buf,0,n);}
                if(e.getName().endsWith(".json")){if(metadata!=null)throw new IOException("Manifest duplicado");metadata=bytes.toByteArray();}
                else{if(model!=null)throw new IOException("Modelo duplicado");model=bytes.toByteArray();}
            }
        }
        if(model==null||metadata==null)throw new IOException("ZIP debe contener model.tflite y manifest.json");
        return new YoloRuntime(model,new JSONObject(new String(metadata,java.nio.charset.StandardCharsets.UTF_8)));
    }
    List<YoloDecoder.Detection> detect(Bitmap frame){
        float scale=Math.min(w/(float)frame.getWidth(),h/(float)frame.getHeight());
        int rw=Math.round(frame.getWidth()*scale),rh=Math.round(frame.getHeight()*scale);
        float x=(w-rw)/2f,y=(h-rh)/2f;
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try{
            Canvas canvas=new Canvas(b);canvas.drawColor(0xff727272);
            canvas.drawBitmap(frame,null,new RectF(x,y,x+rw,y+rh),new Paint(Paint.FILTER_BITMAP_FLAG));
            b.getPixels(pixels,0,w,0,0,w,h);
        }finally{b.recycle();}
        in.clear();out.clear();
        for(int p:pixels){put((p>>16)&255);put((p>>8)&255);put(p&255);}
        in.rewind();engine.run(in,out);out.rewind();
        float[] raw=new float[output.numElements()];
        for(int i=0;i<raw.length;i++){
            if(output.dataType()==DataType.FLOAT32)raw[i]=out.getFloat();
            else {int q=out.get();if(output.dataType()==DataType.UINT8)q&=255;raw[i]=(q-output.quantizationParams().getZeroPoint())*output.quantizationParams().getScale();}
        }
        return YoloDecoder.decode(raw,outputShape,labels,objectness,normalized,w,h,frame.getWidth(),frame.getHeight(),.55f);
    }
    private void put(int v){
        float f=v/255f;if(input.dataType()==DataType.FLOAT32){in.putFloat(f);return;}
        int q=Math.round(f/input.quantizationParams().getScale())+input.quantizationParams().getZeroPoint();
        if(input.dataType()==DataType.UINT8)q=Math.max(0,Math.min(255,q));else q=Math.max(-128,Math.min(127,q));
        in.put((byte)q);
    }
    @Override public void close(){engine.close();}
}
