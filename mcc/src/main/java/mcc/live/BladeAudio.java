package mcc.live;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** One positional sound per visual accent. No server registry or gameplay timer. */
final class BladeAudio {
    private static final ResourceLocation[] CUES = {
        cue("draw"), cue("cut1"), cue("cut2"), cue("cut3"), cue("finish")
    };

    private BladeAudio() {}

    private static ResourceLocation cue(String name) {
        return ResourceLocation.fromNamespaceAndPath("mcc", "blade_" + name);
    }

    static void play(int phase, Vec3 center) {
        if (phase < 0 || phase >= CUES.length || center == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;

        var audio = mc.getSoundManager();
        if (audio.getSoundEvent(CUES[phase]) == null) return;
        audio.play(new SimpleSoundInstance(CUES[phase], SoundSource.PLAYERS,
            1f, 1f, SoundInstance.createUnseededRandom(), false, 0,
            SoundInstance.Attenuation.LINEAR, center.x, center.y, center.z, false));
    }
}
