package dev.realm.frontier.fleet;

import static dev.realm.frontier.fleet.HelmPackets.*;
import com.mojang.blaze3d.platform.InputConstants;
import dev.realm.frontier.Frontier;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = Frontier.ID, value = Dist.CLIENT)
public final class HelmClient {
    private static final KeyMapping LEAVE = new KeyMapping("key.realmfrontier.helm_exit",
        KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, KeyMapping.CATEGORY_MOVEMENT);
    private static final String[] DIRECTIONS = {"北", "东北", "东", "东南", "南", "西南", "西", "西北"};
    private static Status helm;
    private static Controls controls;
    private static int silentTicks;
    private static String speed, heading, fuel;

    private HelmClient() {}

    /** Last accepted local command after focus, braking and opposing-key resolution. */
    public static int actionBits() {
        return helm == null || controls == null ? -1 : controls.sent();
    }

    @SubscribeEvent public static void mappings(RegisterKeyMappingsEvent event) {
        event.register(LEAVE);
        HelmPackets.displayOn(HelmClient::receive);
    }

    private static void clear() {
        helm = null;
        controls = null;
        silentTicks = 0;
    }

    private static void receive(Status status) {
        var mc = Minecraft.getInstance();
        if (status.session() == 0 || mc.player == null || mc.level == null) {
            clear();
            return;
        }
        if (helm == null || helm.session() != status.session()) controls = new Controls();
        helm = status;
        silentTicks = 0;
        speed = String.format(Locale.ROOT, "%.1f 格/秒", status.speed() / 10.0);
        heading = DIRECTIONS[(status.bearing() + 22) / 45 % 8] + " " + status.bearing() + "°";
        fuel = String.format(Locale.ROOT, "%d:%02d", status.fuel() / 60, status.fuel() % 60);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }
    @SubscribeEvent public static void respawn(ClientPlayerNetworkEvent.Clone e) { clear(); }

    /** Suppress this input sample, not the key mappings. Vanilla rebuilds the next sample on release. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void movement(MovementInputUpdateEvent event) {
        if (helm == null || event.getEntity() != Minecraft.getInstance().player) return;
        var input = event.getInput();
        input.leftImpulse = input.forwardImpulse = 0;
        input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
    }

    private static int held(Options o) {
        return (o.keyUp.isDown() ? FORWARD : 0) | (o.keyDown.isDown() ? BACK : 0)
            | (o.keyLeft.isDown() ? LEFT : 0) | (o.keyRight.isDown() ? RIGHT : 0)
            | (o.keyJump.isDown() ? BRAKE : 0);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        boolean leave = false;
        while (LEAVE.consumeClick()) leave = true;
        if (helm == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getConnection() == null || mc.player.isSpectator()
                || !mc.player.isAlive() || (!mc.isPaused() && ++silentTicks > 30)) {
            clear();
            return;
        }
        boolean focused = mc.screen == null && mc.getOverlay() == null && mc.isWindowActive()
            && !mc.isPaused() && mc.getCameraEntity() == mc.player;
        int bits = controls.tick(focused, held(mc.options), leave);
        if (bits != Controls.SILENT) PacketDistributor.sendToServer(new Control(helm.session(), bits));
    }

    private static String key(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
    }

    private static String state() {
        int bits = controls.sent();
        if (bits == EXIT) return "正在离舵";
        if (controls.waiting()) return "制动 · 松开方向键";
        if (bits == BRAKE) return "制动";
        String steer = (bits & LEFT) != 0 ? "左转" : (bits & RIGHT) != 0 ? "右转" : "";
        return ((bits & FORWARD) != 0 ? "前进 " : (bits & BACK) != 0 ? "后退 " : "空挡 ") + steer;
    }

    private static void label(GuiGraphics g, Font font, String text, int x, int y, int width, int color) {
        String shortText = font.width(text) > width ? font.plainSubstrByWidth(text, Math.max(0, width - 8)) + "…" : text;
        g.drawString(font, shortText, x, y, color, false);
    }

    @SubscribeEvent public static void draw(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (helm == null || mc.player == null || mc.options.hideGui || mc.screen != null) return;
        var g = event.getGuiGraphics();
        var font = mc.font;
        int x = 6, y = 6, width = Math.min(244, g.guiWidth() - 12);
        if (width < 130) return;
        int col = (width - 12) / 3, half = (width - 12) / 2, left = x + 6;
        int teal = 0xff92d6c9, ivory = 0xfff6ebcf, gold = 0xffedba70;
        g.fill(x, y, x + width, y + 65, 0xe112262b);
        g.renderOutline(x, y, width, 65, 0xff627b72);
        g.fill(x, y + 1, x + 2, y + 64, gold);
        label(g, font, helm.title().isBlank() ? "船舵" : helm.title(), left, y + 5, half - 2, gold);
        label(g, font, state(), left + half, y + 5, half, controls.sent() == BRAKE ? gold : teal);
        label(g, font, "航速", left, y + 18, col, teal);
        label(g, font, "航向", left + col, y + 18, col, teal);
        label(g, font, "燃料", left + col * 2, y + 18, col, teal);
        label(g, font, speed, left, y + 28, col - 2, ivory);
        label(g, font, heading, left + col, y + 28, col - 2, ivory);
        label(g, font, fuel, left + col * 2, y + 28, col, helm.fuel() <= 15 ? 0xffffa079 : ivory);
        g.fill(left, y + 39, x + width - 6, y + 40, 0xff446262);
        var o = mc.options;
        label(g, font, key(o.keyUp) + "/" + key(o.keyDown) + " 前进/后退", left, y + 43, half - 2, ivory);
        label(g, font, key(o.keyLeft) + "/" + key(o.keyRight) + " 左转/右转", left + half, y + 43, half, ivory);
        label(g, font, key(o.keyJump) + " 制动", left, y + 54, half - 2, ivory);
        label(g, font, key(LEAVE) + " 离舵", left + half, y + 54, half, gold);
    }
}
