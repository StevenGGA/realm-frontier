package dev.realm.frontier;

import dev.realm.frontier.magic.*;
import dev.realm.frontier.city.SchoolProof;
import dev.realm.frontier.world.CampaignProof;
import io.redspace.ironsspellbooks.entity.spells.magic_missile.MagicMissileProjectile;
import io.redspace.ironsspellbooks.entity.spells.black_hole.BlackHole;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

final class LineageProof {
    private int phase,tick;
    private CompletableFuture<?> task;
    private static volatile int missiles,visible;
    private static volatile int singularity,rendered;
    private int ink;
    static void spawned(EntityJoinLevelEvent event){
        if(event.getEntity() instanceof BlackHole){
            if(event.getLevel().isClientSide)rendered++;else singularity++;
        }
        if(event.getEntity() instanceof MagicMissileProjectile){
            if(event.getLevel().isClientSide)visible++;else missiles++;
        }
    }
    private void next(){System.out.println("LINEAGE STEP "+phase+" done");phase++;tick=0;}
    private void photo(Minecraft m,String id){Screenshot.grab(m.gameDirectory,id+".png",m.getMainRenderTarget(),s->{});}
    private void click(Minecraft m,String prefix){
        if(m.player.containerMenu instanceof Panel page){
            for(int i=0;i<page.size();i++)if(page.icon(i).getHoverName().getString().startsWith(prefix)){
                if(!(m.screen instanceof LedgerScreen screen))return;
                if(page.icon(i).has(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE))
                    throw new AssertionError("inactive button "+prefix);
                try{
                    var boxes=LedgerScreen.class.getDeclaredField("boxes");
                    boxes.setAccessible(true);
                    for(Object box:(java.util.List<?>)boxes.get(screen)){
                        if(field(box,"id")!=i)continue;
                        if(!screen.mouseClicked(field(box,"x")+field(box,"w")/2.,field(box,"y")+field(box,"h")/2.,0))
                            throw new AssertionError("ignored click "+prefix);
                        System.out.println("LINEAGE UI left click index="+i+" phase="+phase);
                        next();return;
                    }
                }catch(ReflectiveOperationException e){throw new AssertionError(e);}
            }
        }
    }
    private static int field(Object box,String key) throws ReflectiveOperationException {
        var f=box.getClass().getDeclaredField(key);f.setAccessible(true);return f.getInt(box);
    }
    boolean step(Minecraft m,String name,boolean reload){
        if(++tick>325){
            m.options.keyUse.setDown(false);
            throw new AssertionError("lineage phase "+phase+" server missiles "+missiles+" client "+visible+" inventory "+m.player.getInventory().items);
        }
        if(tick<8)return false;
        var inv=m.player.getInventory();
        if(reload&&phase==6&&tick<80)return false;
        switch(phase){
            case 0 -> {
                for(int i=0;i<9;i++)if(inv.getItem(i).is(Frontier.FOLIO.get())){
                    inv.selected=i;m.gameMode.useItem(m.player,InteractionHand.MAIN_HAND);next();break;
                }
            }
            case 1 -> click(m,"星墨术库");
            case 2 -> {
                if(tick==16)photo(m,"lineage-archive");
                if(tick>=19)click(m,"魔法飞弹 · 领首卷");
            }
            case 3 -> {m.player.closeContainer();m.player.setXRot(-30);next();}
            case 4 -> {
                for(int i=0;i<9;i++)if(BuiltInRegistries.ITEM.getKey(inv.getItem(i).getItem()).toString().equals("irons_spellbooks:scroll")){
                    inv.selected=i;m.player.setXRot(-32);
                    m.gameMode.useItem(m.player,InteractionHand.MAIN_HAND);
                    m.options.keyUse.setDown(true);next();break;
                }
            }
            case 5 -> {
                if(tick==8||tick==17||tick==28)photo(m,"lineage-missile-"+tick);
                if(tick<70&&!m.player.getMainHandItem().isEmpty())m.options.keyUse.setDown(true);
                else m.options.keyUse.setDown(false);
                if(tick>36&&missiles>0&&visible>0&&m.player.getMainHandItem().isEmpty()){
                    System.out.println("LINEAGE CAST PASS consumed scroll, server "+missiles+" client "+visible);
                    next();
                }
            }
            case 6 -> {
                if(task==null){
                    var server=m.getSingleplayerServer();
                    var id=m.player.getUUID();
                    var expected=m.gameDirectory.toPath().toAbsolutePath().normalize().resolve("saves").resolve(name);
                    task=server.submit(()->{
                        if(!Boolean.getBoolean("realm.smoke")||!Boolean.getBoolean("realm.lineage")||!name.startsWith("Proof-")
                            || !server.isSingleplayer()||server.isPublished()||server.getPlayerCount()!=1
                            || !name.equals(server.getWorldData().getLevelName())
                            || !expected.endsWith(Path.of("smoke-game-dev4","saves",name))
                            || !expected.equals(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()))
                            throw new AssertionError("wrong world");
                        var p=server.getPlayerList().getPlayer(id);
                        if(p==null||p.isFakePlayer()||!p.isAlive()||p.isCreative()||p.isSpectator())throw new AssertionError("not survival");
                        ArchiveProof.check(p,reload);
                        if(reload){
                            SchoolProof.reload(p); ArtsProof.reload(p); CampaignProof.reload(p);
                            ink=p.getInventory().countItem(Lineage.INK.get());
                            for(int i=0;i<4;i++){
                                dev.realm.frontier.world.Banners.open(p);
                                Panel ledger=(Panel)p.containerMenu;
                                for(int j=0;j<ledger.size();j++)if(ledger.icon(j).getHoverName().getString().startsWith("领取星墨")){
                                    if(!ledger.clickMenuButton(p,j))throw new AssertionError("claim denied");
                                    break;
                                }
                            }
                            if(p.getInventory().countItem(Lineage.INK.get())!=ink+4)throw new AssertionError("claim 4");
                            var high=p.serverLevel().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,p.blockPosition());
                            if(high.getY()>=p.getY()&&p.serverLevel().getBlockState(high.below()).isCollisionShapeFullBlock(p.serverLevel(),high.below())){
                                p.teleportTo(high.getX()+.5,high.getY(),high.getZ()+.5);
                                System.out.println("LINEAGE assisted roof viewpoint "+high);
                            }
                            Lineage.open(p);
                        }
                        else { SchoolProof.prepare(p); ArtsProof.prepare(p); ArtsProof.actions(p); CampaignProof.prepare(p); }
                    });
                }else if(task.isDone()){
                    task.join();task=null;tick=0;
                    System.out.println("LINEAGE PASS archive, school, workshops and arts reload="+reload);
                    if(!reload)return true;
                    next();
                }
            }
            case 7 -> {
                if(tick==22) photo(m,"lineage-six");
                if(tick>=25)click(m,"黑洞 · 4 星墨");
            }
            case 8 -> {
                m.player.closeContainer();
                outer:for(int angle=14;angle<88;angle+=7)for(int y=0;y<360;y+=24){
                    m.player.setXRot(-angle);m.player.setYRot(y);
                    if(m.player.pick(23,1,false).getType()==net.minecraft.world.phys.HitResult.Type.MISS)break outer;
                }
                next();
            }
            case 9 -> {
                for(int i=0;i<9;i++)if(BuiltInRegistries.ITEM.getKey(inv.getItem(i).getItem()).toString().equals("irons_spellbooks:scroll")){
                    if(inv.countItem(Lineage.INK.get())!=ink)throw new AssertionError("black hole price");
                    inv.selected=i;
                    // LONG casts begin on a single click. Sending repeated clicks from the synthetic key can restart them.
                    m.options.keyUse.setDown(false);m.gameMode.useItem(m.player,InteractionHand.MAIN_HAND);next();break;
                }
            }
            case 10 -> {
                if(tick%35==0)System.out.println("LINEAGE cast tick="+tick+" active="+io.redspace.ironsspellbooks.player.ClientMagicData.isCasting()+" black holes="+singularity+" seen="+rendered);
                if(tick==70||tick==106||tick==128||tick==155)photo(m,"lineage-hole-"+tick);
                if(tick>160&&rendered>0&&singularity>0&&m.player.getMainHandItem().isEmpty()){
                    System.out.println("LINEAGE BLACK HOLE PASS six seals, four claimed ink, consumed, server "+singularity+" client "+rendered);
                    return true;
                }
            }
        }
        return false;
    }
}
