package dev.relay;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="relay",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public class Display implements BlockEntityRenderer<Port> {
    static final ResourceLocation WHITE=new ResourceLocation("relay","textures/white.png");
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerBlockEntityRenderer(Relay.PORT.get(),context->new Display());
    }
    static void vertex(VertexConsumer v,PoseStack p,Vec3 a,int rgb,int light){
        v.vertex(p.last().pose(),(float)a.x,(float)a.y,(float)a.z).color(rgb>>16&255,rgb>>8&255,rgb&255,255)
            .uv(.5f,.5f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(p.last().normal(),0,1,0).endVertex();
    }
    static void wire(PoseStack pose,MultiBufferSource buffers,Vec3 a,Vec3 b,int color,int light){
        var v=buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        Vec3 delta=b.subtract(a);
        double sag=Math.min(.29,delta.horizontalDistance()*.085);
        Vec3 u=delta.horizontalDistance()<.01?new Vec3(1,0,0):new Vec3(-delta.z,0,delta.x).normalize();
        Vec3[] last=null;
        int steps=delta.length()<.25?2:24;
        for(int i=0;i<=steps;i++){
            double t=i/(double)steps;
            Vec3 center=a.lerp(b,t).add(0,-4*sag*t*(1-t),0);
            Vec3 w=delta.add(0,-4*sag*(1-2*t),0).cross(u).normalize();
            double r=i<=1||i>=steps-1?.054:.029;
            Vec3[] ring=new Vec3[6];
            for(int j=0;j<6;j++){
                double angle=Math.PI*j/3;
                ring[j]=center.add(u.scale(r*Math.cos(angle))).add(w.scale(r*Math.sin(angle)));
            }
            if(last!=null)for(int j=0;j<6;j++){
                int k=(j+1)%6;
                int c=i==1||i==steps?0x202935:color;
                if(j>=3)c=(c>>1)&0x7f7f7f;
                vertex(v,pose,last[j],c,light);vertex(v,pose,last[k],c,light);
                vertex(v,pose,ring[k],c,light);vertex(v,pose,ring[j],c,light);
            }
            last=ring;
        }
    }
    static Vec3 plug(Port port,boolean power){
        var d=port.getBlockState().getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        return new Vec3(.5+.48*d.getStepX(),power?.38:.66,.5+.48*d.getStepZ());
    }
    static void connection(Port port,BlockPos dest,boolean power,PoseStack pose,MultiBufferSource buffers,int light){
        if(!port.is(dest,power?Relay.OUTLET.get():Relay.PC.get())||!(port.getLevel().getBlockEntity(dest) instanceof Port other))return;
        Vec3 a=plug(port,power),b=plug(other,power).add(Vec3.atLowerCornerOf(dest.subtract(port.getBlockPos())));
        Vec3 start=a.add(a.x-.5,0,a.z-.5).lerp(a,.65);
        Vec3 end=b.add(plug(other,power).x-.5,0,plug(other,power).z-.5).lerp(b,.65);
        int color=power?0xff932d:0x36bcf4;
        wire(pose,buffers,a,start,color,light);
        wire(pose,buffers,start,end,color,light);
        wire(pose,buffers,end,b,color,light);
    }
    public void render(Port port,float dt,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var mc=Minecraft.getInstance();
        if(mc.player==null)return;
        connection(port,port.hdmi,false,pose,buffers,light);
        connection(port,port.power,true,pose,buffers,light);
        var held=mc.player.getMainHandItem();
        if(held.getItem() instanceof Cable cable && port.getBlockPos().equals(Cable.start(held,port.getLevel()))){
            Vec3 hand=mc.player.getEyePosition(dt).add(mc.player.getLookAngle().scale(.6)).add(0,-.32,0).subtract(Vec3.atLowerCornerOf(port.getBlockPos()));
            if(hand.length()<18)wire(pose,buffers,plug(port,cable.power),hand,cable.power?0xff932d:0x36bcf4,light);
        }
        boolean outlet=port.getBlockState().is(Relay.OUTLET.get());
        if(!outlet&&!port.getBlockState().is(Relay.MON.get()))return;
        var face=port.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        pose.pushPose();
        pose.translate(.5,.5,.5);
        pose.mulPose(Axis.YP.rotationDegrees(-face.toYRot()));
        pose.translate(-.406,.397,.502);
        pose.scale(.00625f,-.00625f,.00625f);
        var font=mc.font;
        if(outlet){
            font.drawInBatch(port.on?"ON":"OFF",56,108,port.on?0xff83ffad:0xffff9670,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,15728880);
        }else{
            Wall wall=Wall.find(port);
            if(wall!=null&&wall.error().isEmpty()){
                pose.popPose();
                Panels.draw(wall,port.getBlockPos(),face,pose,buffers);
                return;
            }
            if(wall!=null){
                font.drawInBatch("Check connection",0,0,0xffffbc72,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,15728880);
                int y=16;
                for(var line:font.split(Terminal.txt(wall.error()),128)){
                    font.drawInBatch(line,0,y,0xffedf5ff,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,15728880);
                    y+=10;
                }
            }
        }
        pose.popPose();
    }
}



