package dev.realm.frontier.city;

import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;

/** Work benches use physical inputs. No simulated flour, fish, fuel, liquor or machine timers. */
final class EstateKitchen {
    private EstateKitchen(){}
    private static final List<Item> RAW=List.of(Items.BEEF,Items.CHICKEN,Items.PORKCHOP,Items.MUTTON,Items.RABBIT,Items.COD,Items.SALMON);
    private static final List<Item> MEALS=List.of(Items.COOKED_BEEF,Items.COOKED_CHICKEN,Items.COOKED_PORKCHOP,
        Items.COOKED_MUTTON,Items.COOKED_RABBIT,Items.COOKED_COD,Items.COOKED_SALMON,Items.BAKED_POTATO,Items.BREAD);
    private static Item create(String path){
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create",path));
    }
    static boolean visit(EstateWork j){
        var a=j.a;
        BlockPos counter=a.at(a.x-2,0,a.z+1);
        if(a.id.equals("A14"))counter=a.at(a.x-2,0,a.depth-3);
        if(a.id.equals("B01"))return grind(j);
        if(a.id.equals("B03")||a.id.equals("B07"))return oven(j);
        if(a.id.equals("B02"))return store(j);
        if(!j.may(counter)||!(j.w.getBlockEntity(counter) instanceof BarrelBlockEntity desk))return false;
        return switch(a.id){
            case "A14"->move(desk,j.depot,List.of(Items.COD,Items.SALMON,Items.TROPICAL_FISH,Items.PUFFERFISH),0,Integer.MAX_VALUE);
            case "B04"->move(desk,j.depot,RAW,0,Integer.MAX_VALUE)
                ||move(desk,j.depot,List.of(Items.LEATHER,Items.FEATHER,Items.RABBIT_HIDE,Items.RABBIT_FOOT),0,Integer.MAX_VALUE);
            case "B05"->move(desk,j.depot,List.of(Items.BUCKET,create("builders_tea")),0,Integer.MAX_VALUE)
                ||move(j.depot,desk,List.of(Items.MILK_BUCKET),0,a.stage);
            // Only prepare the fruit and issue the bottles. There is no confirmed alcohol recipe.
            case "B06"->move(j.depot,desk,List.of(Items.SWEET_BERRIES,Items.APPLE,Items.GLASS_BOTTLE),4,4*a.stage);
            case "B08","B10"->move(j.depot,desk,MEALS,Math.max(3,j.town.living()*2),a.stage*3);
            case "B09"->move(j.depot,desk,List.of(create("builders_tea"),Items.HONEY_BOTTLE),0,a.stage*3);
            case "B11"->move(j.depot,desk,List.of(Items.SWEET_BERRIES,Items.APPLE,Items.CARROT,Items.POTATO,Items.EGG),8,4*a.stage);
            default->false;
        };
    }
    private static boolean move(Container from,Container to,List<Item> goods,int reserve,int cap){
        for(int i=0;i<from.getContainerSize();i++){
            ItemStack stack=from.getItem(i);
            if(!PlantLogistics.plain(stack)||!goods.contains(stack.getItem()))continue;
            int available=Works.stock(from,stack.getItem())-reserve;
            if(available>0&&PlantLogistics.move(from,i,to,stack,Math.min(available,4),cap,false)>0)return true;
        }
        return false;
    }
    private static boolean store(EstateWork j){
        var a=j.a;
        for(int s:new int[]{-1,1})for(int h=0;h<a.stage;h++){
            BlockPos p=a.at(a.x+2*s,h,a.z-1);
            if(!j.may(p)||!(j.w.getBlockEntity(p) instanceof BarrelBlockEntity store))continue;
            Item item=s<0?Items.WHEAT:Items.WHEAT_SEEDS;
            int stock=j.stock(item),reserve=s<0?Math.max(12,6*j.town.living()):24;
            if(stock<reserve&&move(store,j.depot,List.of(item),0,reserve))return true;
            if(stock>reserve+8&&move(j.depot,store,List.of(item),reserve+8,64))return true;
        }
        return false;
    }
    private static boolean grind(EstateWork j){
        var a=j.a;
        var lower=a.at(a.x,0,a.z-1);
        if(!j.may(lower)||!j.may(lower.above())||!j.may(lower.east())||
            !(j.w.getBlockEntity(lower.above()) instanceof MillstoneBlockEntity mill))return false;
        for(int i=0;i<mill.outputInv.getSlots();i++){
            if(mill.outputInv.getStackInSlot(i).isEmpty())continue;
            if(PressShop.collect(mill.outputInv,i,j.depot)==0)return false;
            mill.setChanged();mill.sendData();return true;
        }
        ItemStack grinding=mill.inputInv.getStackInSlot(0);
        if(!grinding.isEmpty()&&!grinding.is(Items.WHEAT))return false;
        if(grinding.isEmpty()&&j.stock(Items.WHEAT)==0)return false;
        if(j.w.getBlockEntity(lower.east()) instanceof HandCrankBlockEntity crank)crank.turn(false);
        if(mill.getSpeed()==0&&!grinding.isEmpty())return false;
        if(!grinding.isEmpty())return true;
        for(int i=0;i<j.depot.getContainerSize();i++){
            ItemStack s=j.depot.getItem(i);
            if(!s.is(Items.WHEAT)||!PlantLogistics.plain(s))continue;
            if(!mill.inputInv.insertItem(0,s.copyWithCount(1),false).isEmpty())return false;
            s.shrink(1);j.depot.setChanged();mill.setChanged();mill.sendData();return true;
        }
        return false;
    }
    private static boolean craft(EstateWork j,Item expected,List<ItemStack> cells){
        if(expected==Items.AIR||cells.stream().anyMatch(ItemStack::isEmpty))return false;
        var grid=CraftingInput.of(cells.size(),1,cells);
        var recipe=j.w.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,j.w);
        if(recipe.isEmpty())return false;
        var r=recipe.get().value();
        var result=r.assemble(grid,j.w.registryAccess());
        if(!result.is(expected))return false;
        Map<Item,Integer> cost=new HashMap<>();
        for(ItemStack cell:cells)cost.merge(cell.getItem(),1,Integer::sum);
        List<ItemStack> returns=new ArrayList<>();
        returns.add(result);
        for(var remainder:r.getRemainingItems(grid))if(!remainder.isEmpty())returns.add(remainder);
        return j.exchange(cost,returns);
    }
    private static boolean oven(EstateWork j){
        var a=j.a;
        BlockPos p=a.at(a.x+2,0,a.z-1);
        if(!j.may(p)||!(j.w.getBlockEntity(p) instanceof SmokerBlockEntity stove))return false;
        ItemStack output=stove.getItem(2);
        if(!output.isEmpty()){
            if(!MEALS.contains(output.getItem())||!PlantLogistics.plain(output))return false;
            return PlantLogistics.move(stove,2,j.depot,output,64,Integer.MAX_VALUE,false)>0;
        }
        boolean bakery=a.id.equals("B03");
        Item dough=create("dough");
        if(stove.getItem(0).isEmpty()){
            List<Item> inputs=bakery?List.of(dough):RAW;
            for(int slot=0;slot<j.depot.getContainerSize();slot++){
                var s=j.depot.getItem(slot);
                if(!inputs.contains(s.getItem())||!PlantLogistics.plain(s))continue;
                var probe=new SingleRecipeInput(s.copyWithCount(1));
                if(j.w.getRecipeManager().getRecipeFor(RecipeType.SMOKING,probe,j.w).isEmpty())continue;
                stove.setItem(0,j.depot.removeItem(slot,1));j.depot.setChanged();stove.setChanged();return true;
            }
            if(!bakery)return false;
            if(craft(j,dough,List.of(new ItemStack(create("wheat_flour")),new ItemStack(Items.WATER_BUCKET))))return true;
            return j.stock(Items.WHEAT)>=3&&craft(j,Items.BREAD,
                List.of(new ItemStack(Items.WHEAT),new ItemStack(Items.WHEAT),new ItemStack(Items.WHEAT)));
        }
        if(!stove.getItem(1).isEmpty()||stove.getBlockState().getValue(net.minecraft.world.level.block.SmokerBlock.LIT))return false;
        if(bakery?!stove.getItem(0).is(dough):!RAW.contains(stove.getItem(0).getItem()))return false;
        for(int slot=0;slot<j.depot.getContainerSize();slot++){
            var s=j.depot.getItem(slot);
            if(!(s.is(Items.COAL)||s.is(Items.CHARCOAL))||!PlantLogistics.plain(s))continue;
            stove.setItem(1,j.depot.removeItem(slot,1));j.depot.setChanged();stove.setChanged();return true;
        }
        return false;
    }
}
