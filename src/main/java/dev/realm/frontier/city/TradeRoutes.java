package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.properties.RailShape;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Player-accessible annexes and transfer yards. The depots own their inventories.
 * No assignment to a town, ship, railway schedule or colony is implied by placement. */
final class TradeRoutes extends TradePlans {
    @Override void draw(String id,int p){
        if(p==1)yard(1,1,w-2,d-4,id.startsWith("F")?deck:SMOOTH_STONE);
        switch(id){
            case "E01","E02","E03","E04","E06" -> annex(id,p);
            case "E05" -> sorting(p);
            case "E07","E12" -> road(id.equals("E12"),p);
            case "E08","E09","E10" -> rail(id,p);
            case "E11" -> bonded(p);
            case "F02" -> fishing(p);
            case "F03","F04" -> quays(id.equals("F04"),p);
            case "F09" -> navy(p);
            case "F10" -> lighthouse(p);
            case "F11","F12" -> aviation(id.equals("F11"),p);
            default -> throw new IllegalArgumentException("Unknown yard "+id);
        }
    }

    private void shelves(int x,int z,int n,int h){
        pillar(x,z,h);pillar(x+n+1,z,h);
        for(int y=0;y<h;y++)for(int i=1;i<=n;i++)
            put(x+i,y,z,y%3==2?deck.defaultBlockState():BARREL.defaultBlockState().setValue(FACING,SOUTH));
        beam(x,h,z,n+2,true);
    }
    private void ladder(int x,int z,int h){
        for(int y=0;y<=h;y++){
            put(x,y,z,TRIM);
            put(x,y,z+1,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
        }
    }
    private void relay(int x,int z,int h){
        box(x,0,z,x,h-2,z,timber);
        put(x,h-1,z,BARREL);
        put(x,h,z,AllBlocks.PACKAGE_FROGPORT.get());
        box(x+2,0,z,x+2,h,z,TRIM);
        put(x+2,h+1,z,PlantMachines.gear(net.minecraft.core.Direction.Axis.X));
        crank(x+2,h+1,z+1,SOUTH);
        put(x+2,h+2,z,AllBlocks.CHAIN_CONVEYOR.get());
        ladder(x-2,z,h-2);
        for(int i=-2;i<=2;i++)put(x+i,h-2,z-1,deck);
    }
    private void annex(String id,int p){
        if(p==1){
            if(id.equals("E06"))hall(4,1,15,3,5,true);
            else hall(6,1,15,5,id.equals("E01")?7:5,true);
            shelves(3,3,id.equals("E02")?4:9,2);
            switch(id){
                case "E01" -> vault(4,7,3);
                case "E02" -> {put(10,0,5,CARTOGRAPHY_TABLE);put(11,0,5,LECTERN);put(12,0,5,BARREL);}
                case "E03" -> shelves(3,7,5,2);
                case "E04" -> {vault(4,7,3);vault(10,7,3);}
                case "E06" -> {put(5,0,6,CRAFTING_TABLE);put(10,0,6,BARREL);}
            }
        }else if(p==2){
            switch(id){
                case "E01" -> {vault(10,7,3);shelves(3,10,3,4);shelves(9,10,3,4);}
                case "E02" -> {hall(3,7,13,2,4,false);box(3,0,8,3,0,11,BARREL);put(12,0,9,CRAFTING_TABLE);}
                case "E03" -> {shelves(10,7,2,3);vault(4,11,3);}
                case "E04" -> {shelves(2,10,3,2);shelves(9,10,3,2);}
                case "E06" -> relay(8,10,7);
            }
        }else{
            if(id.equals("E06")){
                for(int x:new int[]{3,13})pillar(x,9,12);
                beam(2,12,9,13,true);beam(3,13,9,11,true);
                for(int x:new int[]{3,13})put(x,14,9,LIGHT);
            }else if(id.equals("E02")){
                box(10,0,3,12,2,3,BOOKSHELF);
                beam(4,4,12,9,true);pillar(12,12,3);
            }else{
                hall(12,1,15,2,5,true);
                for(int x:new int[]{3,13})put(x,0,11,BARREL);
                if(id.equals("E03"))vault(10,11,3);
            }
        }
    }
    private void sorting(int p){
        if(p==1){
            hall(12,1,28,11,11,false);
            for(int z:new int[]{5,11,17,23}){
                shelves(4,z,6,4);vault(15,z,3);
                put(18,0,z,AllBlocks.PACKAGER.getDefaultState().setValue(FACING,EAST));
            }
        }else if(p==2){
            hall(37,1,28,11,8,false);
            for(int z=5;z<=23;z+=6){
                shelves(29,z,5,5);shelves(39,z,5,5);
            }
            hall(29,5,45,2,5,true);
        }else{
            relay(25,10,12);relay(25,22,12);
            for(int x:new int[]{12,37})for(int z:new int[]{7,20})lamp(x,z,6);
            for(int x:new int[]{5,41})vault(x,29,3);
        }
    }
    private void trough(int x,int z){
        box(x,0,z,x+5,0,z,OAK_FENCE);
        put(x+1,0,z+2,CAULDRON);put(x+4,0,z+2,HAY_BLOCK);
    }
    private void road(boolean caravan,int p){
        if(p==1){
            if(caravan)awning(2,2,13,9,5);
            else hall(5,1,14,4,5,true);
            trough(4,4);put(5,0,9,BARREL);put(6,0,9,CRAFTING_TABLE);
        }else if(p==2){
            hall(6,20,32,5,caravan?4:6,true);trough(23,4);
            box(22,0,9,25,0,9,HAY_BLOCK);
            if(caravan){put(28,0,9,SMOKER);put(27,0,9,BARREL);}
            else shelves(26,9,2,3);
        }else{
            for(int z:new int[]{2,12}){
                for(int x:new int[]{14,20})pillar(x,z,5);
                beam(13,6,z,9,true);
                box(13,7,z,21,7,z,slab);
                for(int x:new int[]{15,19})put(x,5,z,LIGHT);
            }
            if(caravan)awning(2,10,11,13,4);else vault(4,12,3);
        }
    }
    private void awning(int x,int z,int end,int back,int h){
        for(int i:new int[]{x,end})for(int j:new int[]{z,back})pillar(i,j,h);
        for(int i=x;i<=end;i++)for(int j=z;j<=back;j++)
            put(i,h+Math.min(2,Math.min(j-z,back-j)),j,(i-x)%4<2?cloth:WHITE_WOOL);
    }
    private void rail(String id,int p){
        boolean shop=id.equals("E10"),passenger=id.equals("E09");
        if(p==1){
            int[] lines=shop?new int[]{6,14,22}:new int[]{2};
            for(int z:lines)for(int x=0;x<w;x++){
                put(x,-1,z,x%3==0?deck:stone);
                put(x,0,z,RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
            }
            if(shop)hall(14,2,30,12,10,true);
            else hall(8,1,passenger?15:17,4,5,true);
            if(passenger){benches(3,7);benches(3,10);}
            else {shelves(4,shop?10:7,6,3);vault(6,shop?18:10,3);}
        }else if(p==2){
            if(shop){
                hall(14,31,48,12,8,true);
                for(int z:new int[]{10,18,26}){press(33,z);saw(39,z);put(43,0,z,ANVIL);}
            }else if(passenger){
                hall(8,16,32,5,7,true);benches(20,8);put(28,0,8,CARTOGRAPHY_TABLE);
            }else{
                hall(8,18,34,4,8,true);
                for(int x:new int[]{21,27})vault(x,8,3);
            }
        }else if(shop){
            hall(29,2,21,2,5,true);shelves(5,29,9,3);
            for(int x:new int[]{10,22,38})for(int z:new int[]{6,14,22})put(x,7,z,AllBlocks.ROPE_PULLEY.get());
            for(int x:new int[]{10,22,38})beam(x,8,3,23,false);
        }else if(passenger){
            awning(3,11,11,13,4);lamp(30,12,4);
        }else{
            hall(8,35,49,4,6,true);shelves(39,8,5,4);gantry(36,46,4,10);
        }
    }
    private void benches(int x,int z){
        for(int i=0;i<9;i++)if(i!=4)stairs(x+i,0,z,SPRUCE_STAIRS,NORTH);
    }
    private void gantry(int a,int b,int z,int h){
        for(int x:new int[]{a,b}){
            pillar(x,z,h);box(x-1,0,z,x+1,0,z,TRIM);
            for(int y=3;y<h;y+=4)put(x,y,z,COPPER);
            put(x,h+2,z,LIGHT);
        }
        beam(a-1,h,z,b-a+3,true);box(a-1,h+1,z,b+1,h+1,z,GREEN);
        int x=(a+b)/2;
        put(x,h-1,z,AllBlocks.ROPE_PULLEY.get());
        for(int y=h-2;y>=h-4;y--)put(x,y,z,CHAIN);
        put(x,h-5,z,COPPER);
    }
    private void bonded(int p){
        if(p<3){
            int x=p==1?8:25;
            hall(x,1,23,7,p==1?8:6,false);
            for(int z:new int[]{5,11,17}){shelves(x-4,z,4,4);vault(x+2,z,3);}
            lamp(x,27,6);
        }else{
            gantry(11,23,24,12);awning(3,26,11,30,4);put(6,0,28,CARTOGRAPHY_TABLE);
        }
    }
    private void fishing(int p){
        if(p==1){
            hall(5,1,13,4,4,true);put(5,0,5,SMOKER);put(6,0,5,BARREL);put(9,0,5,CAULDRON);
        }else if(p==2){
            pillar(3,11,4);pillar(13,11,4);beam(3,4,11,11,true);
            for(int x=4;x<=12;x++)if(x<7||x>9)box(x,2+x%2,11,x,3,11,COBWEB);
        }else{
            lamp(14,4,6);box(1,0,1,1,0,11,deck);
            for(int z:new int[]{3,9})stairs(2,0,z,SPRUCE_STAIRS,WEST);
            vault(5,8,3);
        }
    }
    private void quays(boolean cargo,int p){
        if(p==1){
            hall(8,1,14,7,cargo?8:6,false);
            if(cargo){shelves(4,4,7,4);vault(4,10,3);vault(10,10,3);}
            else {benches(4,4);benches(4,9);put(12,0,12,LECTERN);}
        }else if(p==2){
            gantry(3,13,17,cargo?14:9);
            for(int x:new int[]{2,14})lamp(x,26,7);
            if(cargo){shelves(3,22,3,3);shelves(9,22,3,3);}
            else awning(4,21,12,27,5);
        }else if(cargo){
            relay(8,27,7);
            box(3,4,20,13,4,24,deck);
            for(int x:new int[]{3,13})for(int z:new int[]{20,24})pillar(x,z,3);
            ladder(13,24,4);
        }else{
            for(int z=3;z<=24;z++){put(1,0,z,deck);stairs(2,0,z,SPRUCE_STAIRS,WEST);}
            shelves(4,28,6,2);
        }
    }
    private void navy(int p){
        if(p==1){
            hall(8,1,26,7,7,false);shelves(4,5,6,4);shelves(4,12,6,4);
            saw(6,19);press(10,19);put(8,0,23,ANVIL);
        }else if(p==2){
            hall(42,1,26,7,9,false);
            for(int z=5;z<=20;z+=5){vault(38,z,3);put(45,0,z,TARGET);put(42,0,z,FLETCHING_TABLE);}
            gantry(17,33,8,14);
        }else{
            for(int x:new int[]{16,34}){lamp(x,28,9);ladder(x,23,8);}
            hall(23,15,35,4,9,true);
            for(int x:new int[]{19,31})box(x,0,22,x,8,23,stone);
            beam(16,8,23,19,true);box(16,8,22,34,8,22,deck);
        }
    }
    private void lighthouse(int p){
        int start=p==1?0:p==2?9:18,end=start+8;
        for(int y=start;y<=end;y++){
            int r=y<6?5:y<14?4:y<21?3:2;
            for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
                if(Math.round(Math.hypot(x,z))!=r)continue;
                if(y<3&&Math.abs(x)<=1&&z>0)continue;
                put(c+x,y,7+z,y>=22?GLASS:y%7<2?BRICKS:y%5==3&&x==0?LIGHT:wall);
            }
            put(c,y,7,TRIM);put(c,y,8,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
            if(y>=22&&y<=25)put(c,y,6,SEA_LANTERN);
        }
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++){
            int r=(int)Math.round(Math.hypot(x,z));
            if(r<=4&&!(x==0&&z==1)&&r>0)put(c+x,end,7+z,p==3?GREEN:deck);
            if(r==4&&p==3)put(c+x,end+1,7+z,COPPER);
        }
        if(p==3){
            for(int r=3;r>=0;r--)box(c-r,30-r,7-r,c+r,30-r,7+r,GREEN);
            put(c,31,7,LIGHT);put(c,32,7,LIGHTNING_ROD);
        }
    }
    private void aviation(boolean shed,int p){
        if(p==1){
            hall(6,3,60,5,6,false);
            for(int z=6;z<=54;z+=8){put(4,0,z,LOOM);put(5,0,z,CRAFTING_TABLE);vault(7,z,3);}
            if(shed){
                for(int z=10;z<=55;z+=5){box(22,0,z,28,0,z,stone);box(24,1,z,26,2,z,timber);}
                beam(25,3,8,50,false);
            }else{
                for(int z=8;z<=58;z+=5)for(int x:new int[]{15,35})put(x,0,z,LIGHT);
                mast(42,14,18);
            }
        }else if(p==2){
            if(shed){
                for(int z=3;z<=63;z+=6)for(int side:SIGNS){
                    pillar(25+side*15,z,13);
                    for(int i=0;i<=15;i++){
                        int height=14+(int)Math.round(12*Math.sqrt(1-i*i/225.0));
                        box(25+i*side,height-1,z,25+i*side,height,z,TRIM);
                        if(i%4==0)put(25+i*side,height-2,z,LIGHT);
                    }
                    beam(10,13,z,31,true);
                }
            }else{
                mast(42,49,27);
                box(24,11,47,41,11,51,deck);
                for(int x:new int[]{24,32,40})for(int z:new int[]{47,51})pillar(x,z,10);
                ladder(24,51,11);
            }
        }else if(shed){
            for(int z=3;z<=63;z++)for(int i=-15;i<=15;i++){
                int height=14+(int)Math.round(12*Math.sqrt(1-i*i/225.0));
                put(25+i,height,z,Math.abs(i)<=3||z%12==6?LIGHT_BLUE_STAINED_GLASS:Math.abs(i)%5==0?COPPER:GREEN);
                if(Math.abs(i)==15)for(int y=2;y<=13;y++)
                    put(25+i,y,z,y%5==0?timber:y>6?GLASS:wall);
            }
            for(int z=13;z<=52;z+=13){gantry(17,33,z,11);saw(36,z);press(14,z);}
            hall(45,12,53,4,8,false);
        }else{
            hall(60,12,41,4,7,true);benches(16,60);benches(28,60);
            mast(42,32,22);
            awning(17,4,32,11,6);
        }
    }
    private void mast(int x,int z,int height){
        for(int i:SIGNS)for(int j:SIGNS)pillar(x+2*i,z+2*j,height);
        for(int y=4;y<=height;y+=6){
            for(int i:SIGNS){beam(x-2,y,z+2*i,5,true);beam(x+2*i,y,z-2,5,false);}
        }
        box(x-3,height,z-3,x+3,height,z+3,deck);
        ladder(x,z+3,height);
        box(x,height+1,z,x,height+5,z,COPPER);
        box(x-5,height+3,z,x,height+4,z,cloth);put(x,height+6,z,LIGHT);
    }
}
