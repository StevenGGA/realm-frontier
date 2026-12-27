package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.AttachFace;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING_HOPPER;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;

/** Small workshops are usable from the first shed. Industrial yards grow by adding
 * independent bays, keeping player stock, machines and original shafts in place. */
final class TradeWorks extends TradePlans {
    @Override void draw(String id,int p){
        if(id.startsWith("C")){shop(Integer.parseInt(id.substring(1)),p);return;}
        switch(id){
            case "D01" -> quarry(p);
            case "D04" -> smelting(p);
            case "D06" -> alloys(p);
            case "D08" -> metals(p);
            case "D09","D10","D11" -> combine(id,p);
            case "D12" -> precision(p);
            case "D13" -> assembly(p);
            default -> throw new IllegalArgumentException("Unknown workshop "+id);
        }
    }

    private void shop(int n,int p){
        boolean kiln=n==4||n==5||n==6;
        if(p==1){
            yard(1,1,15,13,kiln?POLISHED_ANDESITE:deck);
            if(n==1||n==10||n==12)hall(6,1,13,5,4,false);
            else hall(5,1,kiln?10:14,4,n==5?7:5,true);
            for(int x=3;x<=9;x++){
                put(x,0,2,wall);put(x,3,2,timber);
                for(int y=1;y<=2;y++)put(x,y,2,x%3==0?timber:GLASS);
            }
            put(3,0,10,CRAFTING_TABLE);
            put(3,0,11,BARREL);
            switch(n){
                case 1 -> saw(5,6);
                case 2 -> {box(4,0,5,8,0,5,deck);box(4,0,6,4,0,8,deck);saw(8,7);}
                case 3 -> {for(int x=4;x<=8;x+=2)put(x,0,5,STONECUTTER);saw(5,8);}
                case 4,5,6 -> furnace(5,5,FURNACE);
                case 7 -> {press(5,5);put(8,0,5,ANVIL);put(9,0,5,SMITHING_TABLE);}
                case 8 -> casting(5,5,false);
                case 9 -> {box(4,0,5,8,0,5,CAULDRON);rack(5,8,BROWN_WOOL);}
                case 10 -> {for(int z=4;z<=10;z+=2)put(4,0,z,LOOM);rack(7,5,WHITE_WOOL);}
                case 11 -> {mill(5,5);box(7,0,5,9,0,5,CAULDRON);}
                case 12 -> {box(4,0,6,8,0,6,SMOOTH_STONE);put(5,0,8,CARTOGRAPHY_TABLE);}
                case 13 -> {box(4,0,5,8,0,5,FLETCHING_TABLE);box(5,0,8,7,0,8,TARGET);}
                case 14 -> {press(5,5);mill(8,5);put(8,0,8,SMITHING_TABLE);}
            }
        }else if(p==2){
            if(kiln){
                chimney(13,4,n==5?19:n==4?15:10);
                furnace(8,5,FURNACE);
                if(n==5)box(11,0,8,13,3,8,CYAN_STAINED_GLASS);
                if(n==6)box(4,6,4,9,6,6,COARSE_DIRT);
            }else{
                switch(n){
                    case 1 -> {saw(7,9);stock(12,3,7);}
                    case 2 -> {box(10,0,4,10,2,6,BARREL);put(8,0,10,STONECUTTER);}
                    case 3 -> {for(int i=0;i<4;i++)box(10+i,0,9,10+i,i,11,i%2==0?POLISHED_DIORITE:TUFF);}
                    case 7 -> {furnace(10,5,BLAST_FURNACE);put(5,0,9,GRINDSTONE.defaultBlockState().setValue(ATTACH_FACE,AttachFace.FLOOR));}
                    case 8 -> casting(9,5,true);
                    case 9 -> {rack(9,10,LIGHT_GRAY_WOOL);box(10,0,6,12,0,6,CAULDRON);}
                    case 10 -> {rack(11,10,cloth);box(7,0,9,8,0,9,LOOM);}
                    case 11 -> {rack(4,10,RED_WOOL);rack(10,10,BLUE_WOOL);}
                    case 12 -> {mill(5,4);rack(10,10,WHITE_WOOL);}
                    case 13 -> {box(9,0,5,11,1,5,BARREL);saw(11,9);}
                    case 14 -> mixer(10,8);
                }
            }
            vault(4,12,3);
        }else{
            if(n==7||n==8)chimney(13,10,16);
            else if(n==4||n==5||n==6){box(3,0,9,7,0,9,n==5?GLASS:n==4?BRICKS:COAL_BLOCK);}
            else if(n==1||n==10||n==12)hall(13,1,12,2,4,false);
            else hall(11,7,15,2,4,true);
            if(n==12||n==14)craft(4,10,3,2);
            else if(n==1||n==3||n==8||n==9||n==11)vault(n==1||n==8?7:9,12,3);
            else {put(9,0,12,BARREL);put(10,0,12,CRAFTING_TABLE);}
            lamp(1,12,4);
        }
    }

