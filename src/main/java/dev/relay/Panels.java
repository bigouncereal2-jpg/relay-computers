package dev.relay;

import java.util.*;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import net.minecraft.world.phys.*;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid="relay",value=Dist.CLIENT)
public class Panels {
    static final Minecraft mc=Minecraft.getInstance();
    static final Map<BlockPos,Panel> screens=new LinkedHashMap<>();
    static final Machine idle=new Machine();
    static int serial;

    static void reset(){
        for(Panel p:screens.values())p.close();
        screens.clear();Wall.clear();
    }
    static class Panel {
        final Wall wall;
        final ResourceLocation texture=new ResourceLocation("relay","screen/"+serial++);
        final int width,height;
        double x,y;
        long seen,last;
        int app=-1;
        TextureTarget target;
        Terminal ui;
        final Dashboard board;
        boolean showing(){return Dashboard.mode(wall)>0;}
        boolean dirty=true;
        Panel(Wall wall){
            this.wall=wall;
            double aspect=(double)wall.width()/wall.height();
            width=(int)Math.min(540,Math.max(326,aspect*256));
            height=(int)Math.min(366,Math.max(202,width/aspect));
            board=new Dashboard(wall,width,height);
            x=width*.5;y=height*.5;
            seen=System.nanoTime();
        }
        void close(){
            if(target!=null){
                mc.getTextureManager().release(texture);
                target.destroyBuffers();
                target=null;
            }
        }
        void ensure(boolean use){
            Machine machine=use?Terminal.disk(wall.host()):Terminal.disks.getOrDefault(wall.host(),idle);
            if(ui==null||ui.m!=machine){
                ui=new Terminal(machine,wall.origin(),wall.host()){
                    public void onClose(){
                        if(mc.screen instanceof Control c && c.panel==Panel.this)c.onClose();
                        else go(0);
                    }
                };
                ui.init(mc,width+12,height+12);
                app=machine.app;
                dirty=true;
            }
            if(app!=machine.app){
                ui.menu=false;
                ui.rebuild();
                app=machine.app;
                dirty=true;
            }
        }
        void click(){
            ensure(true);
            if(showing()){board.click(x,y);dirty=true;return;}
            ui.updateState();
            ui.mouseClicked(x+6,y+6,0);
            ui.mouseReleased(x+6,y+6,0);
            app=ui.m.app;
            dirty=true;
        }
        void move(double dx,double dy){
            x=Math.max(0,Math.min(width-1,x+dx));
            y=Math.max(0,Math.min(height-1,y+dy));
            dirty=true;
        }
        void paint(float partial){
            ensure(false);
            if(target==null){
                target=new TextureTarget(width*2,height*2,true,Minecraft.ON_OSX);
                target.setClearColor(0,0,0,1);
                mc.getTextureManager().register(texture,new AbstractTexture(){
                    public void load(ResourceManager resources){}
                    public int getId(){return target.getColorTextureId();}
                    public void releaseId(){}
                });
            }
            var mv=RenderSystem.getModelViewStack();
            mv.pushPose();
            RenderSystem.backupProjectionMatrix();
            try{
                target.clear(Minecraft.ON_OSX);
                target.bindWrite(true);
                RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(6,width+6,height+6,6,1000,21000),VertexSorting.ORTHOGRAPHIC_Z);
                mv.setIdentity();mv.translate(0,0,-11000);
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setShaderColor(1,1,1,1);
                RenderSystem.enableDepthTest();
                GuiGraphics g=new GuiGraphics(mc,mc.renderBuffers().bufferSource()){
                    public int guiWidth(){return width+12;}
                    public int guiHeight(){return height+12;}
                    public void enableScissor(int a,int b,int c,int d){
                        flush();RenderSystem.enableScissor(2*(a-6),2*(height+6-d),2*(c-a),2*(d-b));
                    }
                    public void disableScissor(){flush();RenderSystem.disableScissor();}
                };
                boolean pinned=showing();
                boolean control=mc.screen instanceof Control c&&c.panel==this;
                if(pinned)board.draw(g,x,y,control);
                else ui.render(g,(int)x+6,(int)y+6,partial);
                g.flush();
                if(!pinned||control){
                g.pose().pushPose();g.pose().translate((int)x+6,(int)y+6,600);
                for(int i=0;i<ARROW.length;i++){
                    String row=ARROW[i];
                    for(int j=0;j<row.length();j++)if(row.charAt(j)!=' ')g.fill(j,i,j+1,i+1,row.charAt(j)=='#'?0xff071221:0xffffffff);
                }
                g.pose().popPose();g.flush();
                }
                dirty=false;last=System.nanoTime();
            }finally{
                RenderSystem.disableScissor();
                mv.popPose();RenderSystem.applyModelViewMatrix();
                RenderSystem.restoreProjectionMatrix();
                mc.getMainRenderTarget().bindWrite(true);
                RenderSystem.setShaderColor(1,1,1,1);
                RenderSystem.enableDepthTest();
            }
        }
    }
    static final String[] ARROW={"#","##","#.#","#..#","#...#","#....#","#.....#","#......#","#.......#","#....####","#..#..#","#.# #.#","##  #..#","#    #.#","     ##"};
    static Panel panel(Wall wall){
        if(Terminal.level!=mc.level){Terminal.clear();Terminal.level=mc.level;}
        Panel p=screens.get(wall.origin());
        if(p!=null&&!wall.equals(p.wall)){p.close();screens.remove(wall.origin());p=null;}
        if(p==null){
            if(screens.size()>=24)return null;
            p=new Panel(wall);screens.put(wall.origin(),p);
        }
        p.seen=System.nanoTime();
        return p;
    }
    static void draw(Wall wall,BlockPos pos,Direction face,PoseStack pose,MultiBufferSource buffers){
        Panel p=panel(wall);
        if(p==null||p.target==null)return;
        int col=wall.column(pos),row=wall.row(pos);
        float edge=.027f;
        float a=col==0?edge:0,b=row==0?edge:0,c=col==wall.width()-1?1-edge:1,d=row==wall.height()-1?1-edge:1;
        float u=(col+a-edge)/(wall.width()-2*edge),v=1-(row+b-edge)/(wall.height()-2*edge);
        float u2=(col+c-edge)/(wall.width()-2*edge),v2=1-(row+d-edge)/(wall.height()-2*edge);
        pose.pushPose();
        pose.translate(.5,.5,.5);
        pose.mulPose(Axis.YP.rotationDegrees(-face.toYRot()));
        var consumer=buffers.getBuffer(RenderType.entityCutoutNoCull(p.texture));
        vertex(consumer,pose,a,b,u,v);vertex(consumer,pose,a,d,u,v2);
        vertex(consumer,pose,c,d,u2,v2);vertex(consumer,pose,c,b,u2,v);
        pose.popPose();
    }
    static void vertex(VertexConsumer out,PoseStack pose,float x,float y,float u,float v){
        out.vertex(pose.last().pose(),x-.5f,.5f-y,.502f).color(255,255,255,255).uv(u,v)
            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).normal(0,1,0).endVertex();
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
        if(e.phase!=TickEvent.Phase.START||screens.isEmpty()||mc.level==null||mc.getOverlay()!=null)return;
        long now=System.nanoTime();
        for(Iterator<Panel> it=screens.values().iterator();it.hasNext();){
            Panel p=it.next();
            boolean active=mc.screen instanceof Control c&&c.panel==p;
            if(!active&&now-p.seen>2000000000L){p.close();it.remove();continue;}
            if(active||p.dirty||now-p.last>200000000L)p.paint(e.renderTickTime);
        }
    }
    @SubscribeEvent public static void update(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        for(Panel p:screens.values())if(p.ui!=null)p.ui.updateState();
    }
    static void control(BlockPos pos,BlockHitResult hit){
        if(mc.screen!=null||mc.level==null||!(mc.level.getBlockEntity(pos) instanceof Port port))return;
        Wall w=Wall.find(port);
        if(w==null)return;
        if(!w.error().isEmpty()){Cable.tell(mc.player,w.error());return;}
        Panel p=panel(w);
        if(p==null)return;
        p.ensure(true);
        mc.setScreen(new Control(p));
        Cable.tell(mc.player,"Desktop control   /   Right-click or Esc to exit");
    }
    @SubscribeEvent public static void crosshair(RenderGuiOverlayEvent.Pre e){
        if(e.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())&&mc.screen instanceof Control)e.setCanceled(true);
    }
    static class Control extends Screen {
        final Panel panel;
        double prevX,prevY;
        long start;
        boolean left;
        Control(Panel p){super(Terminal.txt("Monitor"));panel=p;}
        protected void init(){
            long window=mc.getWindow().getWindow();
            GLFW.glfwSetInputMode(window,GLFW.GLFW_CURSOR,GLFW.GLFW_CURSOR_DISABLED);
            prevX=mc.mouseHandler.xpos();prevY=mc.mouseHandler.ypos();
        }
        public void removed(){
            GLFW.glfwSetInputMode(mc.getWindow().getWindow(),GLFW.GLFW_CURSOR,GLFW.GLFW_CURSOR_NORMAL);
            panel.ui.m.save();
        }
        public boolean isPauseScreen(){return false;}
        public void render(GuiGraphics g,int x,int y,float dt){}
        public void tick(){
            if(mc.level==null||!mc.isWindowActive()||mc.player==null||!mc.player.isAlive()||
                !(mc.level.getBlockEntity(panel.wall.origin()) instanceof Port port)||!port.getBlockState().is(Relay.MON.get())||!panel.wall.equals(Wall.find(port)))onClose();
        }
        public void mouseMoved(double x,double y){
            double nx=x*mc.getWindow().getScreenWidth()/mc.getWindow().getGuiScaledWidth(),ny=y*mc.getWindow().getScreenHeight()/mc.getWindow().getGuiScaledHeight();
            panel.move((nx-prevX)*.53,(ny-prevY)*.53);
            prevX=nx;prevY=ny;
        }
        public boolean mouseClicked(double x,double y,int button){
            if(button==1){onClose();return true;}
            if(button==0){left=true;start=System.nanoTime();}
            return true;
        }
        public boolean mouseReleased(double x,double y,int button){
            if(button==0&&left&&System.nanoTime()-start<350000000L)panel.click();
            left=false;
            return true;
        }
        public boolean mouseScrolled(double x,double y,double delta){
            if(panel.showing()){panel.board.scroll(panel.x,delta);return true;}
            return panel.ui.mouseScrolled(panel.x+6,panel.y+6,delta);
        }
        public boolean keyPressed(int key,int scan,int mods){
            if(key==256){onClose();return true;}
            if(panel.showing()){if(key==262||key==263)panel.board.cycle(key==262?1:-1);return true;}
            panel.ui.keyPressed(key,scan,mods);return true;
        }
        public boolean keyReleased(int key,int scan,int mods){return panel.showing()||panel.ui.keyReleased(key,scan,mods);}
        public boolean charTyped(char ch,int mods){return panel.showing()||panel.ui.charTyped(ch,mods);}
    }
}


