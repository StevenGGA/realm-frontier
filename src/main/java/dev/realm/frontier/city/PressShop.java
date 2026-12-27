package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import static dev.realm.frontier.city.PlantMachines.at;
import static dev.realm.frontier.city.TownBook.Town;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** A material handler for three live Create stations. The native BEs own all work in
 * progress, recipe selection, animation, power checks, consumption and production.
 * No result stack is assembled here and there is no second inventory on the ledger. */
final class PressShop {
    private PressShop(){}
    static final int COMPACT=-2, ROLL=2, MIX=18, Z=-2;
    private static final int EAST_ROLL=12, END=EAST_ROLL-1, TRACK=-5;
    private static final String FED="PressBeltFeed", CONVEYED="PressBeltArrived";
    private static final String INGOTS="PressIngots", SHEETS="PressSheets", ALLOYS="PressAlloys";
    private static final String BLANK="RealmPressBlank", FIRST="PressStockFirst", CURSOR="PressCursor";
    record Stats(int used,int made,String state){}
    static int ingots(BarrelBlockEntity in){return in.getPersistentData().getInt(INGOTS);}
    static int sheets(BarrelBlockEntity in){return in.getPersistentData().getInt(SHEETS);}
    static int alloys(BarrelBlockEntity in){return in.getPersistentData().getInt(ALLOYS);}
    static int fed(BarrelBlockEntity in){return in.getPersistentData().getInt(FED);}
    static int conveyed(BarrelBlockEntity in){return in.getPersistentData().getInt(CONVEYED);}
    private static void count(BarrelBlockEntity in,String key,int n){
        if(n<1)return;
        var d=in.getPersistentData();
        d.putInt(key,(int)Math.min(Integer.MAX_VALUE,(long)d.getInt(key)+n));
        in.setChanged();
    }

