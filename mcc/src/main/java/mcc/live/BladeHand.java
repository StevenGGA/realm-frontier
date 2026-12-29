package mcc.live;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/** First-person choreography for the local caster. */
final class BladeHand {
    // Position is the centre of a handheld model in view space. Orient around
    // its grip line so the point can sweep a much wider arc than the wrist.
    private record Pose(float t, float x, float y, float z, float roll, float yaw, float pitch) {}
    private static final Pose[] CUTS = {
        new Pose(0,     .631f,-.320f,-.649f,   0,  0,   0),
        new Pose(.116f, .050f,-.438f,-.704f,  83, 74, -25), // low draw
        new Pose(.203f, .644f,-.046f,-.766f, -38, 46, -42),
        new Pose(.254f, .627f, .018f,-.728f, -18, 37, -28),
        new Pose(.365f,-.484f,-.271f,-.675f, 107, 87, -22), // backhand
        new Pose(.408f,-.423f,-.315f,-.766f, 101, 95, -39),
        new Pose(.518f, .537f,-.223f,-.737f, -65, 47, -44),
        new Pose(.635f, .555f,-.069f,-.688f,   5, 57, -14), // moment of suspension
        new Pose(.691f, .539f,-.052f,-.688f,   9, 62, -13),
        new Pose(.774f,-.491f,-.352f,-.658f, 103, 98, -32), // release
        new Pose(.899f,-.360f,-.361f,-.743f,  97, 92, -27),
        new Pose(1.06f, .185f,-.462f,-.686f,  81, 55, -25), // return along the belt
        new Pose(1.20f, .631f,-.320f,-.649f,   0,  0,   0)
    };
    private static final Pose[] DRAW = {
        CUTS[0],
        new Pose(.160f,-.221f,-.410f,-.730f,  98, 85, -32),
        new Pose(.295f,-.260f,-.409f,-.735f,  96, 89, -35),
        new Pose(.385f, .660f, .061f,-.770f, -48, 56, -32), // impact at tick seven
        new Pose(.555f, .659f, .057f,-.775f, -50, 57, -30),
        new Pose(.827f, .558f,-.234f,-.747f, -25, 49, -38),
        new Pose(.988f, .480f,-.474f,-.685f,  24, 44, -35),
        CUTS[CUTS.length-1]
    };

    private static float ease(float f) {
        f = Mth.clamp(f, 0, 1);
        return f * f * (3 - 2 * f);
    }

    static void render(RenderHandEvent event, float seconds) {
        animate(event,seconds,CUTS);
    }

    static void single(RenderHandEvent event, float seconds) {
        animate(event,seconds,DRAW);
    }

    private static void animate(RenderHandEvent event, float seconds, Pose[] keys) {
        if (!(seconds > 0 && seconds < 1.2f) || event.isCanceled()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || player.isUsingItem()
                || player.isScoping() || player.isAutoSpinAttack() || mc.getCameraEntity() != player
                || !mc.options.getCameraType().isFirstPerson()) return;
        ItemStack stack = event.getItemStack();
        if (player.getMainHandItem().isEmpty() || player.getMainHandItem().getItem() instanceof MapItem
                || stack.isEmpty() || stack.getItem() instanceof MapItem || stack.getItem() instanceof CrossbowItem
                || !ItemStack.isSameItem(stack, player.getItemInHand(event.getHand()))) return;

        boolean main = event.getHand() == InteractionHand.MAIN_HAND;
        boolean left = (player.getMainArm() == HumanoidArm.LEFT) == main;
        int hand = left ? -1 : 1;
        float active = ease(seconds / .12f) * ease((1.20f - seconds) / .17f);
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        try {
            int light = event.getPackedLight();
            float equip = event.getEquipProgress() * -.6f;
            if (main) {
                int index = 1;
                while (seconds > keys[index].t) index++;
                Pose a = keys[index - 1], b = keys[index];
                float k = ease((seconds - a.t) / (b.t - a.t));
                ps.translate(hand * Mth.lerp(k, a.x, b.x),
                        Mth.lerp(k, a.y, b.y) + equip * (1 - active), Mth.lerp(k, a.z, b.z));
                ps.mulPose(Axis.ZP.rotationDegrees(hand * Mth.lerp(k, a.roll, b.roll)));
                ps.mulPose(Axis.YP.rotationDegrees(hand * Mth.lerp(k, a.yaw, b.yaw)));
                ps.mulPose(Axis.XP.rotationDegrees(Mth.lerp(k, a.pitch, b.pitch)));
                // Cancel the handheld display translation at the centre of rotation.
                ps.translate(-hand * 1.13f / 16, -.20f, -1.13f / 16);
                float distance = keys == DRAW ? Math.abs(seconds - .35f)
                        : Math.min(Math.min(Math.abs(seconds - .16f), Math.abs(seconds - .31f)),
                        Math.min(Math.abs(seconds - .47f), Math.abs(seconds - .75f)));
                int floor = Math.round(active * 8 + 7 * ease(1 - distance / .065f));
                light = LightTexture.pack(Math.max(floor, LightTexture.block(light)), LightTexture.sky(light));
            } else {
                // Pull the torch or shield out of the path of the crossing blade.
                ps.translate(hand * (.56f + .09f * active), -.52f + equip - .36f * active, -.72f);
                ps.mulPose(Axis.ZP.rotationDegrees(-hand * 18 * active));
            }
            mc.gameRenderer.itemInHandRenderer.renderItem(player, stack,
                    left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                    left, ps, event.getMultiBufferSource(), light);
            event.setCanceled(true);
        } finally {
            ps.popPose();
        }
    }
}
