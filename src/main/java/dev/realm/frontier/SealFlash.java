package dev.realm.frontier;

import dev.realm.frontier.magic.ForceArt;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

@EventBusSubscriber(modid=Frontier.ID,value=Dist.CLIENT)
public final class SealFlash extends TextureSheetParticle {
    private final SpriteSet strip;
    private SealFlash(ClientLevel level,double x,double y,double z,double vx,double vy,double vz,SpriteSet strip) {
        super(level,x,y,z);
        this.strip=strip;
        lifetime=18;
        xd=vx; yd=.026+Math.abs(vy); zd=vz;
        quadSize=.33f+random.nextFloat()*.15f;
        hasPhysics=false;
        setSpriteFromAge(strip);
    }
    @SubscribeEvent public static void install(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ForceArt.SEAL.get(), strip ->
            (kind,level,x,y,z,vx,vy,vz)-> new SealFlash(level,x,y,z,vx,vy,vz,strip));
    }
    @Override public void tick(){super.tick(); if(isAlive()) {setSpriteFromAge(strip);alpha=Math.min(1f,(lifetime-age)*.17f);}}
    @Override protected int getLightColor(float tick){return 0xf000f0;}
    @Override public ParticleRenderType getRenderType(){return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
}
