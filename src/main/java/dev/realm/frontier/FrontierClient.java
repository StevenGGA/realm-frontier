package dev.realm.frontier;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import com.simibubi.create.content.kinetics.base.ShaftRenderer;

@EventBusSubscriber(modid=Frontier.ID,value=Dist.CLIENT)
public final class FrontierClient {
    @SubscribeEvent public static void notices(net.neoforged.neoforge.client.event.ClientChatReceivedEvent.System e) {
        if(net.minecraft.client.Minecraft.getInstance().screen instanceof LedgerScreen page)
            page.notice(e.getMessage().getString());
    }
    @SubscribeEvent public static void menus(RegisterMenuScreensEvent e) {
        e.register(Frontier.MENU.get(),LedgerScreen::new);
    }
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Frontier.MOTOR_ENTITY.get(),MotorRenderer::new);
    }
    // This generator has no separate Flywheel visual. Draw its axle on both render backends.
    private static final class MotorRenderer extends ShaftRenderer<MotorEntity> {
        MotorRenderer(net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context ctx){super(ctx);}
        @Override protected void renderSafe(MotorEntity be,float ticks,com.mojang.blaze3d.vertex.PoseStack pose,
                net.minecraft.client.renderer.MultiBufferSource buffers,int light,int overlay){
            var axle=getRenderedBlockState(be);
            renderRotatingKineticBlock(be,axle,pose,buffers.getBuffer(getRenderType(be,axle)),light);
        }
    }
}
