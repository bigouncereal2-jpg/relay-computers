package dev.relay;

import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;
import java.util.List;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;

@Mod.EventBusSubscriber(modid="relay",value=Dist.CLIENT)
public class Terminal extends Screen {
    static final Map<BlockPos,Machine> disks=new HashMap<>();
    static Object level;
    static final String[] names={"Desktop","Python","Assistant","Browser","Notes","Wiring","Factory","Dashboard"};
    static final String[] subtitles={"","main.py","Ollama + MCP","HTTPS reader","notes.txt"};
    static final int ink=0xff142439, paper=0xfff4f7ff, mint=0xffa0e8cf;
    final Machine m;
    int x,y,w,h,top,bottom,scroll,rows;
    String last="",approval="",pending="",view="";
    List<String> lines=new ArrayList<>();
    boolean follow=true;
    Button accept;
    EditBox entry;
    static void open(BlockPos pos){
        Minecraft mc=Minecraft.getInstance();
        if(level!=mc.level){clear();level=mc.level;}
        BlockPos device=pos;
        if(!(mc.level.getBlockEntity(pos) instanceof Port port))return;
        if(!port.problem().isEmpty()){mc.player.displayClientMessage(txt(port.problem()),true);return;}
        pos=port.source();
        mc.setScreen(new Terminal(disk(pos),device,pos));
    }
    static Machine disk(BlockPos pos){
        Minecraft mc=Minecraft.getInstance();
        if(level!=mc.level){clear();level=mc.level;}
        if(disks.containsKey(pos))return disks.get(pos);
        var server=mc.getSingleplayerServer();
        String world=server!=null?server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().toString():mc.getCurrentServer()!=null?mc.getCurrentServer().ip:"remote";
        String id=UUID.nameUUIDFromBytes((world+mc.level.dimension().location()+pos.toShortString()).getBytes(StandardCharsets.UTF_8)).toString();
        return disks.computeIfAbsent(pos.immutable(),p->new Machine(id));
    }
    static void clear(){
        for(Machine m:disks.values())if(m.busy)m.kill();
        Browser.clear();
        Panels.reset();
        disks.clear();
        level=null;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){clear();}
    @SubscribeEvent public static void checkPower(net.minecraftforge.event.TickEvent.ClientTickEvent e){
        if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END || level==null)return;
        Browser.expire();
        var current=Minecraft.getInstance().level;
        if(current!=level){clear();return;}
        for(var pair:disks.entrySet()){
            Machine machine=pair.getValue();
            if(Relay.create&&machine.submitted!=null){
                String rules=machine.submitted;machine.submitted=null;
                if(current.hasChunkAt(pair.getKey())&&current.getBlockEntity(pair.getKey()) instanceof Port pc&&pc.getBlockState().is(Relay.PC.get())&&pc.powered()){
                    if(rules.startsWith("@vault ")){
                        machine.output+="\n"+VaultView.launch(pc,rules);
                        continue;
                    }
                    Factory.send(pair.getKey(),rules);
                    if(!rules.isBlank()){machine.rules=rules;machine.save();}
                    machine.output+="\nSent to Factory. Check Live for status.";
                }
            }
            if(!machine.busy||machine.cancel||!current.hasChunkAt(pair.getKey()))continue;
            if(!(current.getBlockEntity(pair.getKey()) instanceof Port host)||!host.getBlockState().is(Relay.PC.get())||!host.powered())machine.kill();
        }
    }
    static Component txt(String s){return Component.literal(s.replace('\u00a7','?'));}
    final BlockPos device,host;
    boolean menu;
    Terminal(Machine m,BlockPos device,BlockPos host){super(txt("Relay"));this.m=m;this.device=device;this.host=host;}
    public boolean isPauseScreen(){return false;}
    public void removed(){m.save();}
    Button button(String label,int a,int b,int width,Runnable action){
        return addRenderableWidget(new DeskButton(label,a,b,width,18,0,0,action));
    }
    static final net.minecraft.resources.ResourceLocation WALL=new net.minecraft.resources.ResourceLocation("relay","textures/gui/hills.png");
    static final String HELP="Adjacent monitors\nPlace monitors in a rectangle facing the same way. One computer next to any panel powers the whole wall. Right-click to control the pointer. Click a field to type. Right-click again or press Esc to exit. Right-click the computer for full screen.\n\nRemote monitors\n1. Place an outlet. Right-click it to toggle power.\n2. Use blue HDMI on the computer and monitor.\n3. Use orange power on the outlet and monitor. Either order works. Range is 16 blocks.\n\nUnplug\nSneak and use the matching cable on a monitor. To remove an optional computer power lead, unplug at the computer. Click air to cancel a loose wire.\n\nA computer uses internal power until plugged in. One HDMI and one power cable serve the whole wall.";
    int page;
    int appCount(){return Relay.create?7:5;}
    Factory.Data data(){
        return minecraft.level!=null&&minecraft.level.getBlockEntity(host) instanceof Port port?port.factory():new Factory.Data();
    }
    void factoryPage(int id){page=id;scroll=0;follow=false;rebuildWidgets();}
    void factoryApp(){
        Factory.Data d=data();
        if(m.rules==null)m.rules=d.text.isBlank()?Factory.DEFAULT:d.text;
        button("Rules",x+8,y+28,44,()->factoryPage(0));
        button("Live",x+54,y+28,41,()->factoryPage(1));
        button("Help",x+97,y+28,41,()->factoryPage(2));
        button("Apply",x+w-104,y+28,48,()->{if(!m.rules.isBlank()){m.save();Factory.send(host,m.rules);}});
        button("Stop",x+w-54,y+28,46,()->Factory.send(host,""));
        top=y+65;bottom=y+h-8;
        if(page==0){
            var edit=addRenderableWidget(new MultiLineEditBox(font,x+8,top,w-16,bottom-top-15,txt("Enter rules"),txt("Factory rules")));
            edit.setCharacterLimit(4096);
            edit.setValue(m.rules);
            edit.setValueListener(value->m.rules=value);
            setInitialFocus(edit);
        }
    }
    void launch(int id,int a,int b,int width,int height,int style){
        addRenderableWidget(new DeskButton(names[id],a,b,width,height,style,id,()->go(id)));
    }
    boolean selecting;
    int displayPage;
    String displayHint="";
    void dashboard(){
        menu=false;
        if(!Relay.create)return;
        if(!device.equals(host)){
            if(minecraft.level.getBlockEntity(device) instanceof Port port){
                Wall wall=Wall.find(port);
                if(wall!=null&&wall.error().isEmpty()&&host.equals(wall.host()))Factory.pin(wall,17);
            }
            rebuildWidgets();
            return;
        }
        displayPage=0;selecting=true;rebuildWidgets();
    }
    void displayPicker(){
        var walls=Dashboard.connected(minecraft.level,host);
        int limit=Math.max(1,(h-87)/23);
        int pages=Math.max(1,(walls.size()+limit-1)/limit);
        displayPage=Math.min(displayPage,pages-1);
        displayHint=walls.isEmpty()?"Connect a powered monitor to this computer.":"Select a monitor to switch its display.";
        for(int i=displayPage*limit;i<Math.min(walls.size(),(displayPage+1)*limit);i++){
            Wall wall=walls.get(i);
            boolean pinned=Dashboard.mode(wall)>0;
            String name=wall.width()+" x "+wall.height()+"    "+wall.origin().toShortString()+"     "+(pinned?"Restore desktop":"Show dashboard");
            button(name,x+12,y+49+(i%limit)*23,w-24,()->{
                Factory.pin(wall,pinned?0:17);selecting=false;rebuildWidgets();
            });
        }
        if(pages>1){
            button("Prev",x+12,y+h-26,45,()->{displayPage=Math.floorMod(displayPage-1,pages);rebuildWidgets();});
            button("Next",x+60,y+h-26,45,()->{displayPage=(displayPage+1)%pages;rebuildWidgets();});
        }
        button("Back",x+w-63,y+h-26,51,()->{selecting=false;rebuildWidgets();});
    }
    void go(int app){
        if(app==7){dashboard();return;}
        m.save();
        menu=false;
        webFocus=false;
        m.app=app;
        scroll=0;
        follow=app!=3&&app!=5&&app!=6;
        rebuildWidgets();
    }
    EditBox field(int a,int b,int width,String value,java.util.function.Consumer<String> f){
        EditBox box=addRenderableWidget(new EditBox(font,a,b,width,16,txt("Input")));
        box.setMaxLength(2048);
        box.setValue(value);
        box.setResponder(f);
        return box;
    }
    void browse(String s,boolean remember){
        if(m.busy)return;
        if(remember&&!m.url.isEmpty())m.back.push(m.url);
        m.address=s;
        entry.setValue(s);
        scroll=0;
        m.page="Loading...";
        m.start("web",s);
    }
    boolean webFocus;
    String seenUrl="";
    boolean web(){return Browser.supported && m.app==3 && entry!=null && !menu;}
    boolean inside(double a,double b){return web()&&a>=x+8&&a<x+w-8&&b>=top&&b<bottom;}
    void pointer(String kind,double a,double b,double delta){
        if(Browser.get(m)!=null)Browser.get(m).pointer(kind,(a-x-8)/(w-16),(b-top)/(bottom-top),delta);
    }
    void visit(){
        if(web()){
            String url=entry.getValue().trim();
            if(url.isEmpty())return;
            if(!url.contains("://"))url=url.contains(" ")?"https://www.google.com/search?q="+java.net.URLEncoder.encode(url,StandardCharsets.UTF_8):"https://"+url;
            if(!url.startsWith("https://")&&!url.startsWith("http://"))return;
            m.address=url;
            entry.setValue(url);
            setFocused(null);
            webFocus=true;
            seenUrl="";
            Browser.create(m,w-16,bottom-top).post("go","url",url);
            return;
        }
        String s=m.address.trim();
        if(s.matches("[0-9]{1,3}")){
            int i=Integer.parseInt(s)-1;
            if(i>=0&&i<m.links.size())browse(m.links.get(i).getAsString(),true);
        }else browse(s,true);
    }
    void send(){
        if(!m.busy&&!m.prompt.isBlank()){
            follow=true;
            m.start("chat",m.prompt);
            entry.setValue("");
        }
    }
    void decide(boolean yes){
        if(!pending.isEmpty()){
            if(yes){
                if(Relay.create)m.snapshot=data().snapshot;
                m.start("run",pending);
            }
            pending="";
        }else if(!approval.isEmpty()&&approval.equals(m.review)){
            m.response.offer(yes?"allow":"deny");
            m.review="";
        }
        go(m.app);
    }
    protected void init(){
        w=Math.min(width-12,540);h=Math.min(height-12,366)-22;
        x=(width-w)/2;y=(height-h-22)/2;
        top=y+50;bottom=y+h-31;
        approval=m.review;
        if(!approval.isEmpty())menu=false;
        last="\0";
        entry=null;
        if(!approval.isEmpty()||!pending.isEmpty()){
            scroll=0;follow=false;
            accept=button(approval.isEmpty()?"Run on PC":"Allow once",x+w-100,bottom+5,92,()->decide(true));
            accept.active=false;
            button("Cancel",x+8,bottom+5,72,()->decide(false));
            return;
        }
        if(selecting){displayPicker();return;}
        addRenderableWidget(new DeskButton("Start",x,y+h,56,22,2,0,()->{menu=!menu;rebuildWidgets();}));
        for(int i=1;i<=appCount();i++)launch(i,x+59+(i-1)*23,y+h+1,22,20,4);
        if(menu){
            for(int i=1;i<=appCount();i++)launch(i,x+3,y+h-114-(Relay.create?36:0)+(i-1)*18,128,18,3);
            button("Exit desktop",x+5,y+h-21,124,this::onClose);
            return;
        }
        if(m.app==0){
            int count=Math.min(5,Math.max(1,(h-6)/38));
            int gap=Math.min(47,(h-6)/count);
            for(int i=1;i<=appCount();i++)launch(i,x+6+(i-1)/count*68,y+4+(i-1)%count*gap,65,37,1);
            return;
        }
        button("_",x+w-44,y+3,18,()->go(0));
        button("X",x+w-23,y+3,18,()->{if(m.app==3)Browser.stop(m);go(0);});
        if(m.app==6&&Relay.create){factoryApp();return;}
        if(m.app==5){top=y+29;bottom=y+h-7;return;}
        button(m.busy?"Stop":"Save",x+w-95,y+3,46,()->{if(m.busy)m.kill();else m.save();});
        if(m.app==1||m.app==4){
            int end=m.app==1?y+h/2:y+h-32;
            var edit=addRenderableWidget(new MultiLineEditBox(font,x+9,y+29,w-18,end-y-29,txt(subtitles[m.app]),txt(names[m.app])));
            edit.setCharacterLimit(24000);
            edit.setValue(m.app==1?m.code:m.notes);
            edit.setValueListener(s->{if(m.app==1)m.code=s;else m.notes=s;});
            setInitialFocus(edit);
            top=end+15;
            if(m.app==1){
                button("Run",x+8,bottom+6,54,()->{if(!m.busy&&!m.code.isBlank()){pending=m.code;rebuildWidgets();}});
                button("Copy output",x+68,bottom+6,82,()->minecraft.keyboardHandler.setClipboard(m.output));
            }
        }else if(m.app==2){
            field(x+9,y+28,w-165,m.model,s->m.model=s.trim());
            button("Models",x+w-151,y+27,50,()->m.start("models",""));
            button("Tools",x+w-98,y+27,42,()->m.start("tools",""));
            button("Clear",x+w-53,y+27,45,()->{if(!m.busy){m.history=new com.google.gson.JsonArray();m.chat="";}});
            entry=field(x+9,bottom+7,w-75,m.prompt,s->m.prompt=s);
            button("Send",x+w-60,bottom+6,52,this::send);
            setInitialFocus(entry);
        }else if(Browser.supported){
            bottom=y+h-18;
            button("Back",x+8,y+27,36,()->{if(Browser.get(m)!=null)Browser.get(m).post("back");});
            button("Reload",x+46,y+27,44,()->{if(Browser.get(m)!=null)Browser.get(m).post("reload");else visit();});
            entry=field(x+95,y+28,w-146,m.address,s->m.address=s);
            button("Go",x+w-46,y+27,38,this::visit);
            if(Browser.get(m)==null){setInitialFocus(entry);entry.setHighlightPos(0);}
        }else{
            button("Back",x+8,y+27,40,()->{if(!m.busy&&!m.back.isEmpty())browse(m.back.pop(),false);});
            entry=field(x+53,y+28,w-104,m.address,s->m.address=s);
            button("Go",x+w-46,y+27,38,this::visit);
            setInitialFocus(entry);
        }
    }
    public void tick(){
        if(minecraft.level==null || !(minecraft.level.getBlockEntity(device) instanceof Port port) || !host.equals(port.source()) || !port.problem().isEmpty()){onClose();return;}
        updateState();
    }
    void rebuild(){last="";rebuildWidgets();}
    void updateState(){
        if(!approval.equals(m.review)||m.busy!=wasBusy){wasBusy=m.busy;rebuildWidgets();}
        if(entry!=null)entry.tick();
    }
    boolean wasBusy;
    public boolean keyPressed(int key,int scan,int mods){
        if(web() && key==76 && (mods&2)!=0){webFocus=false;setFocused(entry);entry.moveCursorToEnd();entry.setHighlightPos(0);return true;}
        if(web() && webFocus && Browser.get(m)!=null && key!=256){Browser.get(m).key(key,mods);return true;}
        if(key==256&&selecting){selecting=false;rebuildWidgets();return true;}
        if(key==256&&menu){menu=false;rebuildWidgets();return true;}
        if(key==257 && entry!=null && entry.isFocused()){if(m.app==2)send();else visit();return true;}
        return super.keyPressed(key,scan,mods);
    }
    public boolean charTyped(char ch,int mods){
        if(web()&&webFocus&&Browser.get(m)!=null){
            if(ch>=32&&(mods&2)==0)Browser.get(m).post("text","text",String.valueOf(ch));
            return true;
        }
        return super.charTyped(ch,mods);
    }
    public boolean mouseScrolled(double a,double b,double delta){
        if(inside(a,b)){pointer("wheel",a,b,delta);return true;}
        if(b>=top&&b<bottom&&rows>0){
            scroll=Math.max(0,Math.min(Math.max(0,lines.size()-rows),scroll-(int)Math.signum(delta)*3));
            follow=m.app!=3&&m.app!=5&&m.app!=6&&scroll+rows>=lines.size();
            return true;
        }
        return super.mouseScrolled(a,b,delta);
    }
    public boolean mouseClicked(double a,double b,int key){
        if(menu && b<y+h && (a>x+134||b<y+h-138-(Relay.create?36:0))){menu=false;rebuildWidgets();return true;}
        if(web()){
            webFocus=inside(a,b);
            if(webFocus){
                setFocused(null);
                pointer("click",a,b,0);
                return true;
            }
        }
        if(!Browser.supported&&m.app==3&&entry!=null&&b>=top+3&&b<bottom&&key==0&&!m.busy){
            int i=scroll+(int)(b-top-3)/10;
            if(i<lines.size()){
                String s=lines.get(i);
                var match=java.util.regex.Pattern.compile("\\[(\\d{1,3})\\]").matcher(s);
                while(match.find()){
                    int left=x+13+font.width(s.substring(0,match.start()));
                    int n=Integer.parseInt(match.group(1))-1;
                    if(a>=left&&a<left+font.width(match.group())&&n>=0&&n<m.links.size()){
                        browse(m.links.get(n).getAsString(),true);return true;
                    }
                }
            }
        }
        boolean first=web()&&!entry.isFocused()&&entry.isMouseOver(a,b);
        int old=m.app;
        boolean handled=super.mouseClicked(a,b,key);
        if(web()&&(first||old!=3&&Browser.get(m)==null)){
            webFocus=false;setFocused(entry);entry.moveCursorToEnd();entry.setHighlightPos(0);
        }
        return handled;
    }
    void draw(GuiGraphics g,String s,int a,int b,int color){g.drawString(font,txt(s),a,b,color,false);}
    public void render(GuiGraphics g,int mx,int my,float dt){
        if(minecraft.screen==this)renderBackground(g);
        boolean ask=!approval.isEmpty()||!pending.isEmpty();
        g.fill(x-3,y-3,x+w+3,y+h+25,0xff121925);
        g.blit(WALL,x,y,w,h,0,0,480,300,480,300);
        g.fillGradient(x,y+h,x+w,y+h+22,0xff468cf4,0xff1547b4);
        g.fillGradient(x+w-48,y+h+1,x+w,y+h+22,0xff25a9ef,0xff1378cf);
        draw(g,LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")),x+w-39,y+h+7,paper);
        rows=0;
        if(selecting&&!ask){
            g.fillGradient(x,y,x+w,y+h,0xfff4f8ff,0xffd5e0f3);
            g.fillGradient(x,y,x+w,y+24,0xff418bf8,0xff104cbd);
            DeskButton.icon(g,7,x+5,y+4,16);
            draw(g,"Dashboard   /   Connected monitors",x+27,y+8,paper);
            draw(g,displayHint,x+12,y+32,ink);
            super.render(g,mx,my,dt);return;
        }
        if(menu&&!ask){
            g.fill(x,y+h-139-(Relay.create?36:0),x+134,y+h,0xff1851b8);
            g.fillGradient(x+2,y+h-137-(Relay.create?36:0),x+132,y+h-114-(Relay.create?36:0),0xff478ff0,0xff1a60ca);
            draw(g,"Relay Computers",x+10,y+h-130-(Relay.create?36:0),paper);
            super.render(g,mx,my,dt);
            return;
        }
        if(ask||m.app!=0){
            g.fillGradient(x,y,x+w,y+h,0xfff3f5fb,0xffdbe5f4);
            g.fillGradient(x,y,x+w,y+24,0xff418bf8,0xff104cbd);
            DeskButton.icon(g,m.app,x+5,y+4,16);
            draw(g,ask?"Review request":names[m.app],x+26,y+8,paper);
            if(!ask&&m.app!=5)draw(g,m.status,x+w-105-font.width(m.status),y+8,paper);
        }
        if(!ask&&m.app==6){
            Factory.Data d=data();
            String message=d.links.isEmpty()?"Select PC and machines using Factory Link":d.status+"   /   "+d.links.size()+" ports";
            draw(g,font.plainSubstrByWidth(message,w-18),x+9,y+51,ink);
        }
        if(!ask&&m.app==0){
            if(m.busy)draw(g,m.status,x+(Relay.create?225:182),y+h+7,paper);
        }else if(!ask&&m.app==6&&page==0){
            draw(g,"One rule per line",x+9,bottom-10,ink);
        }else if(!ask&&web()){
            Browser b=Browser.get(m);
            g.fill(x+8,top,x+w-8,bottom,ink);
            if(b!=null){
                b.render(g,x+8,top,w-16,bottom-top);
                if(!b.location.isBlank()&&!seenUrl.equals(b.location)&&!entry.isFocused()){
                    entry.setValue(b.location);
                    entry.moveCursorToStart();
                    seenUrl=b.location;
                }
                if(inside(mx,my)&&(minecraft.screen==this||minecraft.screen instanceof Panels.Control))pointer("move",mx,my,0);
            }else{
                draw(g,"Chromium",x+21,top+18,paper);
                draw(g,"Enter a website or search, then press Go.",x+21,top+36,mint);
            }
            draw(g,"Chromium   /   Ctrl + L   Address     X   End session",x+9,bottom+5,ink);
        }else if(ask||m.app!=4){
            if(ask)draw(g,approval.isEmpty()?"Full PC access. Only run code you trust.":"MCP tool and arguments. Review before allowing.",x+9,y+31,ink);
            if(!ask&&m.app==3)draw(g,"Click [number] or enter it above. HTTPS text only.",x+10,bottom+11,ink);
            if(!ask&&m.app==1)draw(g,"Output",x+10,top-11,ink);
            view=ask?(approval.isEmpty()?pending:approval):m.app==1?m.output:m.app==2?m.chat:m.app==5?HELP:m.app==6?(page==2?Factory.GUIDE:data().summary.isEmpty()?"Link devices to see readings here.":data().summary):m.page;
            rows=Math.max(1,(bottom-top-6)/10);
            if(!last.equals(view)){
                lines.clear();
                for(String part:view.replace('\u00a7','?').replace("\t","    ").split("\n",-1)){
                    while(font.width(part)>w-30){
                        String cut=font.plainSubstrByWidth(part,w-30);
                        if(cut.isEmpty())break;
                        int space=cut.lastIndexOf(' ');
                        if(!ask && m.app!=1 && space>cut.length()/2)cut=cut.substring(0,space+1);
                        lines.add(cut);part=part.substring(cut.length());
                    }
                    lines.add(part);
                }
                last=view;
            }
            int max=Math.max(0,lines.size()-rows);
            scroll=follow&&!ask?max:Math.min(scroll,max);
            if(ask&&scroll==max)accept.active=true;
            g.fill(x+8,top,x+w-8,bottom,ink);
            for(int i=0;i<rows&&i+scroll<lines.size();i++)draw(g,lines.get(i+scroll),x+13,top+3+i*10,m.app==1&&!ask?mint:paper);
            if(max>0){
                int bar=top+(bottom-top-8)*scroll/max;
                g.fill(x+w-12,bar,x+w-9,bar+8,mint);
            }
        }else draw(g,"notes.txt   /   Saved when you leave",x+10,bottom+15,ink);
        super.render(g,mx,my,dt);
    }
}




