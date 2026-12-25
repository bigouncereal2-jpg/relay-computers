package dev.relay;

import com.google.gson.JsonObject;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import static dev.relay.Dashboard.*;

final class VaultView {
    static final int INK=0xff162324, SLATE=0xff2b4040, CREAM=0xfff7f3e7, MUTED=0xff536665,
        BRASS=0xffffbf49, LEAF=0xff81e0bd, STRIPE=0xffd5d9cd, OXIDE=0xff1a796f;

    static String launch(Port host,String command){
        String[] bits=command.split(" ");
        if(bits.length!=3)return "Use factory.show_vault(port, monitor)";
        int port,monitor;
        try{
            port=Integer.parseInt(bits[1]);monitor=Integer.parseInt(bits[2]);
        }catch(NumberFormatException ex){return "Use numeric port and monitor IDs.";}
        if(!"create:item_vault".equals(host.factory().types.get(port)))return "Link a Create item vault on port "+port+". Check Factory > Live.";
        var walls=connected(host.getLevel(),host.getBlockPos());
        walls.sort(Comparator.comparingInt((Wall wall)->wall.width()*wall.height()).reversed());
        if(walls.isEmpty())return "Connect a powered monitor first.";
        if(monitor<1||monitor>walls.size())return "Choose a monitor from 1 to "+walls.size()+".";
        var wall=walls.get(monitor-1);
        Factory.pin(wall,port);
        return "Sent vault "+port+" to the "+wall.width()+" x "+wall.height()+" monitor at "+wall.origin().toShortString();
    }

    static void center(GuiGraphics g,String s,int x,int y,int width,float scale,int color){
        int px=mc.font.width(s);
        float zoom=Math.min(scale,(float)width/Math.max(1,px));
        g.pose().pushPose();
        g.pose().translate(Math.round(x-px*zoom/2),y,0);
        g.pose().scale(zoom,zoom,1);
        g.drawString(mc.font,s,0,0,color,false);
        g.pose().popPose();
    }

    static void gauge(GuiGraphics g,int cx,int cy,int r,double fill,int color){
        int ticks=48;
        int thick=Math.max(2,r/21);
        if(thick%2!=0)thick++;
        for(int i=0;i<ticks;i++){
            boolean lit=i<Math.round(fill*ticks/100);
            g.pose().pushPose();
            g.pose().translate(cx,cy,0);
            g.pose().mulPose(Axis.ZP.rotationDegrees(-131.5f+263f*i/(ticks-1)));
            g.fill(-thick/2,-r,thick/2,-r+Math.max(7,r/6),lit?color:0xff405352);
            if(i%6==0||i==ticks-1)g.fill(-1,-r-5,1,-r-2,0xff93a5a1);
            g.pose().popPose();
        }
    }

    static void button(Dashboard d,GuiGraphics g,String s,int x,int length){
        boolean over=d.active&&d.my>=4&&d.my<24&&d.mx>=x&&d.mx<x+length;
        g.fill(x,5,x+length,23,over?BRASS:SLATE);
        center(g,s,x+length/2,10,length-4,1,over?INK:CREAM);
    }

