package dev.relay;

import com.google.gson.*;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.nio.file.*;
import java.io.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

final class Browser {
    static final Map<Machine,Browser> sessions=new HashMap<>();
    static int serial;
    static final boolean supported=System.getProperty("os.name").startsWith("Windows");
    final BlockingQueue<String> commands=new ArrayBlockingQueue<>(512);
    final AtomicReference<NativeImage> frames=new AtomicReference<>();
    final ResourceLocation texture=new ResourceLocation("relay","web/"+serial++);
    final int width,height;
    DynamicTexture pixels;
    volatile Process process;
    volatile boolean closed,done;
    volatile String location="",message="Starting Chromium...";
    long visible=System.nanoTime(),hover;
    int px=-1,py=-1;
    static Browser get(Machine machine){return sessions.get(machine);}
    static void stop(Machine m){
        Browser b=sessions.remove(m);
        if(b!=null)b.close();
    }
    static void expire(){
        for(var m:new ArrayList<>(sessions.keySet()))if(System.nanoTime()-get(m).visible>60000000000L)stop(m);
    }
    static void clear(){for(Browser b:sessions.values())b.close();sessions.clear();}
    static Browser create(Machine m,int w,int h){
        var b=get(m);
        if(b!=null&&b.done){stop(m);b=null;}
        if(b==null){
            b=new Browser(w,h);
            sessions.put(m,b);
        }
        return b;
    }
    Browser(int w,int h){
        width=Math.max(640,w*2);
        height=Math.max(260,h*2);
        post("size","w",width,"h",height);
        Thread t=new Thread(this::run,"Relay Chromium");
        t.setDaemon(true);
        t.start();
    }
    void post(String op,Object... args){
        var data=new JsonObject();data.addProperty("op",op);
        for(int i=0;i<args.length;i+=2){
            String key=(String)args[i];
            if(args[i+1] instanceof Number n)data.addProperty(key,n);
            else data.addProperty(key,args[i+1].toString());
        }
        commands.offer(data.toString());
    }
    void run(){
        try{
            var cfg=JsonParser.parseString(Files.readString(Machine.settings)).getAsJsonObject();
            String script=Base64.getEncoder().encodeToString(Machine.resource("chromium.py").getBytes(UTF_8));
            var p=new ProcessBuilder(cfg.get("python").getAsString(),"-I","-X","utf8","-u","-c","import base64;exec(base64.b64decode('"+script+"'))")
                .redirectErrorStream(true).start();
            process=p;
            Thread writer=new Thread(()->{
                try(var out=p.outputWriter(UTF_8)){
                    while(p.isAlive()){
                        String s=commands.poll(1,TimeUnit.SECONDS);
                        if(s==null)continue;
                        out.write(s+"\n");out.flush();
                        if(closed)return;
                    }
                }catch(Exception ignored){}
            },"Relay browser input");
            writer.setDaemon(true);writer.start();
            try(var in=p.inputReader(UTF_8)){
                String line;
                while((line=in.readLine())!=null){
                    if(closed)continue;
                    if(!line.startsWith("{")){message=line;continue;}
                    var obj=JsonParser.parseString(line).getAsJsonObject();
                    if(obj.has("error"))message=obj.get("error").getAsString();
                    if(obj.has("ready"))message="Loading...";
                    if(obj.has("url"))location=obj.get("url").getAsString();
                    if(obj.has("frame")){
                        var image=NativeImage.read(Base64.getDecoder().decode(obj.get("frame").getAsString()));
                        if(closed){image.close();break;}
                        var previous=frames.getAndSet(image);
                        if(previous!=null)previous.close();

                        if(!location.isBlank())message="";
                    }
                }
            }
        }catch(Exception ex){message=ex.getMessage()==null?"Chromium unavailable":ex.getMessage();}
        finally{
            done=true;
            if(process!=null&&process.isAlive()&&!closed)Machine.terminate(process);
            if(message.isEmpty())message="Browser closed. Press Go to reconnect.";
        }
    }
    void close(){
        closed=true;commands.clear();post("quit");
        NativeImage pending=frames.getAndSet(null);
        if(pending!=null)pending.close();
        if(pixels!=null){Minecraft.getInstance().getTextureManager().release(texture);pixels=null;}
        CompletableFuture.delayedExecutor(6,TimeUnit.SECONDS).execute(()->{if(process!=null&&process.isAlive())Machine.terminate(process);});
    }
    void pointer(String kind,double u,double v,double delta){
        int x=(int)Math.max(0,Math.min(width-1,u*width)),y=(int)Math.max(0,Math.min(height-1,v*height));
        if(kind.equals("move")){
            if((x==px&&y==py)||System.nanoTime()-hover<33000000L)return;
            px=x;py=y;hover=System.nanoTime();
        }
        post(kind,"x",x,"y",y,"delta",delta);
    }
    void key(int key,int mods){
        int vk=switch(key){
            case 257,335->13;case 258->9;case 259->8;case 261->46;
            case 262->39;case 263->37;case 264->40;case 265->38;
            case 266->33;case 267->34;case 268->36;case 269->35;
            default->0;
        };
        String name=switch(vk){
            case 13->"Enter";case 9->"Tab";case 8->"Backspace";case 46->"Delete";
            case 39->"ArrowRight";case 37->"ArrowLeft";case 40->"ArrowDown";case 38->"ArrowUp";
            case 33->"PageUp";case 34->"PageDown";case 36->"Home";case 35->"End";default->"";
        };
        if((mods&2)!=0&&key==86){
            post("text","text",Minecraft.getInstance().keyboardHandler.getClipboard());
            return;
        }
        if((mods&2)!=0&&key>=65&&key<=90){vk=key;name=String.valueOf((char)(key+32));}
        if(vk!=0)post("key","key",name,"vk",vk,"mods",(mods&1)*8+(mods&2)+(mods&4)/4);
    }
    void render(GuiGraphics g,int x,int y,int w,int h){
        visible=System.nanoTime();
        NativeImage frame=frames.getAndSet(null);
        if(frame!=null){
            if(pixels==null||pixels.getPixels().getWidth()!=frame.getWidth()||pixels.getPixels().getHeight()!=frame.getHeight()){
                if(pixels!=null)Minecraft.getInstance().getTextureManager().release(texture);
                pixels=new DynamicTexture(frame);
                Minecraft.getInstance().getTextureManager().register(texture,pixels);
            }else{
                pixels.setPixels(frame);
                pixels.upload();
            }
        }
        if(pixels!=null){
            int pw=pixels.getPixels().getWidth(),ph=pixels.getPixels().getHeight();
            g.blit(texture,x,y,w,h,0,0,pw,ph,pw,ph);
        }
        if(!message.isEmpty())g.drawString(Minecraft.getInstance().font,message,x+5,y+5,0xff83c4ff);
    }
}

