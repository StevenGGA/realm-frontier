package dev.realm.frontier;

import dev.realm.frontier.city.TownProof;
import dev.realm.frontier.magic.SpellProof;
import dev.realm.frontier.world.NationProof;
import dev.realm.industry.RealmIndustry;
import dev.realm.industry.StampingPressBlockEntity;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;

/** Diagnostic fixture. Never included in a distribution. Requires the disposable, non-LAN smoke world. */
final class IntegrationProbe {
    private BlockPos centre,pressPos,motorPos;
    private int phase,waiting;
    private long since;
    private CompletableFuture<Boolean> last;
    private static void require(boolean ok,String error){if(!ok)throw new AssertionError(error);}
    private static void log(String s){System.out.println("REALM_LAB "+s);}
    boolean step(Minecraft mc,String name,boolean reload) {
        var server=mc.getSingleplayerServer();
        if(last!=null){
            if(!last.isDone())return false;
            boolean done=last.join();last=null;if(done)return true;
        }
        var uuid=mc.player.getUUID();
        if(reload&&phase==10){
            mc.options.hideGui=true;mc.player.setYRot(122);mc.player.setXRot(15);
            if(++finish<12)return false;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"estate.png",mc.getMainRenderTarget(),s->{});
            phase=11;finish=0;
        }else if(reload&&phase==12){
            mc.player.setYRot(17);mc.player.setXRot(29);
            if(++finish<14)return false;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"town-view.png",mc.getMainRenderTarget(),s->{});
            mc.options.hideGui=false;return true;
        }
        if(reload&&phase==8&&mc.screen==null&&mc.gameMode!=null){
            mc.player.setYRot(70);mc.player.setXRot(-7);
            if(++finish==4){
                var recipe=mc.level.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.parse("realmindustry:forged_knife")).orElseThrow();
                mc.gameMode.handlePlaceRecipe(mc.player.inventoryMenu.containerId,recipe,false);
            }
            if(finish==6){
                require(mc.player.inventoryMenu.getSlot(0).hasItem(),"knife recipe not ready");
                mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId,0,0,net.minecraft.world.inventory.ClickType.QUICK_MOVE,mc.player);
            }
            if(finish>=16){
                net.minecraft.client.Screenshot.grab(mc.gameDirectory,"finished-home.png",mc.getMainRenderTarget(),s->{});
                phase=9;
            }else return false;
        }
        if(reload&&phase==7&&mc.screen instanceof LedgerScreen screen&&screen.getMenu().gridSize()==25&&!shot) {
            shot=true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"town-grid.png",mc.getMainRenderTarget(),s->{});
        }
        last=server.submit(()->{
            require(!server.isPublished()&&server.isSingleplayer()&&server.getPlayerCount()==1&&name.startsWith("Proof-")
                    &&server.getWorldData().getLevelName().equals(name),"Not an isolated test world");
            var p=server.getPlayerList().getPlayer(uuid);
            require(p!=null&&server.isSingleplayerOwner(p.getGameProfile()),"Missing owner");
            return check(p,reload);
        });
        return false;
    }
    private boolean shot;
    private int finish;

    private static void mixedCrystals(ServerPlayer p,int slowSlot,int driveSlot) {
        var inv=p.getInventory();
        var slow=inv.getItem(slowSlot);
        var drive=inv.getItem(driveSlot);
        require(MotorBlock.rpm(slow)==-8&&MotorBlock.rpm(drive)==16&&FirstDay.Bag.read(p).crystal().rpm()==16,
            "direct drive should choose the suitable crystal, not the first master");
        int blank=inv.getFreeSlot();
        require(blank>=0,"slot for transfer");
        inv.setItem(blank,new ItemStack(Frontier.CRYSTAL.get()));
        int copper=inv.countItem(Items.COPPER_INGOT);
        require(inv.add(new ItemStack(Items.COPPER_INGOT)),"transfer copper");
        Frontier.tab(p,4);
        var panel=(Panel)p.containerMenu;
        require(panel.icon(2).getHoverName().getString().contains("-8 RPM"),"wrong master preview");
        // Simulate the inventory changing after the page was sent. A stale click must only refresh.
        inv.setItem(slowSlot,drive);inv.setItem(driveSlot,slow);
        require(panel.clickMenuButton(p,2)&&panel.icon(2).getHoverName().getString().contains("16 RPM")
              &&inv.countItem(Items.COPPER_INGOT)==copper+1&&inv.getItem(blank).is(Frontier.CRYSTAL.get())
              &&inv.getItem(blank).getCount()==1&&MotorBlock.rpm(inv.getItem(blank))==0,
            "changed master charged a blank or copper");
        p.closeContainer();
        inv.setItem(slowSlot,slow);inv.setItem(driveSlot,drive);
        Frontier.tab(p,4);
        require(p.containerMenu.clickMenuButton(p,2)&&MotorBlock.rpm(inv.getItem(blank))==-8
            &&inv.countItem(Items.COPPER_INGOT)==copper&&MotorBlock.rpm(inv.getItem(slowSlot))==-8
            &&MotorBlock.rpm(inv.getItem(driveSlot))==16,"signed transfer and single copper payment");
        p.closeContainer();
        // Remove only the two low-speed test crystals, leaving the +16 RPM workpiece for the press.
        inv.removeItem(slowSlot,1);inv.removeItem(blank,1);
        log("signed -8 RPM transfer, stale preview no debit, +16 RPM drive selected");
    }

    boolean check(ServerPlayer p,boolean reload) {
        var w=p.serverLevel();var inv=p.getInventory();
        long now=w.getGameTime();
        require(w.getMaxBuildHeight()==1024,"Wrong highlands build ceiling");
        if(phase==1||phase==6&&reload){
            // Teleporting to a loaded block does not make it entity-ticking in the same tick.
            if(!w.isPositionEntityTicking(centre)){
                require(++waiting<=60,"Town never reached entity-ticking after teleport or reload");
                if(waiting==1)log("awaiting natural entity ticking at "+centre);
                return false;
            }
            waiting=0;
        }
        if(reload){
            if(phase==8)return false;
            if(phase==11){
                p.teleportTo(centre.getX()+8.5,centre.getY()+19,centre.getZ()+34.5);
                phase=12;return false;
            }
            if(phase==9){
                var knife=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("realmindustry:forged_knife"));
                require(knife!=Items.AIR&&inv.countItem(knife)==1&&inv.countItem(RealmIndustry.BLADE_BLANK.get())==0,"finished knife");
                log("PASS forged knife, crafting recipe used one blade blank");
                TownProof.grow(p);
                p.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
                p.teleportTo(centre.getX()-.5,centre.getY()+9,centre.getZ()+27.5);
                finish=0;phase=10;
                return false;
            }
            if(phase==7){
                if(now-since<50)return false;
                if(!TownProof.complete(p,now-since>800))return false;
                log("PASS autonomous planning + villager path + construction + material debit + job experience");
                require(inv.add(new ItemStack(Items.STICK)),"handle");
                p.teleportTo(centre.getX()+0.5,centre.getY()+1,centre.getZ()+11.5);
                phase=8;
                return false;
            }
            require(phase==6,"Unexpected restart");
            TownProof.check(p,centre,true);SpellProof.check(p,centre,true);NationProof.check(p,centre,true);
            var press=(StampingPressBlockEntity)w.getBlockEntity(pressPos);
            var motor=(MotorEntity)w.getBlockEntity(motorPos);
            require(press.outputStack().is(RealmIndustry.BLADE_BLANK.get())&&press.outputCount()==1,"lost blade");
            require(Math.abs(motor.getGeneratedSpeed())==16&&Math.abs(press.getSpeed())==16,"lost rotation");
            motor.extract(p);
            require(motor.getGeneratedSpeed()==0&&inv.items.stream().filter(s->MotorBlock.rpm(s)==16).count()==1,"crystal recovery");
            press.takeOutput(p);
            require(press.outputCount()==0&&inv.items.stream().filter(s->s.is(RealmIndustry.BLADE_BLANK.get())).count()==1,"blade transfer");
            log("reload town + citizen + road + spell + nations + kinetic drive + blade + single returns");
            TownProof.zone(p);
            phase=7;since=now;
            return false;
        }
        if(phase==0){
            // Known 65 x 65 grassland on seed 710035. Clear only test vegetation, retain the natural slope.
            centre=new BlockPos(-28,64,44);
            for(int x=-60;x<=4;x+=8)for(int z=12;z<=76;z+=8)w.getChunk(x>>4,z>>4);
            int trees=0;
            for(var pos:BlockPos.betweenClosed(centre.offset(-32,0,-32),centre.offset(32,28,32))){
                var state=w.getBlockState(pos);
                if(state.is(net.minecraft.tags.BlockTags.LOGS)||state.is(net.minecraft.tags.BlockTags.LEAVES)
                    ||state.is(Blocks.SHORT_GRASS)||state.is(Blocks.TALL_GRASS)||state.is(Blocks.FERN)||state.is(Blocks.LARGE_FERN)
                    ||state.is(Blocks.SNOW)||state.is(Blocks.VINE)||state.is(Blocks.BEE_NEST)){
                    w.setBlock(pos.immutable(),Blocks.AIR.defaultBlockState(),2); trees++;
                }
            }
            BlockPos start=centre;
            centre=BlockPos.findClosestMatch(start,4,1,b->{
                if(b.getY()<64||b.getY()>65)return false;
                for(var pos:BlockPos.betweenClosed(b.offset(-2,0,-3),b.offset(3,0,2)))
                    if(!w.getBlockState(pos).isAir()||!w.getBlockState(pos.below()).isSolid())return false;
                return true;
            }).orElseThrow().immutable();
            pressPos=centre.north(2).east(2);motorPos=pressPos.north();
            p.teleportTo(centre.getX()+0.5,centre.getY(),centre.getZ()-1.5);p.setYRot(0);p.setXRot(0);
            log("natural site "+centre+" default height 1024, diagnostic clearing "+trees+" vegetation/snow cells and test supplies");
            phase++;return false;
        }
        if(phase==1){
            TownProof.check(p,centre,false);log("town + camp + settler + paid road");
            SpellProof.check(p,centre,false);log("spell book + 16 RPM");
            NationProof.check(p,centre,false);log("national records");
            int slowSlot=inv.getFreeSlot();
            require(slowSlot>=0,"slot for low-speed master");
            var slow=new ItemStack(Frontier.CRYSTAL.get());
            CustomData.update(DataComponents.CUSTOM_DATA,slow,tag->tag.putInt("rpm",-8));
            inv.setItem(slowSlot,slow);
            require(FirstDay.industry(FirstDay.Bag.read(p).crystal(),0).contains("引炁炉座"),"low-speed boiler guidance");
            require(inv.add(new ItemStack(Frontier.CRYSTAL.get())),"blank");
            require(FirstDay.industry(FirstDay.Bag.read(p).crystal(),16).contains("刻录至空白晶体"),"mixed blank guidance");
            Frontier.tab(p,4);
            require(p.containerMenu.clickMenuButton(p,1),"workshop record");
            p.closeContainer();
            int found=-1;
            for(int i=0;i<9;i++)if(MotorBlock.rpm(inv.getItem(i))==16)found=i;
            require(found>=0,"missing crystal after engraving");
            mixedCrystals(p,slowSlot,found);
            inv.selected=found;
            require(w.setBlockAndUpdate(pressPos,RealmIndustry.STAMPING_PRESS.get().defaultBlockState()),"place press");
            var press=(StampingPressBlockEntity)w.getBlockEntity(pressPos);press.setOwner(p.getUUID());
            require(w.setBlockAndUpdate(motorPos,Frontier.MOTOR.get().defaultBlockState()),"place motor");
            var motor=(MotorEntity)w.getBlockEntity(motorPos);motor.claim(p.getUUID());
            motor.insert(p,InteractionHand.MAIN_HAND);
            require(Math.abs(motor.getGeneratedSpeed())==16&&p.getMainHandItem().isEmpty(),"insert motor");
            since=now;phase++;return false;
        }
        var press=(StampingPressBlockEntity)w.getBlockEntity(pressPos);
        if(phase==2){
            if(now-since<12)return false;
            log("Create speed "+press.getSpeed()+" RPM");
            require(Math.abs(press.getSpeed())==16,"Create link");
            require(inv.add(new ItemStack(Items.IRON_INGOT)),"iron");
            press.interact(p);press.depositInventory(p);
            require(press.inputCount()==1&&press.startManual(p),"press attendance");
            since=now;phase++;return false;
        }
        if(phase==3||phase==4){
            if(press.outputCount()<1&&now-since<144)return false;
            require(press.inputCount()==0&&press.outputCount()==1,"cycle "+phase+" status "+press.status());
            log("cycle "+phase+" -> "+press.outputStack());
            p.closeContainer();
            if(phase==3){
                press.takeOutput(p);press.interact(p);
                require(press.cycleProcess(p),"switch to blade");
                press.depositInventory(p);
                require(press.inputCount()==1&&press.startManual(p),"restart press");
            }else{
                require(press.outputStack().is(RealmIndustry.BLADE_BLANK.get()),"blade");
                Chronicle.open(p);
                require(p.containerMenu.clickMenuButton(p,4)&&p.server.tickRateManager().tickrate()==40,"time controls");
            }
            since=now;phase++;return false;
        }
        if(phase==5&&now-since>=20){
            require(p.containerMenu.clickMenuButton(p,2)&&p.server.tickRateManager().tickrate()==20,"restore time");
            p.closeContainer();log("double speed and restore");phase++;return true;
        }
        return false;
    }
}
