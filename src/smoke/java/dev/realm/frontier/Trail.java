package dev.realm.frontier;
import dev.realm.frontier.city.Homestead;
import dev.realm.frontier.magic.Magic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import java.util.Comparator;
import java.util.function.Predicate;

/** Steps 0-26 use local client controls only. Optional Homestead adds assisted movement after the original pass. */
final class Trail {
    private final Homestead homestead=Boolean.getBoolean("realm.homestead")?new Homestead():null;
    int mark,elapsed,attempts;BlockPos aim;
    String boards;
    ItemEntity drop;
    void next(){mark++;elapsed=0;}
    void log(String msg){System.out.println("TRAIL "+mark+" "+msg);}
    void look(Minecraft m, Vec3 dest){
        var a=m.player;var v=dest.subtract(a.getEyePosition());
        a.setYRot((float)Math.toDegrees(Math.atan2(-v.x,v.z)));
        a.setXRot((float)-Math.toDegrees(Math.atan2(v.y,v.horizontalDistance())));
    }
    int find(Minecraft m,Predicate<ItemStack> predicate) {
        for(int j=0;j<9;j++)if(predicate.test(m.player.getInventory().getItem(j)))return j;
        return -1;
    }
    void button(Minecraft m,int i){
        m.gameMode.handleInventoryButtonClick(m.player.containerMenu.containerId,i);next();
    }
    int index(Panel panel,String label){
        for(int i=0;i<panel.size();i++)
            if(panel.icon(i).getHoverName().getString().startsWith(label))return i;
        return -1;
    }
    void button(Minecraft m,String label){
        if(m.player.containerMenu instanceof Panel panel){
            int i=index(panel,label);
            if(i>=0)button(m,i);
        }
    }
    void recipe(Minecraft m,String id) {
        var recipe=m.level.getRecipeManager().byKey(ResourceLocation.parse(id)).orElseThrow();
        m.gameMode.handlePlaceRecipe(m.player.inventoryMenu.containerId,recipe,false);
        log("recipe "+id);next();
    }
    void take(Minecraft m){
        var menu=m.player.inventoryMenu;
        if(!menu.getSlot(0).hasItem())return;
        log("crafted "+menu.getSlot(0).getItem());
        m.gameMode.handleInventoryMouseClick(menu.containerId,0,0,ClickType.QUICK_MOVE,m.player);next();
    }
    boolean step(Minecraft m){
        var p=m.player;
        if(p==null||m.level==null||m.gameMode==null)return false;
        if(++elapsed> (mark>=27?600:mark<3?280:75)){
            if(mark>=27)System.out.println("HOMESTEAD FAIL timeout step="+mark);
            m.options.keyUp.setDown(false);m.options.keyJump.setDown(false);m.options.keyAttack.setDown(false);m.options.keyUse.setDown(false);
            log("INCOMPLETE pos="+p.blockPosition()+" goal="+aim+" screen="+m.screen+" items="+p.getInventory().items);
            if(m.screen instanceof LedgerScreen)p.closeContainer();
            Screenshot.grab(m.gameDirectory,"trail-stop.png",m.getMainRenderTarget(),s->{});
            return true;
        }
        var inv=p.getInventory();
        if(elapsed<8&&mark!=1&&mark!=2&&mark!=19)return false;
        switch(mark){
            case 0 -> {
                var eye=p.getEyePosition();
                aim=BlockPos.findClosestMatch(p.blockPosition(),12,3,b->m.level.getBlockState(b).is(BlockTags.LOGS)
                    && m.level.clip(new ClipContext(eye,b.getCenter(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getBlockPos().equals(b))
                    .map(BlockPos::immutable).orElse(null);
                if(aim==null){log("INCOMPLETE no visible tree");return true;}
                log("visible tree "+aim+" from "+p.blockPosition());next();
            }
            case 1 -> {
                if(!m.level.getBlockState(aim).is(BlockTags.LOGS)){
                    m.options.keyAttack.setDown(false);m.options.keyUp.setDown(false);m.options.keyJump.setDown(false);log("harvested");next();break;
                }
                if(elapsed%12==0&&p.position().subtract(aim.getCenter()).horizontalDistance()<3) {
                    aim=BlockPos.findClosestMatch(p.blockPosition().above(),2,2,b->m.level.getBlockState(b).is(BlockTags.LOGS)
                        &&m.level.clip(new ClipContext(p.getEyePosition(),b.getCenter(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getBlockPos().equals(b))
                        .map(BlockPos::immutable).orElse(aim);
                }
                look(m,aim.getCenter());boolean step=p.position().subtract(aim.getCenter()).horizontalDistance()>1.35;
                m.options.keyUp.setDown(step);m.options.keyJump.setDown(step&&p.horizontalCollision);
                boolean hit=m.hitResult instanceof BlockHitResult b&&b.getBlockPos().equals(aim)&&b.getType()==HitResult.Type.BLOCK;
                // Low spruce branches can prevent stepping right next to a trunk.
                // The client ray target and vanilla reach are authoritative for mining.
                m.options.keyAttack.setDown(hit);
                if(hit&&m.hitResult instanceof BlockHitResult b&&!m.gameMode.isDestroying())
                    m.gameMode.startDestroyBlock(aim,b.getDirection());
                if(hit)m.options.keyJump.setDown(false);
            }
            case 2 -> {
                int wood=find(m,s->s.is(ItemTags.LOGS));
                if(wood<0){
                    var drops=m.level.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(5),e->e.getItem().is(ItemTags.LOGS));
                    look(m,drops.isEmpty()?aim.getCenter():drops.getFirst().position());
                    m.options.keyUp.setDown(elapsed<85);
                    m.options.keyJump.setDown(p.horizontalCollision&&elapsed<85);
                    break;
                }
                m.options.keyUp.setDown(false);
                m.options.keyJump.setDown(false);
                boards=BuiltInRegistries.ITEM.getKey(inv.getItem(wood).getItem()).getPath().replace("_log","_planks");
                log("acquired "+boards);next();
            }
            case 3 -> recipe(m,"minecraft:"+boards);
            case 4,6,8 -> take(m);
            case 5 -> recipe(m,"minecraft:stick");
            case 7 -> recipe(m,"realmfrontier:magic/flow_wand");
            case 9,20,28 -> {
                int book=find(m,s->s.is(Frontier.FOLIO.get()));
                if(book<0)break;
                inv.selected=book;m.gameMode.useItem(p,InteractionHand.MAIN_HAND);next();
            }
            case 10,21 -> button(m,Panel.MAX+3);
            case 11,22 -> button(m,"悟道 · 九宫格");
            case 12 -> button(m,4);
            case 13 -> button(m,"引");
            case 14 -> {
                if(elapsed==12)Screenshot.grab(m.gameDirectory,"trail-grid.png",m.getMainRenderTarget(),s->{});
                if(elapsed>13)button(m,"试演");
            }
            // Trial selection closes the menu on the server. Wait for that acknowledgement.
            case 15 -> {if(m.screen==null&&p.containerMenu==p.inventoryMenu)next();}
            case 16 -> {
                int j=find(m,s->s.is(Items.STICK));if(j<0)break;
                // Drop at our feet so the stick stays in sight even on a steep hillside.
                inv.selected=j;p.setXRot(89);p.setYRot(p.getYRot()+180);m.gameMode.tick();next();
            }
            case 17 -> {p.drop(false);attempts++;next();}
            case 18 -> {
                drop=m.level.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(4),e->e.isAlive()&&e.getItem().is(Items.STICK))
                    .stream().filter(e->m.level.clip(new ClipContext(p.getEyePosition(),e.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS)
                    .min(Comparator.comparingDouble(e->e.distanceToSqr(p))).orElse(null);
                if(drop==null){
                    if(elapsed>=22&&attempts<3){log("no visible stick, retry");mark=16;elapsed=0;}
                    break;
                }
                int j=find(m,s->s.is(Magic.WAND.get()));
                if(j<0)break;
                look(m,drop.getBoundingBox().getCenter());inv.selected=j;
                if(elapsed>=10){
                    log("attempt "+attempts+" aiming at stick "+drop.position());
                    m.gameMode.useItem(p,InteractionHand.MAIN_HAND);m.options.keyUse.setDown(true);next();
                }
            }
            case 19 -> {
                // Move the aim immediately to exert force before the pickup delay expires.
                if(elapsed<=24){m.options.keyUse.setDown(true);p.setXRot(Mth.clamp(p.getXRot()-2.7f,-35f,90f));break;}
                log("released wand, stick at "+drop.position());
                m.options.keyUse.setDown(false);m.gameMode.releaseUsingItem(p);next();
            }
            case 23 -> {
                if(!(p.containerMenu instanceof Panel panel)||panel.gridSize()!=9)break;
                int trial=index(panel,"试演 · ");
                if(trial<0)break;
                String progress=panel.icon(trial).getHoverName().getString();
                if(elapsed==8)log(progress);
                if(progress.equals("试演 · 8/8"))button(m,"收录并选用");
                else if(elapsed>=12&&attempts<3){
                    log("retry "+progress);
                    m.gameMode.handleInventoryButtonClick(panel.containerId,trial);
                    mark=15;elapsed=0;
                }
            }
            case 24 -> button(m,"空位 1");
            case 25 -> button(m,Panel.MAX+4);
            case 26 -> {
                if(p.containerMenu instanceof Panel panel&&panel.size()>0&&panel.icon(0).getHoverName().getString().contains("16 RPM")){
                    log("PASS survival tree to custom spell 16 RPM");p.closeContainer();
                    if(homestead==null)return true;
                    next();
                }
            }
            case 27,31 -> {
                try {
                    if(homestead.step(m,boards,mark==31)){
                        if(mark==31){p.closeContainer();return true;}
                        next();
                    }
                } catch(RuntimeException|AssertionError ex){
                    System.out.println("HOMESTEAD FAIL step="+mark+" "+ex);ex.printStackTrace();return true;
                }
            }
            case 29 -> button(m,Panel.MAX+1);
            case 30 -> button(m,"消耗1木桶 · 建镇");
        }
        return false;
    }
}