    static void draw(Dashboard d,GuiGraphics g,JsonObject live){
        int w=d.w,h=d.h,left=(int)(w*.43),bottom=h-24,cx=left/2;
        boolean online=live!=null&&live.has("count")&&live.has("fill");
        double fill=online?value(live,"fill"):0;
        double total=online?value(live,"count"):0;
        int accent=fill>=90?0xffff8662:BRASS;
        g.fillGradient(0,0,w,h,0xff223535,0xff111e20);
        for(int i=0;i<left;i+=12)g.fill(i,29,i+1,bottom,0x093de8af);
        for(int i=30;i<bottom;i+=12)g.fill(0,i,left,i+1,0x093de8af);
        g.fill(0,0,w,29,INK);
        g.fill(0,28,w,30,BRASS);
        for(int i=0;i<3;i++)for(int j=0;j<12;j++)g.fill(9+6*i+(11-j)/3,8+j,12+6*i+(11-j)/3,9+j,BRASS);
        d.text(g,"ITEM VAULT",36,10,CREAM);
        d.text(g,String.format(Locale.ROOT,"/  %02d",d.selected),102,10,BRASS);
        button(d,g,"Checks",w-171,52);button(d,g,"<",w-115,20);button(d,g,">",w-91,20);button(d,g,"Desktop",w-65,57);
        if(!online){
            center(g,"Vault offline",w/2,h/2-14,w-22,2,CREAM);
            center(g,"Check the link and loaded chunks.",w/2,h/2+14,w-22,1,BRASS);
            return;
        }
        int r=Math.min(left/2-13,(bottom-55)/2);
        int cy=(bottom+30)/2-3;
        gauge(g,cx,cy,r,fill,accent);
        float size=Math.min(4.5f,r/18f);
        center(g,number(total),cx,cy-(int)(size*4.8),r*13/10,size,CREAM);
        center(g,"ITEMS",cx,cy+(int)(size*4.4),r,1,0xffaac5c0);
        center(g,number(fill)+"% full",cx,cy+(int)(r*.74),left-12,r>=72?1.5f:1,accent);

        g.fillGradient(left,30,w,bottom,CREAM,0xffe6e8df);
        int x=left+12,end=w-12,span=end-x;
        var list=live.getAsJsonObject("items");
        d.items=list.size();
        int n=(int)value(live,"types");
        d.text(g,"CONTENTS",x,41,INK);
        d.right(g,n>8?"Top 8 of "+n:n+(n==1?" type":" types"),end,41,MUTED);
        g.fill(x,55,end,56,0xffb6c0b7);
        int room=bottom-59;
        d.visibleItems=Math.max(1,room/29);
        d.itemOffset=Math.min(Math.max(0,d.items-d.visibleItems),d.itemOffset);
        int row=Math.min(44,room/Math.max(1,Math.min(d.items,d.visibleItems)));
        int i=0;
        for(var e:list.entrySet()){
            int k=i++-d.itemOffset;
            if(k<0||k>=d.visibleItems)continue;
            int y=59+k*row;
            double count=e.getValue().getAsDouble(),ratio=count/Math.max(1,total);
            var id=ResourceLocation.tryParse(e.getKey());
            var item=id==null?null:ForgeRegistries.ITEMS.getValue(id);
            int icon=span>210&&row>=36?24:16;
            int tx=x+icon+7;
            String name=label(e.getKey());
            if(item!=null){
                ItemStack stack=new ItemStack(item);
                name=stack.getHoverName().getString();
                g.pose().pushPose();g.pose().translate(x,y+(row-icon)/2,0);
                g.pose().scale(icon/16f,icon/16f,1);g.renderItem(stack,0,0);g.pose().popPose();
            }
            int base=y+row/2-10;
            String qty=number(count);
            d.text(g,d.clip(name,end-tx-mc.font.width(qty)-7),tx,base,INK);
            d.right(g,qty,end,base,INK);
            int lineEnd=span>195?end-35:end;
            g.fill(tx,base+14,lineEnd,base+19,STRIPE);
            g.fill(tx,base+14,tx+Math.max(1,(int)Math.round((lineEnd-tx)*ratio)),base+19,OXIDE);
            if(span>195)d.right(g,number(100*ratio)+"%",end,base+12,MUTED);
        }
        if(d.items==0)center(g,"No items stored",left+(w-left)/2,58+room/2,span,1,MUTED);
        g.fill(0,bottom,w,h,INK);
        g.fill(10,bottom+9,16,bottom+15,LEAF);
        d.text(g,"LIVE",21,bottom+8,LEAF);
        String slots=number(value(live,"free"))+" / "+number(value(live,"slots"))+" slots free";
        d.text(g,slots,56,bottom+8,CREAM);
        String status=d.items>d.visibleItems?(d.itemOffset+1)+"-"+Math.min(d.items,d.itemOffset+d.visibleItems)+" of "+d.items+"   >":fill>=100?"FULL":fill>=90?"NEAR CAPACITY":"";
        if(status.isEmpty()&&w>380)status="PORT "+d.selected+"   /   "+d.data.links.get(d.selected).toShortString();
        d.right(g,status,w-12,bottom+8,fill>=90?accent:0xffb3c9c4);
    }
}
