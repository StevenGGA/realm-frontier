package dev.realm.frontier.city;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.flat.*;
import net.minecraft.world.entity.EntityType;
import static net.minecraft.world.level.block.Blocks.*;

public final class CrownMap {
    final ServerLevel w;
    private final Random rand=new Random(41520L);
    CrownMap(ServerLevel w){this.w=w;}
    public static WorldDimensions sea(RegistryAccess reg,WorldDimensions d){
        if(!List.of("tide","crown","low","nativebuild").contains(System.getProperty("realm.foundry","")))return d;
        var base=((FlatLevelSource)d.overworld()).settings();
        var s=base.withBiomeAndLayers(List.of(new FlatLayerInfo(1,BEDROCK),new FlatLayerInfo(3,SANDSTONE),
            new FlatLayerInfo(19,WATER)),Optional.of(HolderSet.direct()),base.getBiome());
        return d.replaceOverworldGenerator(reg,new FlatLevelSource(s));
    }
    BlockPos at(int x,int y,int z){return new BlockPos(x,y-40,z);}
    void set(int x,int y,int z,Block b){set(x,y,z,b.defaultBlockState());}
    void set(int x,int y,int z,BlockState s){w.setBlock(at(x,y,z),s,18);}
    void box(int x,int y,int z,int a,int b,int c,Block type){box(x,y,z,a,b,c,type.defaultBlockState());}
    void box(int x,int y,int z,int a,int b,int c,BlockState type){
        for(int i=Math.min(x,a);i<=Math.max(x,a);i++)for(int k=Math.min(z,c);k<=Math.max(z,c);k++)
            for(int j=Math.min(y,b);j<=Math.max(y,b);j++)set(i,j,k,type);
    }
    void land(int z){
        for(int x=-226;x<=103;x++){
            boolean canal=z>=-6&&z<=1&&x>=-104;
            double distance=Math.hypot(Math.max(0,-191-x),Math.max(0,Math.abs(z)-109));
            double radius=19+Math.sin(x*.09+z*.06)*4+Math.sin(z*.17-x*.21)*2;
            if(canal||distance>radius)continue;
            boolean wharf=x>=92;
            boolean beach=distance>=radius-3&&!wharf;
            boolean road=Math.abs(z-50)<=3||z>=-44&&z<=-39&&x>=-110||x>=-4&&x<=3||
                x>=-39&&x<=-33&&z>=-50||z>=-11&&z<=6&&x>=-104||x>=89&&x<=91;
            int u=Math.abs(x-47),v=Math.abs(z-50);
            if(u<=42&&v<=42)road=(u==8||u==9||u==25||u==26||u==42||v==8||v==9||v==25||v==26||v==42||u<=7&&v<=7);
            boolean embank=x>=-105&&(z==-7||z==2||x==-105&&z>=-7&&z<=2);
            int top=beach?-1:0;
            if(distance>3&&!road&&!wharf&&!beach)
                top=(int)Math.max(0,Math.min(radius-distance-3,distance-3)*(.8+.36*Math.sin(x*.2-z*.18)));
            Block surface=embank?POLISHED_ANDESITE:beach?SAND:road?rand.nextInt(6)==0?ANDESITE:STONE_BRICKS:GRASS_BLOCK;
            box(x,-3,z,x,top-1,z,embank||wharf?STONE_BRICKS:beach?SANDSTONE:DIRT);
            set(x,top,z,surface);
            if(distance>5&&!beach&&!wharf&&!road){
                if(rand.nextInt(27)==0)tree(x,top,z,false);
                else if(rand.nextInt(4)==0)set(x,top+1,z,rand.nextInt(7)==0?POPPY:SHORT_GRASS);
            }
        }
    }
    void tree(int x,int y,int z,boolean pink){
        int h=pink?5:5+rand.nextInt(5);
        var leaf=(pink?CHERRY_LEAVES:SPRUCE_LEAVES).defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
        for(int j=-2;j<=2;j++){
            int radius=pink?3-Math.abs(j)/2:2-(j+2)/2;
            for(int i=-radius;i<=radius;i++)for(int k=-radius;k<=radius;k++)
                if(i*i+k*k<=radius*radius+1)set(x+i,y+h+j,z+k,leaf);
        }
        box(x,y+1,z,x,y+h,z,pink?CHERRY_LOG:SPRUCE_LOG);
    }
    void bridge(int x,int width){
        for(int z=-10;z<=5;z++){
            int v=Math.min(z+10,5-z),h=Math.min(3,v/2);
            box(x-width,h-1,z,x+width,h,z,v<3?STONE_BRICKS:SPRUCE_PLANKS);
            for(int i:new int[]{x-width,x+width}){
                set(i,h,z,POLISHED_DEEPSLATE);
                set(i,h+1,z,STRIPPED_MANGROVE_LOG);
                set(i,h+2,z,DARK_OAK_SLAB);
                if(v==0||v==5){
                    box(i,-3,z,i,h+2,z,STRIPPED_DARK_OAK_LOG);
                    set(i,h+3,z,SHROOMLIGHT);set(i,h+4,z,DEEPSLATE_TILE_SLAB);
                }
            }
        }
    }
    void lamp(int x,int z){
        set(x,1,z,STONE_BRICKS);
        box(x,2,z,x,4,z,DARK_OAK_FENCE);
        set(x,5,z,OCHRE_FROGLIGHT);
        set(x,6,z,DEEPSLATE_TILE_SLAB);
    }
    void avenue(){
        for(int x:new int[]{-85,-36,0,47})bridge(x,x==-36?5:3);
        for(int x=-97;x<=85;x+=7){
            if(Math.abs(x+85)<6||Math.abs(x+36)<8||Math.abs(x)<6||Math.abs(x-47)<6)continue;
            for(int z:new int[]{-8,3}){
                if(x%2==0){tree(x,0,z,true);set(x,0,z,DIRT);}
                else lamp(x,z);
            }
        }
        for(int z=11;z<103;z+=10)if(Math.abs(z-50)>5)lamp(-3,z);
        for(int z=-99;z<-16;z+=10)if(Math.abs(z+41)>5)tree(2,0,z,z%3!=0);
    }
    void fort(int x,int z,boolean gate,boolean side){
        for(int j=1;j<=9;j++){
            int d=j<=2?5:4;
            for(int i=-d;i<=d;i++)for(int k=-d;k<=d;k++)if(j==9||Math.abs(i)==d||Math.abs(k)==d){
                if(gate&&j<=6&&Math.abs(side?k:i)<=(j==6?2:3))continue;
                set(x+i,j,z+k,j==9||j==3?DEEPSLATE_BRICKS:STONE_BRICKS);
            }
        }
        for(int i:new int[]{-4,4})for(int k:new int[]{-4,4}){
            box(x+i,10,z+k,x+i,13,z+k,STRIPPED_MANGROVE_LOG);
            set(x+i,12,z+k-(k>0?1:-1),SHROOMLIGHT);
        }
        for(int n=0;n<5;n++){
            int d=6-n;
            for(int i=-d;i<=d;i++)for(int k=-d;k<=d;k++){
                boolean peak=Math.abs(i)==d&&Math.abs(k)==d;
                set(x+i,14+n+(peak?1:0),z+k,n==4?POLISHED_BLACKSTONE:DEEPSLATE_TILES);
            }
        }
        box(x,19,z,x,22,z,DARK_OAK_FENCE);box(x+1,21,z,x+3,22,z,RED_WOOL);
        set(x,23,z,GOLD_BLOCK);
    }
    void wall(){
        for(int z=-109;z<=105;z++){
            if(Math.abs(z-50)<=5||Math.abs(z+41)<=5)continue;
            box(-107,1,z,-105,5,z,STONE_BRICKS);
            set(-107,6,z,DEEPSLATE_BRICKS);
            if(z%2==0)set(-107,7,z,STONE_BRICKS);
        }
        for(int z:new int[]{-109,105})for(int x=-106;x<=90;x++){
            if(Math.abs(x+36)<=5||Math.abs(x)<=5)continue;
            box(x,1,z-1,x,5,z+1,STONE_BRICKS);
            set(x,6,z+Integer.signum(z),DEEPSLATE_BRICKS);
            if(x%2==0)set(x,7,z+Integer.signum(z),STONE_BRICKS);
        }
        for(int z:new int[]{-109,105})for(int x:new int[]{-106,-72,-36,0,31,61,89})fort(x,z,x==0||x==-36,false);
        for(int z:new int[]{-76,-41,-10,20,50,79})fort(-106,z,z==-41||z==50,true);
    }
    void animals(){
        for(int[] a:new int[][]{{-146,-80},{-141,-76},{-139,-82},{-127,-80},{-121,-78},{-119,-84}}){
            var animal=a[0]<-130?EntityType.COW.create(w):EntityType.SHEEP.create(w);
            if(animal!=null&&w.isEmptyBlock(at(a[0],1,a[1]))){
                animal.setPersistenceRequired();
                animal.moveTo(a[0]+.5,-39,a[1]+.5,rand.nextInt(360),0);
                w.addFreshEntity(animal);
            }
        }
    }
}
