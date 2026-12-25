package dev.relay;

import com.google.gson.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

class Machine {
    static final Path home=Path.of("config","relay").toAbsolutePath();
    static final Path settings=home.resolve("settings.json");
    final Path dir;
    String code="import time\nfor i in range(10):\n    print('Tick', i)\n    time.sleep(1)\n",model="qwen3:0.6b",notes="",prompt="",address="example.org";
    volatile String output="Ready.", chat="", page="Enter a public HTTPS address. Select a link by number.", review="",status="Idle";
    volatile JsonArray links=new JsonArray(), history=new JsonArray();
    volatile Process process;
    volatile boolean busy,cancel;
    volatile int running;
    final BlockingQueue<String> response=new LinkedBlockingQueue<>();
    final Deque<String> back=new ArrayDeque<>();
    String url="";
    int app=0;
    String rules;
    String snapshot="{}";
    volatile String submitted;
    Machine(){dir=home;}
    Machine(String id){
        dir=home.resolve("disks").resolve(id);
        try{
            Files.createDirectories(dir);
            if(!Files.exists(settings)){
                String exe="python";
                String root=System.getenv("LOCALAPPDATA");
                if(root!=null){
                    Path p=Path.of(root,"Programs","Python","Python312","python.exe");
                    if(Files.isRegularFile(p)) exe=p.toString();
                }
                JsonObject cfg=JsonParser.parseString("{\"port\":11434,\"mcpServers\":{}}").getAsJsonObject();
                cfg.addProperty("python",exe);
                cfg.getAsJsonObject("mcpServers").add("clock",JsonParser.parseString("{\"command\":\"@python\",\"args\":[\"-I\",\"@clock\"]}"));
                Files.writeString(settings,new GsonBuilder().setPrettyPrinting().create().toJson(cfg));
            }
            code=read("main.py",code);
            model=read("model.txt",model);
            notes=read("notes.txt","");
            if(Relay.create)rules=read("factory.rules",null);
        }catch(Exception e){output=e.toString();}
    }
    String read(String name,String fallback)throws IOException{
        Path p=dir.resolve(name);
        return Files.exists(p)?Files.readString(p):fallback;
    }
    void save(){
        try{
            Files.writeString(dir.resolve("main.py"),code);
            Files.writeString(dir.resolve("model.txt"),model);
            Files.writeString(dir.resolve("notes.txt"),notes);
            if(Relay.create&&rules!=null)Files.writeString(dir.resolve("factory.rules"),rules);
        }catch(IOException e){status="Save failed";output=e.toString();}
    }
    static String resource(String name)throws IOException{
        try(var in=Machine.class.getResourceAsStream("/"+name)){return new String(Objects.requireNonNull(in,name).readAllBytes(),UTF_8);}
    }
    void kill(){
        cancel=true;
        response.offer("deny");
        Process p=process;
        if(p!=null) terminate(p);
    }
    static void terminate(Process p){
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }
    static String tail(String s){return s.substring(Math.max(0,s.length()-24000));}
    void start(String action,String input){
        if(busy)return;
        save();
        running=app;
        response.clear();
        busy=true;
        cancel=false;
        status="Working";
        if(running==1)output="";
        if(action.equals("chat")){chat=tail(chat+"\nYou   "+input+"\n");prompt="";}
        Thread t=new Thread(()->{
            try{execute(action,input);}
            catch(Exception e){if(!cancel)log(e.toString());}
            finally{
                if(process!=null && process.isAlive())terminate(process);
                process=null;
                review="";
                status=cancel?"Stopped":"Idle";
                busy=false;
            }
        },"Relay task");
        t.setDaemon(true);
        t.start();
    }
    void log(String s){
        if(running==1)output=tail(output+s);
        else if(running==2)chat=tail(chat+s+"\n");
        else page=s;
    }
    void execute(String action,String input)throws Exception{
        JsonObject cfg=JsonParser.parseString(Files.readString(settings)).getAsJsonObject();
        boolean run=action.equals("run");
        String source=run?input:resource(action.equals("web")?"reader.py":"relay.py");
        ProcessBuilder builder=new ProcessBuilder(cfg.get("python").getAsString(),"-I","-X","utf8","-u","-");
        builder.directory(dir.toFile()).redirectErrorStream(true);
        if(!run)builder.command().set(5,"-c");
        if(!run)builder.command().add("import base64;exec(base64.b64decode('"+Base64.getEncoder().encodeToString(source.getBytes(UTF_8))+"'))");
        Process p=builder.start();
        process=p;
        if(cancel){terminate(p);return;}
        var timer=CompletableFuture.delayedExecutor(run?60:action.equals("web")?35:300,TimeUnit.SECONDS);
        timer.execute(()->{if(p.isAlive())terminate(p);});
        var writer=p.outputWriter(UTF_8);
        var reader=p.inputReader(UTF_8);
        if(run){
            Path file=Relay.create?Files.createTempFile(dir,"control-",".txt"):null;
            try{
                if(file!=null){
                    String payload="import json\ndevices=json.loads("+new Gson().toJson(snapshot)+")\ndestination="+new Gson().toJson(file.getFileName().toString())+"\n"+resource("factory.py");
                    String encoded=Base64.getEncoder().encodeToString(payload.getBytes(UTF_8));
                    input="import sys,types,base64\nsys.modules['factory']=types.ModuleType('factory')\nexec(base64.b64decode('"+encoded+"'),vars(sys.modules['factory']))\nexec(compile("+new Gson().toJson(input)+", 'main.py', 'exec'))\n";
                }
                writer.write(input);
                writer.close();
                char[] buf=new char[2048];
                int n,total=0;
                while((n=reader.read(buf))!=-1){
                    log(new String(buf,0,n));
                    total+=n;
                    if(total>500000){terminate(p);log("\nOutput limit reached.");break;}
                }
                int exit=p.waitFor();
                if(exit==0&&!cancel&&file!=null&&Files.size(file)>0&&Files.size(file)<=16384){
                    String request=Files.readString(file);
                    if(request.length()<=4096)submitted=request;
                }
                log("\n[exit "+exit+"]");
            }finally{
                if(file!=null)Files.deleteIfExists(file);
            }
            return;
        }
        JsonObject q=new JsonObject();
        q.addProperty("input",input);
        q.addProperty("action",action);
        q.addProperty("model",model);
        q.add("messages",history);
        if(cfg.has("mcpServers"))for(var item:cfg.getAsJsonObject("mcpServers").entrySet()){
            var spec=item.getValue().getAsJsonObject();
            if(spec.has("args") && spec.get("args").toString().equals("[\"-I\",\"@clock\"]")){
                JsonArray args=new JsonArray();
                args.add("-I");args.add("-c");args.add(resource("clock.py"));spec.add("args",args);
            }
        }
        q.add("config",cfg);
        writer.write(q+"\n");
        writer.flush();
        String line;
        while((line=reader.readLine())!=null){
            JsonObject obj;
            try{obj=JsonParser.parseString(line).getAsJsonObject();}
            catch(Exception ex){log(line);continue;}
            if(obj.has("approve")){
                review=obj.get("approve").getAsString();
                status="Review tool";
                String reply=response.poll(90,TimeUnit.SECONDS);
                review="";
                status="Working";
                writer.write("allow".equals(reply)?"allow\n":"deny\n");
                writer.flush();
            }
            if(obj.has("log"))log(obj.get("log").getAsString());
            if(obj.has("history")){
                history.addAll(obj.getAsJsonArray("history"));
                if(history.size()>40)history=new JsonArray();
            }
            if(obj.has("output")){
                if(running==3){
                    links=obj.has("links")?obj.getAsJsonArray("links"):new JsonArray();
                    if(obj.has("url"))url=obj.get("url").getAsString();
                }
                log(obj.get("output").getAsString());
            }
        }
        if(p.waitFor()!=0 && !cancel)log("Process stopped or timed out.");
    }
}


