package dev.realm.frontier.actions;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.fleet.HelmClient;
import dev.realm.frontier.fleet.HelmPackets;
import dev.realm.frontier.magic.Magic;
import dev.realm.industry.RealmIndustry;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Only modifies the current render. No input, look, swing, channel or server state is written. */
@EventBusSubscriber(modid=Frontier.ID,value=Dist.CLIENT)
public final class ActionClient {
    private static final float RAD=(float)Math.PI/180;
    private static final Map<AbstractClientPlayer,ActionMotion.Gesture> gestures=new WeakHashMap<>();
    private static ActionMotion.Wheel wheel;
    // Optional client diagnostics. Called after the real item transform, never by the server.
    interface FrameProbe { void frame(LocalPlayer player,HumanoidArm arm,int held,int release,float swing); }
    static FrameProbe probe;

    private ActionClient() {}
    private static int bit(InteractionHand hand){return hand==InteractionHand.MAIN_HAND?1:2;}
    private static int sign(HumanoidArm arm){return arm==HumanoidArm.RIGHT?1:-1;}
    private static InteractionHand hand(AbstractClientPlayer p,HumanoidArm arm){
        return p.getMainArm()==arm?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
    }
    private static boolean free(AbstractClientPlayer p) {
        return p.isAlive()&&!p.isSpectator()&&!p.isInvisible()&&!p.isSleeping()&&!p.isPassenger()
            &&!p.isFallFlying()&&!p.isVisuallySwimming()&&!p.isAutoSpinAttack()&&!p.isBlocking();
    }
    @SubscribeEvent public static void track(PlayerTickEvent.Post event) {
        if(!(event.getEntity() instanceof AbstractClientPlayer p))return;
        var g=gestures.get(p);
        boolean casting=p.isUsingItem()&&p.getUseItem().is(Magic.WAND.get());
        if(!casting&&g==null)return;
        if(!free(p)||(!casting&&(p.isUsingItem()||p.swinging))){gestures.remove(p);return;}
        int equipped=(p.getMainHandItem().is(Magic.WAND.get())?1:0)|(p.getOffhandItem().is(Magic.WAND.get())?2:0);
        if(g==null){g=new ActionMotion.Gesture();gestures.put(p,g);}
        if(!g.update(casting?bit(p.getUsedItemHand()):0,equipped,p.getTicksUsingItem()))gestures.remove(p);
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){gestures.clear();wheel=null;}
    @SubscribeEvent public static void clonePlayer(ClientPlayerNetworkEvent.Clone event){gestures.clear();wheel=null;}

