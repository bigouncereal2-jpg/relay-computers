package dev.relay;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

final class Dashboard {
    static final Minecraft mc=Minecraft.getInstance();
    static final int PAPER=0xfff0f7f5,BASE=0xff0f2029,CARD=0xff1a3340,LINE=0xff31505d,
        DIM=0xffa4c3cd,GREEN=0xff73e0b6,AMBER=0xffffc363,BLUE=0xff79c9ec;
    static List<Wall> connected(Level level,BlockPos host){
        Map<BlockPos,Wall> walls=new TreeMap<>();
        int cx=host.getX()>>4,cz=host.getZ()>>4;
        for(int i=cx-1;i<=cx+1;i++)for(int j=cz-1;j<=cz+1;j++){
            if(!level.hasChunk(i,j))continue;
            for(var entity:new ArrayList<>(level.getChunk(i,j).getBlockEntities().values())){
                if(!(entity instanceof Port p)||!p.getBlockState().is(Relay.MON.get())||p.getBlockPos().distSqr(host)>256)continue;
                Wall wall=Wall.find(p);
                if(wall!=null&&wall.error().isEmpty()&&host.equals(wall.host()))walls.put(wall.origin(),wall);
            }
        }
        return new ArrayList<>(walls.values());
    }
    static int mode(Wall wall){
        if(!Relay.create||mc.level==null||!(mc.level.getBlockEntity(wall.origin()) instanceof Port tile))return 0;
        return wall.host().equals(tile.boardHost)?tile.board:0;
    }
    static String label(String id){
        String[] parts=id.substring(id.indexOf(':')+1).split("_");
        StringJoiner j=new StringJoiner(" ");
        for(String word:parts)if(!word.isEmpty())j.add(Character.toUpperCase(word.charAt(0))+word.substring(1));
        return j.toString();
    }
    static String number(double n){
        return String.format(Locale.US,Math.abs(n-Math.rint(n))<.001?"%,.0f":"%,.1f",n);
    }
    static double value(JsonObject o,String key){return o.has(key)?o.get(key).getAsDouble():0;}
    final Wall wall;
    final int w,h;
    int itemOffset,ruleOffset,selected,mode,mid,visibleItems,visibleRules,items,rules;
    boolean active;
    boolean checks;
    boolean vault(){return data!=null&&"create:item_vault".equals(data.types.get(selected));}
    double mx,my;
    JsonObject snapshot=new JsonObject();
    JsonArray results=new JsonArray();
    Factory.Data data;
    Dashboard(Wall wall,int width,int height){this.wall=wall;w=width;h=height;}
    void refresh(){
        var d=mc.level.getBlockEntity(wall.host()) instanceof Port p?p.factory():null;
        if(d!=data){
            data=d;
            snapshot=new JsonObject();results=new JsonArray();
            if(d!=null){
                try{
                    snapshot=JsonParser.parseString(d.snapshot).getAsJsonObject();
                    results=JsonParser.parseString(d.checks).getAsJsonArray();
                }catch(RuntimeException ignored){}
            }
        }
        mode=mode(wall);
        int next=mode;
        if(data!=null&&mode==17)next=data.links.keySet().stream().filter(k->"create:item_vault".equals(data.types.get(k))).findFirst().orElse(data.links.keySet().stream().findFirst().orElse(0));
        if(next!=selected){itemOffset=0;selected=next;checks=false;}
    }
    void cycle(int delta){
        if(data==null||data.links.isEmpty())return;
        var ids=new ArrayList<>(data.links.keySet());
        int index=ids.indexOf(selected);
        Factory.pin(wall,ids.get(Math.floorMod(index+delta,ids.size())));
    }
    void click(double x,double y){
        if(y<29){
            if(x>=w-66)Factory.pin(wall,0);
            else if(x>=w-92)cycle(1);
            else if(x>=w-116)cycle(-1);
            else if(x>=w-174&&vault()){checks=!checks;itemOffset=0;ruleOffset=0;}
        }else if(y>=h-23){
            if(vault()&&!checks){
                if(items>visibleItems)itemOffset=itemOffset+visibleItems>=items?0:itemOffset+visibleItems;
                return;
            }
            if(x<mid&&items>visibleItems)itemOffset=(itemOffset+visibleItems>=items)?0:itemOffset+visibleItems;
            if(x>=mid&&rules>visibleRules)ruleOffset=(ruleOffset+visibleRules>=rules)?0:ruleOffset+visibleRules;
        }
    }
    void scroll(double x,double delta){
        if(x<mid||vault()&&!checks)itemOffset=Math.max(0,Math.min(items-visibleItems,itemOffset-(int)Math.signum(delta)));
        else ruleOffset=Math.max(0,Math.min(rules-visibleRules,ruleOffset-(int)Math.signum(delta)));
    }
    String clip(String s,int width){return mc.font.width(s)<=width?s:mc.font.plainSubstrByWidth(s,Math.max(1,width-10))+"..";}
    void text(GuiGraphics g,String s,int x,int y,int c){g.drawString(mc.font,s,x,y,c,false);}
    void right(GuiGraphics g,String s,int edge,int y,int c){text(g,s,edge-mc.font.width(s),y,c);}
    void key(GuiGraphics g,String name,int x,int width){
        boolean hot=active&&my<28&&mx>=x&&mx<x+width;
        g.fill(x,5,x+width,23,hot?BLUE:LINE);
        text(g,name,x+(width-mc.font.width(name))/2,10,hot?BASE:PAPER);
    }
    void bar(GuiGraphics g,int x,int y,int length,int height,double ratio,int color){
        g.fill(x,y,x+length,y+height,LINE);
        int amount=(int)Math.round(Math.max(0,Math.min(1,ratio))*length);
        if(amount>0)g.fill(x,y,x+amount,y+height,color);
    }
    void big(GuiGraphics g,String s,int x,int y,int max){
        float size=Math.min(2.6f,(float)max/Math.max(1,mc.font.width(s)));
        g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(size,size,1);
        text(g,s,0,0,PAPER);g.pose().popPose();
    }
    void draw(GuiGraphics g,double x,double y,boolean control){
        refresh();active=control;mx=x;my=y;mid=w/2;
        g.pose().pushPose();g.pose().translate(6,6,0);
        if(vault()&&!checks){
            VaultView.draw(this,g,snapshot.getAsJsonObject(""+selected));
            g.pose().popPose();return;
        }
        g.fillGradient(0,0,w,h,BASE,0xff122b34);
        g.fill(0,0,w,28,CARD);g.fill(0,27,w,28,LINE);
        DeskButton.icon(g,7,9,6,16);
        text(g,"Dashboard",31,10,PAPER);
        text(g,"/   "+(selected>0&&selected<=16?"Port "+selected:"Setup"),96,10,BLUE);
        key(g,"<",w-115,20);key(g,">",w-91,20);key(g,"Desktop",w-65,57);
        if(vault())key(g,"Vault",w-171,52);
        if(data==null||data.links.isEmpty()){
            big(g,"Connect a sensor",15,54,w-30);
            text(g,"Use Factory Link on the computer, then a vault or belt.",15,91,DIM);
            text(g,"The first reading will appear automatically.",15,109,BLUE);
            g.pose().popPose();return;
        }
        g.fill(8,36,mid-3,h-25,CARD);
        g.fill(mid+4,36,w-8,h-25,CARD);
        String device=data.types.get(selected);
        text(g,device==null?"Unlinked":clip(label(device),mid-76),16,44,DIM);
        JsonObject live=snapshot.getAsJsonObject(""+selected);
        if(live==null||device==null){
            text(g,"Offline",16,65,AMBER);
            text(g,"Check the link and chunk.",16,85,DIM);
            items=0;
        }else drawSource(g,live);
        drawRules(g);
        text(g,items>visibleItems?"More items   >":"Updated every second",11,h-16,items>visibleItems?BLUE:DIM);
        right(g,rules>visibleRules?"More checks   >":data.active?"Rules running":"Rules stopped",w-11,h-16,rules>visibleRules?BLUE:data.active?GREEN:DIM);
        g.pose().popPose();
    }
    void drawSource(GuiGraphics g,JsonObject live){
        String metric=live.has("count")?"count":live.has("fluid")?"fluid":live.has("output")?"output":live.has("rpm")?"rpm":"redstone";
        String unit=switch(metric){case "count"->"items";case "fluid"->"mB";case "rpm"->"RPM";default->"signal";};
        double n=value(live,metric);
        int end=mid-12,width=end-16;
        right(g,unit,end,44,BLUE);
        big(g,number(n),16,60,width);
        boolean tank=metric.equals("fluid");
        String fraction=tank?"tank":"fill";
        int top=92;
        if(live.has(fraction)){
            double pct=value(live,fraction);
            text(g,"Capacity used",16,top,DIM);
            right(g,number(pct)+"%",end,top,PAPER);
            bar(g,16,top+14,width,6,pct/100,pct>=90?AMBER:GREEN);
            top+=28;
        }else if(metric.equals("output")||metric.equals("redstone")){
            bar(g,16,top,width,7,n/15,AMBER);
            text(g,n>0?"Powered":"Unpowered",16,top+16,n>0?AMBER:DIM);top+=36;
        }else if(metric.equals("rpm")){
            text(g,value(live,"stress")!=0?"Overstressed":n==0?"Stopped":"Rotating",16,top,n==0?AMBER:GREEN);
            top+=20;
        }else if(live.has("present")){
            text(g,value(live,"present")==1?"Item at sensor":"Segment clear",16,top,BLUE);
            right(g,number(value(live,"rpm"))+" RPM",end,top,PAPER);top+=18;
        }
        var counts=live.getAsJsonObject(tank?"fluids":"items");
        items=counts==null?0:counts.size();
        if(items==0){
            if(tank||metric.equals("count"))text(g,"Empty",16,top+6,DIM);
            return;
        }
        visibleItems=Math.max(1,(h-27-top)/23);
        itemOffset=Math.max(0,Math.min(itemOffset,items-1));
        int idx=0;
        for(var e:counts.entrySet()){
            if(idx++<itemOffset)continue;
            if(idx>itemOffset+visibleItems)break;
            double count=e.getValue().getAsDouble();
            String qty=number(count);
            int start=16;
            if(!tank){
                var id=ResourceLocation.tryParse(e.getKey());
                var item=id==null?null:ForgeRegistries.ITEMS.getValue(id);
                if(item!=null){g.renderItem(new ItemStack(item),15,top);start+=20;}
            }
            text(g,clip(label(e.getKey()),end-start-mc.font.width(qty)-4),start,top+2,PAPER);
            right(g,qty,end,top+2,BLUE);
            bar(g,start,top+14,end-start,3,count/Math.max(1,n),BLUE);
            top+=23;
        }
    }
    void drawRules(GuiGraphics g){
        int start=mid+13,end=w-16,width=end-start;
        text(g,"Conditions",start,44,DIM);
        rules=data.rules.size();
        visibleRules=Math.max(1,(h-88)/42);
        ruleOffset=Math.max(0,Math.min(ruleOffset,rules-1));
        if(rules==0){
            text(g,"No active checks",start,67,PAPER);
            int y=88;
            String hint=data.status.equals("Stopped")?"In Factory, add a watch or automation rule and press Apply.":data.status;
            for(var line:mc.font.split(Terminal.txt(hint),width)){
                if(y>h-38)break;
                g.drawString(mc.font,line,start,y,DIM,false);y+=12;
            }
            return;
        }
        right(g,(ruleOffset+1)+"-"+Math.min(rules,ruleOffset+visibleRules)+" / "+rules,end,44,DIM);
        for(int i=ruleOffset;i<Math.min(rules,ruleOffset+visibleRules);i++){
            int y=61+42*(i-ruleOffset);
            Rule rule=data.rules.get(i);
            JsonObject r=i<results.size()?results.get(i).getAsJsonObject():null;
            boolean ok=r!=null&&r.get("truth").getAsBoolean();
            int color=r==null?DIM:ok?GREEN:AMBER;
            String tag=r==null?"WAIT":ok?"TRUE":"FALSE";
            g.fill(start,y,end,y+35,BASE);g.fill(start,y,start+2,y+35,color);
            String name=rule.filter.isEmpty()?label(rule.metric):label(rule.filter);
            text(g,clip("P"+rule.source+"  "+name,width-53),start+7,y+6,PAPER);
            right(g,tag,end-6,y+6,color);
            String test=(r==null?"...":number(value(r,"value")))+" "+rule.operator+" "+number(rule.threshold);
            String target=rule.target==0?"":"   |   OUT "+rule.target;
            text(g,clip(test+target,width-12),start+7,y+20,DIM);
        }
    }
}

