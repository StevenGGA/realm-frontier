package mcc.live;

import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import static java.lang.Math.*;

/** Camera-relative world mesh. One batch for all nearby casts, never writes world depth. */
final class BladeMesh implements AutoCloseable {
    final Vec3 eye,right,up;
    boolean first;
    final Matrix4f view;
    final BufferBuilder buf;
    int triangles;
    static final Vec3 Y=new Vec3(0,1,0), X=new Vec3(1,0,0), Z=new Vec3(0,0,1);
    BladeMesh(RenderLevelStageEvent e){
        eye=e.getCamera().getPosition(); view=e.getModelViewMatrix();
        var left=e.getCamera().getLeftVector();var top=e.getCamera().getUpVector();
        right=new Vec3(-left.x,-left.y,-left.z); up=new Vec3(top.x,top.y,top.z);
        buf=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
    }
    static double sat(double x){return max(0,min(1,x));}
    static double ease(double x){x=sat(x);return x*x*(3-2*x);}
    static Vec3 radial(Vec3 a,Vec3 b,double angle){return a.scale(cos(angle)).add(b.scale(sin(angle)));}
    void vertex(Vec3 v,int color){
        buf.addVertex(view,(float)(v.x-eye.x),(float)(v.y-eye.y),(float)(v.z-eye.z)).setColor(color);
    }
    void tri(Vec3 a,Vec3 b,Vec3 c,int rgb,double alpha){
        if(alpha<.004||triangles>=45000)return;
        int color=(int)(min(1,alpha)*255)<<24 | (rgb&0xffffff);
        vertex(a,color);vertex(b,color);vertex(c,color);triangles++;
    }
    void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,double alpha){
        tri(a,b,c,rgb,alpha);tri(a,c,d,rgb,alpha);
    }
    void line(Vec3 a,Vec3 b,double w,int rgb,double alpha){
        if(w<.0001||alpha<.004)return;
        Vec3 across=b.subtract(a).cross(eye.subtract(a)).normalize().scale(w*.5);
        quad(a.subtract(across),a.add(across),b.add(across),b.subtract(across),rgb,alpha);
    }
    void glow(Vec3 a,Vec3 b,double w,int rgb,double alpha){
        if(w<.0001||alpha<.004)return;
        line(a,b,w*4.5,rgb,alpha*.11);
        line(a,b,w*1.9,rgb,alpha*.33);
        line(a,b,w,rgb,alpha);
        line(a,b,w*.34,0xfffff8,alpha*.93);
    }
    void ring(Vec3 o,Vec3 a,Vec3 b,double r,double w,int rgb,double alpha){
        if(r<.002 || alpha<.004)return;
        int count=r>2?56:32;
        Vec3 last=o.add(a.scale(r));
        for(int j=1;j<=count;j++){
            var next=o.add(radial(a,b,TAU*j/count).scale(r));
            line(last,next,w*3,rgb,alpha*.16);line(last,next,w,rgb,alpha);
            last=next;
        }
    }
    void star(Vec3 at,double s,int rgb,double alpha) {
        if(s<=.0001||alpha<.004)return;
        for(int j=0;j<4;j++){
            var d=radial(right,up,j*PI/2);
            var u=radial(right,up,j*PI/2+PI/2);
            Vec3 tip=at.add(d.scale(s*(j%2==0?1.0:.65)));
            tri(tip,at.add(u.scale(.16*s)),at.subtract(u.scale(.16*s)),rgb,.29*alpha);
            tri(tip,at.add(u.scale(.067*s)),at.subtract(u.scale(.067*s)),rgb,alpha);
            tri(tip,at.add(u.scale(.03*s)),at.subtract(u.scale(.03*s)),0xffffff,alpha);
        }
    }
    @Override public void close(){
        MeshData data=buf.build();if(data==null)return;
        var shader=RenderSystem.getShader();
        try{
            RenderSystem.enableDepthTest(); RenderSystem.depthMask(false);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferUploader.drawWithShader(data);
        } finally {
            RenderSystem.enableCull();RenderSystem.depthMask(true);RenderSystem.disableBlend();
            if(shader!=null)RenderSystem.setShader(()->shader);
        }
    }
}