    @SubscribeEvent public static void items(RegisterClientExtensionsEvent event) {
        var motion=new Hands();
        if(!event.isItemRegistered(Magic.WAND.get()))event.registerItem(motion,Magic.WAND.get());
        if(!event.isItemRegistered(RealmIndustry.FORGED_KNIFE.get()))event.registerItem(motion,RealmIndustry.FORGED_KNIFE.get());
    }
    private static boolean active(AbstractClientPlayer p,InteractionHand hand,ItemStack stack,float swing) {
        if(!free(p)||!p.getItemInHand(hand).is(stack.getItem()))return false;
        if(stack.is(Magic.WAND.get())){
            var g=gestures.get(p);
            return g!=null&&g.hand==bit(hand)&&(!p.isUsingItem()||p.getUseItem().is(Magic.WAND.get()));
        }
        return stack.is(RealmIndustry.FORGED_KNIFE.get())&&!p.isUsingItem()
            &&hand==p.swingingArm&&swing>0&&swing<1;
    }
    private static float partial(){return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);}
    private static ActionMotion.Pose sample(AbstractClientPlayer p,HumanoidArm arm,float partial,float swing){
        return (p.getItemInHand(hand(p,arm)).is(Magic.WAND.get())?gestures.get(p).at(partial)
            :ActionMotion.slash(swing)).side(sign(arm));
    }
    private static final class Hands implements IClientItemExtensions {
        @Override public ArmPose getArmPose(LivingEntity entity,InteractionHand hand,ItemStack stack){
            return entity instanceof AbstractClientPlayer p&&active(p,hand,stack,p.getAttackAnim(partial()))
                ?ActionArm.GESTURE.getValue():null;
        }
        @Override public boolean applyForgeHandTransform(PoseStack ps,LocalPlayer p,HumanoidArm arm,
                ItemStack stack,float partial,float equip,float swing){
            if(!active(p,hand(p,arm),stack,swing))return false;
            var a=sample(p,arm,partial,swing);
            // The caller already isolates this hand on its own stack. Retain vanilla equip height.
            ps.translate(sign(arm)*.56f+a.x(),-.52f-.6f*equip+a.y(),-.72f+a.z());
            ps.mulPose(Axis.YP.rotationDegrees(a.yaw()));
            ps.mulPose(Axis.XP.rotationDegrees(a.pitch()));
            ps.mulPose(Axis.ZP.rotationDegrees(a.roll()));
            if(probe!=null){
                var g=stack.is(Magic.WAND.get())?gestures.get(p):null;
                probe.frame(p,arm,g==null?0:g.held,g==null?-1:g.release,swing);
            }
            return true;
        }
    }

    /** Invoked from HumanoidModel.setupAnim before vanilla attack/crouch/bob and sleeve/armor copying. */
    static void pose(HumanoidModel<?> model,LivingEntity entity,HumanoidArm arm){
        if(!(entity instanceof AbstractClientPlayer p)||!free(p))return;
        float partial=partial();
        var part=arm==HumanoidArm.RIGHT?model.rightArm:model.leftArm;
        int h=sign(arm);
        if(steering(p)){
            float roll=wheel.turn(partial)*h,reach=wheel.reach(partial);
            part.xRot=(-56+roll*15-reach*12)*RAD;
            part.yRot=h*(-14+reach*5)*RAD;
            part.zRot=h*(5-roll*9)*RAD;
            return;
        }
        var hand=hand(p,arm);
        var stack=p.getItemInHand(hand);
        float swing=p.getAttackAnim(partial);
        if(!active(p,hand,stack,swing))return;
        var a=sample(p,arm,partial,swing);
        float aim=stack.is(Magic.WAND.get())?a.weight():0;
        part.xRot=part.xRot*.5f*(1-a.weight())+(-18+a.lift())*RAD
            +aim*(Math.clamp(model.head.xRot,-.83f,.83f)- (model.crouching?.4f:0));
        part.yRot=a.sweep()*RAD+aim*Math.clamp(model.head.yRot,-.65f,.65f);
        part.zRot=a.twist()*RAD;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void helm(ClientTickEvent.Post e){
        int bits=HelmClient.actionBits();
        if(bits<0||(bits&HelmPackets.EXIT)!=0){wheel=null;return;}
        if(wheel==null)wheel=new ActionMotion.Wheel();
        int turn=(bits&HelmPackets.RIGHT)!=0?1:(bits&HelmPackets.LEFT)!=0?-1:0;
        int throttle=(bits&HelmPackets.FORWARD)!=0?1:(bits&HelmPackets.BACK)!=0?-1:0;
        wheel.update(turn,throttle,(bits&HelmPackets.BRAKE)!=0);
    }
    private static boolean steering(AbstractClientPlayer p) {
        return wheel!=null&&p==Minecraft.getInstance().player&&!p.isUsingItem()&&!p.swinging
            &&p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty()&&free(p);
    }
    // Empty hands have no item extension. RenderLiving.Pre runs after PlayerRenderer has assigned poses.
    // Player.Post is reached even if another listener later cancels the living render.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void wheelPose(RenderLivingEvent.Pre<?,?> e){
        if(wheel==null||!(e.getEntity() instanceof AbstractClientPlayer p)||!steering(p)
            ||!(e.getRenderer() instanceof PlayerRenderer renderer))return;
        var model=renderer.getModel();
        if(model.getClass()==PlayerModel.class&&model.leftArmPose==ArmPose.EMPTY&&model.rightArmPose==ArmPose.EMPTY)
            model.rightArmPose=model.leftArmPose=ActionArm.GESTURE.getValue();
    }
    @SubscribeEvent public static void restore(RenderPlayerEvent.Post e){
        if(wheel==null||e.getEntity()!=Minecraft.getInstance().player)return;
        var model=e.getRenderer().getModel();
        if(model.leftArmPose==ActionArm.GESTURE.getValue()&&model.rightArmPose==ActionArm.GESTURE.getValue())
            model.leftArmPose=model.rightArmPose=ArmPose.EMPTY;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hands(RenderHandEvent e){
        if(wheel==null||e.getHand()!=InteractionHand.MAIN_HAND||!e.getItemStack().isEmpty())return;
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||mc.getCameraEntity()!=p||!steering(p)
            ||!(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)
            ||renderer.getModel().getClass()!=PlayerModel.class)return;
        var ps=e.getPoseStack();
        float turn=wheel.turn(e.getPartialTick()),reach=wheel.reach(e.getPartialTick());
        for(int side=-1;side<=1;side+=2){
            ps.pushPose();
            try {
                ps.translate(side*.50f,-.585f-.11f*turn*side+.06f*reach-e.getEquipProgress()*.6f,-.13f-.07f*reach);
                ps.mulPose(Axis.YP.rotationDegrees(side*23+turn*7));
                ps.mulPose(Axis.XP.rotationDegrees(-52-reach*6));
                ps.mulPose(Axis.ZP.rotationDegrees(side*6-turn*10));
                ps.translate(side*5f/16,-2f/16,0);
                if(side>0)renderer.renderRightHand(ps,e.getMultiBufferSource(),e.getPackedLight(),p);
                else renderer.renderLeftHand(ps,e.getMultiBufferSource(),e.getPackedLight(),p);
            } finally {ps.popPose();}
        }
        e.setCanceled(true);
    }
}
