package dev.relay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

class DeskButton extends Button {
    final int style,icon;
    static final ResourceLocation ICONS=new ResourceLocation("relay","textures/gui/icons.png");
    DeskButton(String label,int x,int y,int w,int h,int style,int icon,Runnable action){
        super(x,y,w,h,Component.literal(label),b->action.run(),DEFAULT_NARRATION);
        this.style=style;
        this.icon=icon;
    }
    static void icon(GuiGraphics g,int i,int x,int y,int size){
        if(i==7){
            g.fill(x,y+1,x+size,y+size-2,0xff153345);
            g.fill(x+1,y+2,x+size-1,y+size-3,0xff226477);
            for(int j=0;j<3;j++)g.fill(x+2+j*size/4,y+size-4-(j+1)*size/6,x+2+j*size/4+size/5,y+size-4,j==2?0xffffca65:0xff91f6d5);
            g.fill(x+size/4,y+size-2,x+size*3/4,y+size,0xffd9e3eb);return;
        }
        if(i==6){g.blit(new ResourceLocation("relay","textures/gui/factory.png"),x,y,size,size,0,0,16,16,16,16);return;}
        g.blit(ICONS,x,y,size,size,i*16,0,16,16,96,16);
    }
    public void renderWidget(GuiGraphics g,int mx,int my,float dt){
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        var font=Minecraft.getInstance().font;
        boolean hot=isHoveredOrFocused()&&active;
        if(style==1){
            if(hot)g.fill(x,y,x+w,y+h,0x704079dc);
            icon(g,icon,x+w/2-10,y+2,20);
            int half=font.width(getMessage())/2;
            g.fill(x+w/2-half-2,y+23,x+w/2+half+3,y+33,0x7020365c);
            g.drawCenteredString(font,getMessage(),x+w/2,y+24,0xffffffff);
        }else if(style==2){
            g.fillGradient(x,y,x+w,y+h,hot?0xff86d86d:0xff69c45a,0xff20792a);
            icon(g,0,x+5,y+4,13);
            g.drawString(font,getMessage(),x+22,y+7,0xffffffff);
        }else if(style==3){
            g.fill(x,y,x+w,y+h,hot?0xff285ec3:0xfffafbff);
            icon(g,icon,x+4,y+2,14);
            g.drawString(font,getMessage(),x+23,y+5,hot?0xffffffff:0xff142441,false);
        }else if(style==4){
            if(hot)g.fill(x,y,x+w,y+h,0x60ffffff);
            if(Minecraft.getInstance().screen instanceof Terminal t && icon==t.m.app)g.fill(x+2,y+h-2,x+w-2,y+h,0xffffffff);
            icon(g,icon,x+4,y+3,14);
            if(hot)g.renderTooltip(font,getMessage(),mx,my);
        }else{
            boolean close=getMessage().getString().equals("X");
            g.fill(x,y,x+w,y+h,hot?0xffe89024:0xff4b6287);
            g.fillGradient(x+1,y+1,x+w-1,y+h-1,close?0xffff946e:0xffffffff,close?0xffc83319:hot?0xffc5e1ff:0xffd7dfef);
            g.drawString(font,getMessage(),x+(w-font.width(getMessage()))/2,y+(h-8)/2,close?0xffffffff:active?0xff172335:0xff94999f,false);
        }
    }
}


