package dev.realm.frontier.fleet;

import static dev.realm.frontier.fleet.HelmPackets.*;
import dev.realm.frontier.Frontier;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Smoke-only key state. No native input, window focus requests or direct control packets. */
@EventBusSubscriber(modid=Frontier.ID,value=Dist.CLIENT)
public final class HelmProof {
    private HelmProof() {}
    private static int requested=-1, previous=-1;
    private static boolean clicked, confirmed, restoreFocus, loggedFocus;
    private static Consumer<Status> original;

    private static Object field(Class<?> owner,String name) {
        try {
            var field=owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch(ReflectiveOperationException failure) {
            throw new AssertionError("Helm smoke field "+name,failure);
        }
    }
    private static boolean isolated(Minecraft mc) {
        var server=mc.getSingleplayerServer();
        return Boolean.getBoolean("realm.smoke") && mc.isSameThread()
            && mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("smoke-game-dev4")
            && mc.player!=null && mc.level!=null && server!=null && server.isSingleplayer()
            && !server.isPublished() && server.getWorldData().getLevelName().startsWith("Proof-")
            && server.isSingleplayerOwner(mc.player.getGameProfile());
    }
    private static Status current() { return (Status)field(HelmClient.class,"helm"); }

    public static boolean active() {
        return isolated(Minecraft.getInstance()) && current()!=null;
    }
    /** Distinguish the server's explicit session-zero reply from a client-side timeout. */
    public static boolean exitConfirmed() { return confirmed && !active(); }

    /** Hold this input until the next call. Automatic neutral sample when a helm is first acquired. */
    @SuppressWarnings("unchecked")
    public static void keys(int bits) {
        var mc=Minecraft.getInstance();
        if(!isolated(mc))throw new IllegalStateException("Helm input requires the isolated single-player proof client");
        if(original==null) {
            var next=(Consumer<Status>)field(HelmPackets.class,"display");
            original=next;
            HelmPackets.displayOn(status->{
                next.accept(status);
                if(clicked && status.session()==0 && current()==null) {
                    confirmed=true;
                    System.out.println("REALM_PROOF HELM session-zero acknowledgement");
                }
            });
        }
        if(requested!=EXIT && bits==EXIT) {clicked=false;confirmed=false;}
        if(bits!=EXIT)clicked=false;
        requested=normalize(bits);
    }

    private static void map(Minecraft mc,int bits) {
        var o=mc.options;
        o.keyUp.setDown((bits&FORWARD)!=0);
        o.keyDown.setDown((bits&BACK)!=0);
        o.keyLeft.setDown((bits&LEFT)!=0);
        o.keyRight.setDown((bits&RIGHT)!=0);
        o.keyJump.setDown((bits&BRAKE)!=0);
    }

    private static void sample(Minecraft mc) {
        var input=(Controls)field(HelmClient.class,"controls");
        map(mc,input==null || input.waiting() ? 0 : requested);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeMovement(ClientTickEvent.Pre event) {
        if(requested<0)return;
        var mc=Minecraft.getInstance();
        if(!isolated(mc)) {release();return;}
        sample(mc);
    }

    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void beforeHelm(ClientTickEvent.Post event) {
        if(requested<0)return;
        var mc=Minecraft.getInstance();
        if(!isolated(mc)) {release();return;}
        sample(mc);
        if(current()==null || mc.screen!=null || mc.getOverlay()!=null || mc.isPaused() || mc.getCameraEntity()!=mc.player)return;
        // Minecraft#setWindowActive only updates a boolean. Restore it in the same Post dispatch.
        if(!mc.isWindowActive()) {
            if(!loggedFocus)System.out.println("REALM_PROOF HELM emulating client focus in Post; OS focus unchanged");
            loggedFocus=true;
            restoreFocus=true;
            mc.setWindowActive(true);
        }
        if(requested==EXIT && !clicked) {
            var leave=(KeyMapping)field(HelmClient.class,"LEAVE");
            if(leave.isUnbound())throw new AssertionError("Unbound leave helm key");
            clicked=true;
            KeyMapping.click(leave.getKey());
        }
    }

    private static void resetFocus(Minecraft mc) {
        if(restoreFocus) {mc.setWindowActive(false);restoreFocus=false;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void afterHelm(ClientTickEvent.Post event) {
        if(requested<0)return;
        var mc=Minecraft.getInstance();
        resetFocus(mc);
        var hud=current();
        if(hud==null)return;
        var input=(Controls)field(HelmClient.class,"controls");
        if(input!=null && input.sent()!=previous) {
            previous=input.sent();
            System.out.println("REALM_PROOF HELM client bits="+previous+" ship="+hud.title()+" speed10="+hud.speed()
                +" bearing="+hud.bearing()+" fuelSeconds="+hud.fuel());
        }
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {release();}
    public static void release() {
        if(requested<0)return;
        var mc=Minecraft.getInstance();
        resetFocus(mc);
        map(mc,0);
        if(original!=null)displayOn(original);
        original=null;
        requested=previous=-1;
        clicked=confirmed=loggedFocus=false;
    }
}