    static void layout(PlantMachines.Plan a){layout(a,false);}
    static void layout(PlantMachines.Plan a,boolean extended){
        var vertical=AllBlocks.SHAFT.getDefaultState().setValue(AXIS,Direction.Axis.Y);
        a.add(1,0,1,Z,vertical);
        // A hand crank supplies 8 SU/RPM. Keep the two 8 SU/RPM rams permanently
        // geared down 2:1. Two meshes preserve drive sign and the whole train stays
        // in place on expansion. The wing mixer has a separate, full-speed shaft.
        var pinion=AllBlocks.COGWHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Y);
        a.add(1,0,2,Z,pinion);
        a.add(1,0,2,Z-1,pinion);
        a.add(1,1,2,Z-2,AllBlocks.LARGE_COGWHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Y));
        a.add(1,1,3,Z-2,PlantMachines.gear(Direction.Axis.X));
        a.add(1,1,3,Z-1,PlantMachines.shaft(Direction.Axis.Z));
        a.add(1,1,3,Z,PlantMachines.gear(Direction.Axis.Y));
        a.add(1,0,3,Z,PlantMachines.shaft(Direction.Axis.X));
        a.add(1,-1,3,Z,PlantMachines.shaft(Direction.Axis.X));
        // Never replace an installed machine on upgrade. The terrace reserves the east
        // apron from phase one. Only its third order buys and fits the rolling line.
        a.add(1,COMPACT,3,Z,AllBlocks.MECHANICAL_PRESS.getDefaultState()
            .setValue(HORIZONTAL_FACING,Direction.WEST));
        a.add(1,COMPACT,1,Z,AllBlocks.BASIN.get());
        if(extended)rollingLine(a);
        int rollingTier=extended?3:1,rollX=extended?EAST_ROLL:ROLL;
        a.add(rollingTier,rollX,3,Z,AllBlocks.MECHANICAL_PRESS.getDefaultState()
            .setValue(HORIZONTAL_FACING,Direction.EAST));
        a.add(rollingTier,rollX,1,Z,AllBlocks.DEPOT.get());
        // A mixer takes power through its small cog, never through its top.
        for(int y=1;y<=2;y++)a.add(2,17,y,Z,vertical);
        a.add(2,17,3,Z,pinion);
        a.add(2,MIX,3,Z,AllBlocks.MECHANICAL_MIXER.get());
        a.add(2,MIX,1,Z,AllBlocks.BASIN.get());
    }

    private static void rollingLine(PlantMachines.Plan a){
        for(int x=2;x<END;x++)a.add(3,x,3,Z,PlantMachines.shaft(Direction.Axis.X));
        // West in, east to the ram and down to the return-side pulley. For a
        // positive drive the pulley receives negative Z rotation and runs east.
        a.add(3,END,3,Z,PlantMachines.gear(Direction.Axis.Z));
        a.add(3,END,2,Z,PlantMachines.shaft(Direction.Axis.Y));
        a.add(3,END,1,Z,PlantMachines.gear(Direction.Axis.X));
        for(int z=Z-1;z>TRACK;z--)a.add(3,END,1,z,PlantMachines.shaft(Direction.Axis.Z));
        for(int x=COMPACT;x<=END;x++){
            var part=x==COMPACT?BeltPart.START:x==END?BeltPart.END:BeltPart.MIDDLE;
            a.add(3,x,1,TRACK,AllBlocks.BELT.getDefaultState().setValue(HORIZONTAL_FACING,Direction.EAST)
                .setValue(BeltBlock.SLOPE,BeltSlope.HORIZONTAL).setValue(BeltBlock.PART,part));
        }
        for(int x:new int[]{COMPACT-1,END+1})a.add(3,x,1,TRACK,Blocks.GLASS);
    }

    private record Lane(BeltBlockEntity belt,IItemHandler feed,IItemHandler discharge){}
    private static Lane lane(ServerLevel w,Town t,int i){
        var first=at(t,i,COMPACT,1,TRACK);
        var last=at(t,i,END,1,TRACK);
        var west=at(t,i,COMPACT-1,1,TRACK);
        var east=at(t,i,END+1,1,TRACK);
        if(!w.hasChunksAt(west,east)||!w.getBlockState(west).is(Blocks.GLASS)||!w.getBlockState(east).is(Blocks.GLASS)
            ||!(w.getBlockEntity(first) instanceof BeltBlockEntity a)
            ||!(w.getBlockEntity(last) instanceof BeltBlockEntity b)||!a.isController()||b.getControllerBE()!=a
            ||a.beltLength!=END-COMPACT+1||b.index!=END-COMPACT||a.getSpeed()==0
            ||a.getMovementFacing()!=a.getBlockState().getValue(HORIZONTAL_FACING))return null;
        var feed=w.getCapability(Capabilities.ItemHandler.BLOCK,first,Direction.UP);
        var discharge=w.getCapability(Capabilities.ItemHandler.BLOCK,last,Direction.UP);
        return feed==null||discharge==null?null:new Lane(a,feed,discharge);
    }
    private static boolean receive(Lane lane,BarrelBlockEntity in,MechanicalPressBlockEntity roller,
                                   DepotBlockEntity depot,IItemHandler surface){
        if(!surface.getStackInSlot(0).isEmpty()||roller.getPressingBehaviour().running)return false;
        var moving=lane.belt.getInventory().getStackAtOffset(END-COMPACT);
        if(moving==null||moving.insertedAt!=0||moving.locked||moving.lockedExternally)return false;
        var sample=lane.discharge.extractItem(0,1,true);
        if(!PlantLogistics.plain(sample)||!moving.stack.is(sample.getItem())
            ||sheetFor(sample.getItem()).isEmpty()||roller.getRecipe(sample).isEmpty()
            ||!transferOne(lane.discharge,0,surface))return false;
        markBlank(depot,sample.getItem());
        count(in,CONVEYED,1);
        lane.belt.notifyUpdate();
        return true;
    }

    private static String id(Item item){return BuiltInRegistries.ITEM.getKey(item).toString();}
    private static boolean runs(KineticBlockEntity k){return k.getSpeed()!=0&&k.isSpeedRequirementFulfilled();}
    private static boolean ordinary(ItemStack s,Item item){return s.is(item)&&PlantLogistics.plain(s);}
    static int stock(Container in,Item item){
        int n=0;
        for(int i=0;i<in.getContainerSize();i++){
            var s=in.getItem(i);
            if(ordinary(s,item))n+=s.getCount();
        }
        return n;
    }

    /** The only sources for feed() are vanilla barrels on the server thread. Split
     * stacks may form a batch. Never debit on a failed simulation or charge for rejects. */
    static int feed(Container in,Item kind,int n,IItemHandler to,int slot){
        if(n<1||slot<0||slot>=to.getSlots()||stock(in,kind)<n)return 0;
        ItemStack batch=ItemStack.EMPTY;
        for(int i=0;i<in.getContainerSize();i++){
            var s=in.getItem(i);
            if(ordinary(s,kind)){batch=s.copyWithCount(n);break;}
        }
        if(batch.isEmpty()||!to.insertItem(slot,batch.copy(),true).isEmpty())return 0;
        int sent=n-to.insertItem(slot,batch,false).getCount();
        if(sent<=0)return 0;
        int left=sent;
        for(int i=0;i<in.getContainerSize()&&left>0;i++){
            var s=in.getItem(i);
            if(ordinary(s,kind))left-=in.removeItem(i,Math.min(s.getCount(),left)).getCount();
        }
        if(left!=0)throw new IllegalStateException("Press feed changed during synchronous barrel transfer");
        in.setChanged();
        return sent;
    }

    /** Only extract a stack which fits into the selected vanilla hopper/barrel slot. */
    static int collect(IItemHandler from,int slot,Container out){
        var offered=from.extractItem(slot,64,true);
        if(!PlantLogistics.plain(offered))return 0;
        var space=PlantLogistics.space(out,offered,Integer.MAX_VALUE,false);
        int n=Math.min(space.room(),offered.getCount());
        if(n==0)return 0;
        var goods=from.extractItem(slot,n,false);
        if(goods.isEmpty())return 0;
        int actual=goods.getCount();
        goods.grow(out.getItem(space.slot()).getCount());
        out.setItem(space.slot(),goods);out.setChanged();
        return actual;
    }

    /** Real basin output to a real depot. With a full depot the ingot stays in the basin. */
    static boolean transferOne(IItemHandler basin,int slot,IItemHandler depot){
        if(basin==depot)return false;
        var single=basin.extractItem(slot,1,true);
        if(!PlantLogistics.plain(single)||!depot.insertItem(0,single.copy(),true).isEmpty())return false;
        if(!depot.insertItem(0,single.copy(),false).isEmpty())return false;
        if(basin.extractItem(slot,1,false).getCount()!=1)
            throw new IllegalStateException("Basin output changed during synchronous depot transfer");
        return true;
    }

    static String compactRecipe(Item item){
        return switch(id(item)){
            case "minecraft:iron_nugget" -> "minecraft:iron_ingot_from_nuggets";
            case "minecraft:gold_nugget" -> "minecraft:gold_ingot_from_nuggets";
            case "create:copper_nugget" -> "create:crafting/materials/copper_ingot";
            case "create:zinc_nugget" -> "create:crafting/materials/zinc_ingot_from_compacting";
            case "minecraft:clay_ball" -> "minecraft:clay";
            default -> "";
        };
    }
    static String sheetFor(Item item){
        if(item==Items.IRON_INGOT)return "create:iron_sheet";
        if(item==Items.GOLD_INGOT)return "create:golden_sheet";
        if(item==Items.COPPER_INGOT)return "create:copper_sheet";
        return "";
    }
    private static int loadPress(ServerLevel w,BarrelBlockEntity in,BasinBlockEntity basin){
        if(!basin.isEmpty()||!basin.canContinueProcessing())return 0;
        int size=in.getContainerSize();
        int start=Math.floorMod(in.getPersistentData().getInt(CURSOR),size);
        for(int turn=0;turn<size;turn++){
            int i=(turn+start)%size;
            var s=in.getItem(i);
            if(!PlantLogistics.plain(s))continue;
            String key=compactRecipe(s.getItem());
            if(key.isEmpty())continue;
            int n=s.is(Items.CLAY_BALL)?4:9;
            if(stock(in,s.getItem())<n)continue;
            // Honour the world's automation setting and recipe overrides before loading a basin.
            var recipe=w.getRecipeManager().byKey(ResourceLocation.parse(key)).orElse(null);
            if(recipe==null||AllRecipeTypes.shouldIgnoreInAutomation(recipe)
                ||!MechanicalPressBlockEntity.canCompress(recipe.value())
                ||recipe.value().getIngredients().size()!=n||!recipe.value().getIngredients().getFirst().test(s))continue;
            int used=feed(in,s.getItem(),n,basin.getInputInventory(),0);
            if(used==0)continue;
            basin.notifyChangeOfContents();basin.notifyUpdate();
            in.getPersistentData().putInt(CURSOR,(i+1)%size);in.setChanged();
            return used;
        }
        return 0;
    }

    private static int loadMixer(ServerLevel w,BarrelBlockEntity in,BasinBlockEntity basin){
        if(!basin.isEmpty()||!basin.canContinueProcessing()||stock(in,Items.ANDESITE)==0)return 0;
        Item zinc=BuiltInRegistries.ITEM.get(ResourceLocation.parse("create:zinc_nugget"));
        boolean useZinc=zinc!=Items.AIR&&stock(in,zinc)>0;
        Item metal=useZinc?zinc:Items.IRON_NUGGET;
        if(stock(in,metal)==0)return 0;
        String recipe=useZinc?"create:mixing/andesite_alloy_from_zinc":"create:mixing/andesite_alloy";
        if(w.getRecipeManager().byKey(ResourceLocation.parse(recipe)).isEmpty())return 0;
        // Empty BasinInventory accepts only its first free slot, so load slot 0
        // first. Both ingredients have been checked before either is moved.
        int used=feed(in,Items.ANDESITE,1,basin.getInputInventory(),0);
        if(used==0)return 0;
        used+=feed(in,metal,1,basin.getInputInventory(),1);
        basin.notifyChangeOfContents();basin.notifyUpdate();
        return used;
    }

    private static void markBlank(DepotBlockEntity depot,Item ingot){
        // This is a receipt, not a redeemable item. A loose sheet placed on an idle
        // depot by a player must not get billed as machine output.
        depot.getPersistentData().putString(BLANK,sheetFor(ingot));depot.setChanged();
    }
    private static int collectSheet(BarrelBlockEntity in,DepotBlockEntity depot,IItemHandler surface,Container out){
        var held=surface.getStackInSlot(0);
        var receipt=depot.getPersistentData();
        if(!receipt.contains(BLANK))return 0;
        if(held.isEmpty()||!PlantLogistics.plain(held)){
            receipt.remove(BLANK);depot.setChanged();return 0;
        }
        String expected=receipt.getString(BLANK);
        if(expected.equals(sheetFor(held.getItem())))return 0;
        int made=0;
        if(expected.equals(id(held.getItem()))&&held.getCount()==1){
            made=collect(surface,0,out);
            if(made==0)return 0;
            count(in,SHEETS,made);
        }
        receipt.remove(BLANK);depot.setChanged();
        return made;
    }

    private static int loadPlate(BarrelBlockEntity in,MechanicalPressBlockEntity press,
                                 DepotBlockEntity depot,IItemHandler surface){
        if(!surface.getStackInSlot(0).isEmpty()||press.getPressingBehaviour().running)return 0;
        for(int slot=0;slot<in.getContainerSize();slot++){
            var s=in.getItem(slot);
            if(!PlantLogistics.plain(s)||sheetFor(s.getItem()).isEmpty()||press.getRecipe(s).isEmpty())continue;
            Item item=s.getItem();
            if(feed(in,item,1,surface,0)==1){markBlank(depot,item);return 1;}
        }
        return 0;
    }

    static Stats tick(ServerLevel w,Town t,int i,BarrelBlockEntity in,Container out){
        var lot=t.plots.get(i);
        if(lot==null||lot.pending()||in==out||in.isRemoved()||in.getPersistentData().getBoolean("PlantOff")
            ||!w.getServer().isSameThread())return new Stats(0,0,"停工");
        boolean extended=UnionFlow.tiered(t,i);
        if(extended&&lot.stage!=3)return new Stats(0,0,"等待三期安装连轧轴和轧板台");
        var pressPos=at(t,i,COMPACT,3,Z);
        var rollPos=at(t,i,extended?EAST_ROLL:ROLL,3,Z);
        if(!w.hasChunkAt(pressPos)||!w.hasChunkAt(rollPos)
            ||!(w.getBlockEntity(pressPos) instanceof MechanicalPressBlockEntity press)
            ||!(w.getBlockEntity(pressPos.below(2)) instanceof BasinBlockEntity basin)
            ||!(w.getBlockEntity(rollPos) instanceof MechanicalPressBlockEntity roller)
            ||!(w.getBlockEntity(rollPos.below(2)) instanceof DepotBlockEntity depot))
            return new Stats(0,0,"检查两台冲压机、压盆与置物台");
        var surface=w.getCapability(Capabilities.ItemHandler.BLOCK,depot.getBlockPos(),Direction.UP);
        if(surface==null)return new Stats(0,0,"置物台不可用");

        var outlet=UnionFlow.plateOutlet(w,t,i,out);
        if(outlet==null||outlet==in)return new Stats(0,0,"检查铁板回运收料桶");
        int made=collectSheet(in,depot,surface,outlet),used=0;
        boolean blocked=depot.getPersistentData().contains(BLANK)
            &&depot.getPersistentData().getString(BLANK).equals(id(surface.getStackInSlot(0).getItem()));
        var ledger=in.getPersistentData();
        boolean linked=lot.stage>=2&&!ledger.getBoolean("PressIngotOnly");
        boolean rolling=runs(roller);
        var line=extended?lane(w,t,i):null;
        // Give externally supplied ingots every other turn if the integrated press is busy.
        if(rolling&&ledger.getBoolean(FIRST)){
            int n=loadPlate(in,roller,depot,surface);
            if(n>0){ledger.putBoolean(FIRST,false);in.setChanged();used+=n;}
        }
        // An ingot already on the belt must finish its journey even after the
        // operator selects ingot-only export for subsequent compacting batches.
        if(rolling&&line!=null&&receive(line,in,roller,depot,surface)){
            ledger.putBoolean(FIRST,true);in.setChanged();
        }
        var goods=basin.getOutputInventory();
        for(int slot=0;slot<goods.getSlots();slot++){
            var s=goods.getStackInSlot(slot);
            if(!PlantLogistics.plain(s))continue;
            Item item=s.getItem();
            boolean rollable=!sheetFor(item).isEmpty();
            boolean ingot=rollable||id(item).equals("create:zinc_ingot");
            if(!ingot&&item!=Items.CLAY)continue;
            if(linked&&rollable&&roller.getRecipe(s).isPresent()){
                if(extended){
                    if(!rolling||blocked||line==null||!transferOne(goods,slot,line.feed))continue;
                    count(in,FED,1);line.belt.notifyUpdate();
                }else{
                    if(!rolling||roller.getPressingBehaviour().running||!transferOne(goods,slot,surface))continue;
                    markBlank(depot,item);ledger.putBoolean(FIRST,true);
                }
                count(in,INGOTS,1);
            }else{
                int sent=collect(goods,slot,out);
                if(sent==0){blocked=true;continue;}
                made+=sent;
                if(ingot)count(in,INGOTS,sent);
            }
            basin.notifyUpdate();
        }
        if(rolling)used+=loadPlate(in,roller,depot,surface);

        // Prefer a complete compacting batch over breaking it up for one alloy.
        if(!blocked&&(!extended||!linked||line!=null)&&runs(press))used+=loadPress(w,in,basin);
        String mixing="";
        if(lot.stage>=2){
            var pos=at(t,i,MIX,3,Z);
            if(w.hasChunkAt(pos)&&w.getBlockEntity(pos) instanceof MechanicalMixerBlockEntity mixer
                &&w.getBlockEntity(pos.below(2)) instanceof BasinBlockEntity bowl){
                var products=bowl.getOutputInventory();
                for(int slot=0;slot<products.getSlots();slot++){
                    var s=products.getStackInSlot(slot);
                    if(s.isEmpty()||!id(s.getItem()).equals("create:andesite_alloy"))continue;
                    int n=collect(products,slot,out);
                    if(n==0){blocked=true;continue;}
                    count(in,ALLOYS,n);made+=n;bowl.notifyUpdate();
                }
                if(ledger.getBoolean("PressMixOff"))mixing="合金自动投料已关";
                else if(runs(mixer)){
                    if(!blocked)used+=loadMixer(w,in,bowl);
                    mixing=mixer.running?"搅拌中":"搅拌待料";
                }else mixing="搅拌转速不足";
            }else mixing="检查扩建厂搅拌机";
        }
        String status=blocked?"出料堵塞，成品留在设备内":!runs(press)||!rolling?"检查传动或手摇曲柄":
            extended&&linked&&line==null?"检查连轧带、挡板和转向":
            press.getPressingBehaviour().running?"压锭中":roller.getPressingBehaviour().running?"轧板中":
            !basin.isEmpty()?"压盆有料，等待冲压或连轧":"等九粒、四黏土球或金属锭";
        if(extended)status+=" · 铁锭带发出 "+fed(in)+" / 抵达 "+conveyed(in);
        return new Stats(used,made,status+(mixing.isEmpty()?"":" · "+mixing));
    }
}