    private void rack(int x,int z,Block fabric){
        pillar(x,z,3);pillar(x+4,z,3);beam(x,3,z,5,true);
        for(int i=1;i<4;i++)box(x+i,1+i%2,z,x+i,2,z,fabric);
    }
    private void stock(int x,int z,int len){
        for(int i=-1;i<=1;i++)for(int l=0;l<len;l++)for(int j=0;j<3-Math.abs(i);j++)
            put(x+i,j,z+l,SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
    }
    private void casting(int x,int z,boolean basin){
        String[] parts={"seared_heater","seared_melter",basin?"seared_basin":"seared_table","seared_faucet"};
        Block[] fallback={BLAST_FURNACE,BARREL,CAULDRON,IRON_BARS};
        for(int i=0;i<4;i++){
            var s=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("tconstruct",parts[i]))
                .orElse(fallback[i]).defaultBlockState();
            if(s.hasProperty(HORIZONTAL_FACING))s=s.setValue(HORIZONTAL_FACING,i<2?WEST:SOUTH);
            else if(s.hasProperty(FACING_HOPPER))s=s.setValue(FACING_HOPPER,SOUTH);
            else if(s.hasProperty(FACING))s=s.setValue(FACING,SOUTH);
            put(x,i%2,z+i/2,s);
        }
    }
    private void craft(int x,int z,int columns,int rows){
        for(int i=0;i<columns;i++){
            put(x+i,0,z,TRIM);
            for(int j=1;j<=rows;j++)
                put(x+i,j,z,AllBlocks.MECHANICAL_CRAFTER.getDefaultState().setValue(HORIZONTAL_FACING,SOUTH));
        }
    }
    private void gallery(int x,int end,int z,int h){
        for(int i=x;i<=end;i++){
            if(i==x||i==end||(i-x)%10==0)for(int s:SIGNS)pillar(i,z+s,h-1);
            for(int j=-1;j<=1;j++)put(i,h,z+j,j==0?deck:TRIM);
            for(int s:SIGNS){
                put(i,h+1,z+s,IRON_BARS);
                if((i-x)%5==0)put(i,h+2,z+s,COPPER);
                if((i-x)%5==0)put(i,h+3,z+s,LIGHT);
            }
        }
    }
    private void quarry(int p){
        if(p==1){
            yard(1,1,32,30,ANDESITE);
            for(int x=2;x<=30;x++)for(int z=1;z<=12;z++){
                int h=2*((13-z)/3)+((x*7+z)%5==0?1:0);
                if(z>9&&x>9&&x<24)continue;
                box(x,0,z,x,h,z,x<9?TUFF:x<21?STONE:GRANITE);
                if((x+z*5)%9==0)put(x,h,z,ANDESITE);
            }
            hall(8,17,29,6,5,false);saw(6,20);mill(10,20);put(6,0,23,STONECUTTER);
        }else if(p==2){
            for(int x:new int[]{18,26})for(int z:new int[]{12,20})pillar(x,z,19);
            for(int y=4;y<=19;y+=5){
                for(int x:new int[]{18,26})beam(x,y,12,9,false);
                for(int z:new int[]{12,20})beam(18,y,z,9,true);
            }
            hall(22,10,22,6,20,false);
            beam(22,18,8,17,false);
            put(22,17,16,AllBlocks.ROPE_PULLEY.get());
            box(22,0,15,23,0,16,BARREL);
        }else{
            gallery(3,18,14,9);silo(28,25,3,11,wall);
            vault(6,27,3);lamp(30,12,6);
            for(int x=16;x<=22;x+=3)put(x,0,24,STONECUTTER);
        }
    }
    private void smelting(int p){
        if(p<=2){
            int x=p==1?8:24;
            if(p==1)yard(1,1,32,13,POLISHED_ANDESITE);
            hall(x,1,13,7,8,false);
            for(int u=-4;u<=4;u+=4)furnace(x+u,7,BLAST_FURNACE);
            chimney(x,3,p==1?20:25);vault(x-3,12,3);
        }else{
            silo(16,5,3,15,COPPER);gallery(8,27,11,8);
            for(int x:new int[]{3,30})lamp(x,12,6);
        }
    }
    private void alloys(int p){
        if(p<=2){
            int mid=p==1?8:24;
            if(p==1)yard(1,1,32,13,SMOOTH_STONE);
            hall(mid,1,13,7,p==1?6:9,false);
            for(int x=mid-4;x<=mid+4;x+=4){
                if(p==1)mixer(x,6);
                else {
                    // SiteBuild charges the captured blaze item. Match normal placement before fuelling.
                    put(x,0,6,AllBlocks.BLAZE_BURNER.getDefaultState()
                        .setValue(BlazeBurnerBlock.HEAT_LEVEL,BlazeBurnerBlock.HeatLevel.SMOULDERING));
                    put(x,1,6,AllBlocks.BASIN.get());
                    put(x,3,6,AllBlocks.MECHANICAL_MIXER.get());
                    put(x+1,3,6,AllBlocks.COGWHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Y));
                    put(x+1,2,6,PlantMachines.gear(Direction.Axis.X));crank(x+1,2,7,SOUTH);
                }
            }
            vault(mid-3,11,3);
        }else{
            chimney(16,4,21);casting(25,10,false);casting(28,10,true);
            gallery(6,27,3,8);
        }
    }
    private void metals(int p){
        int x=p==1?42:p==2?15:69;
        if(p==1){
            yard(1,1,83,47,POLISHED_ANDESITE);
            hall(25,3,81,5,7,true);
            gallery(5,79,18,12);
        }
        silo(x,9,6,p==1?26:p==2?20:23,p==1?COPPER:p==2?GREEN:wall);
        chimney(x+10,8,27+p*4);
        hall(x-4,31,46,8,8+p,false);
        hall(x+7,31,42,3,6,false);
        mill(x-6,25);mill(x-2,25);
        for(int a=2;a<=8;a+=3){put(x+a,0,25,CAULDRON);put(x+a,1,25,IRON_BARS);}
        for(int a=-9;a<=-1;a+=4)furnace(x+a,35,BLAST_FURNACE);
        press(x-8,41);mixer(x-4,41);casting(x,40,true);casting(x+6,35,false);
        vault(x+5,39,3);vault(x-8,44,3);
        for(int a:new int[]{-11,11})lamp(x+a,46,5);
    }
    private void combine(String id,int p){
        boolean food=id.equals("D11"),wood=id.equals("D10");
        if(p==1){
            yard(1,1,49,30,wood?deck:food?SMOOTH_STONE:POLISHED_ANDESITE);
            hall(24,2,25,8,9,false);
            if(wood){stock(21,5,12);saw(26,7);saw(26,14);}
            else {
                silo(24,8,5,19,food?SMOOTH_SANDSTONE:wall);
                for(int x=20;x<=28;x+=4)mill(x,17);
            }
            vault(22,22,3);
        }else if(p==2){
            hall(8,1,28,7,6,false);
            if(wood){stock(5,4,16);for(int z=5;z<=23;z+=6)saw(10,z);}
            else if(food){for(int z=4;z<=22;z+=6){mixer(6,z);put(11,0,z,CAULDRON);}}
            else {for(int z=4;z<=22;z+=6){saw(5,z);put(10,0,z,STONECUTTER);}}
            vault(6,26,3);gallery(9,28,27,9);
        }else{
            hall(41,3,28,8,8,false);chimney(42,6,25);
            for(int z:new int[]{12,20})for(int x:new int[]{37,41,45})
                furnace(x,z,food?SMOKER:FURNACE);
            if(wood)box(34,0,4,34,4,24,BRICKS);
            if(food){box(38,0,25,41,0,25,CRAFTING_TABLE);put(44,0,25,COMPOSTER);}
            if(!food&&!wood)box(35,0,25,44,0,25,CAULDRON);
            gallery(29,46,27,9);lamp(46,30,5);
        }
    }
    private void precision(int p){
        if(p==1){
            yard(1,1,49,13,SMOOTH_STONE);
            hall(7,1,20,6,6,true);
            for(int x=4;x<=16;x+=4)press(x,6);
            vault(6,11,3);
        }else if(p==2){
            hall(7,21,36,6,9,true);
            craft(23,5,3,3);craft(29,5,5,3);
            box(24,0,10,31,0,10,SMITHING_TABLE);
        }else{
            hall(7,37,49,5,5,true);
            mill(40,5);saw(44,5);press(40,10);put(45,0,10,ANVIL);
            gallery(4,46,1,9);
        }
    }
    private void assembly(int p){
        if(p==1){
            yard(1,1,49,47,SMOOTH_STONE);
            hall(8,2,48,7,10,true);
            for(int x=7;x<=43;x+=12){press(x,6);craft(x+3,6,3,3);vault(x,12,3);}
        }else if(p==2){
            for(int x:new int[]{9,41}){
                hall(x,16,43,7,x==9?7:9,false);
                for(int z=19;z<=37;z+=6){saw(x-3,z);mixer(x+2,z);}
            }
            gallery(10,40,17,12);
        }else{
            hall(40,17,33,6,8,true);
            for(int x:new int[]{19,25,31}){
                pillar(x-1,25,5);beam(x-1,5,25,3,true);
                put(x,0,25,AllBlocks.DEPOT.get());
                put(x,2,25,AllBlocks.DEPLOYER.getDefaultState().setValue(FACING,DOWN)
                    .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE,false));
                crank(x,2,26,SOUTH);
                put(x,3,25,TRIM);put(x,4,25,COPPER);
                vault(x-1,38,3);
            }
            gallery(10,40,32,12);silo(25,20,3,17,GREEN);
        }
    }
}
