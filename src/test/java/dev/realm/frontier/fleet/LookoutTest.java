package dev.realm.frontier.fleet;

import java.util.HashSet;
import java.util.Set;

/** Pure grid tests. No registry bootstrap, world, client, or Sable body. */
public final class LookoutTest {
    private LookoutTest(){}
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static long key(int x,int z){return (long)x<<32|(z&0xffffffffL);}

    private static Set<Long> columns(double cx,double cz,double yaw,boolean turn,double sign,boolean pivot){
        var seen=new HashSet<Long>();
        require(Lookout.scan(cx,cz,Math.sin(yaw),-Math.cos(yaw),10,30,20,turn,sign,pivot,(x,z,d,h)->{
            require(d==3&&h==21,"flagship depth or mast clearance");
            require(seen.add(key(x,z)),"repeated probe");
            return true;
        }),"clear water");
        require(!seen.isEmpty()&&seen.size()<(turn?1350:250),"unbounded scan "+seen.size());
        return seen;
    }
    private static void footprint(Set<Long> seen,double cx,double cz,double yaw,double along,double side){
        int x=(int)Math.floor(cx+Math.sin(yaw)*along+Math.cos(yaw)*side);
        int z=(int)Math.floor(cz-Math.cos(yaw)*along+Math.sin(yaw)*side);
        require(seen.contains(key(x,z)),"missed "+x+","+z);
    }
    private static void sweep(double cx,double cz,double yaw){
        var straight=columns(cx,cz,yaw,false,0,false);
        for(int i=0;i<24;i++)for(int j=-42;j<=42;j++)
            footprint(straight,cx,cz,yaw,30.51+i*.25,j*.249);
        for(int sign:new int[]{-1,1}){
            var turn=columns(cx,cz,yaw,true,sign,true);
            // Independent points on the entering broadside and both end faces. Half steps
            // between scanner poses expose angular aliasing on the largest ship.
            for(int i=1;i<=60;i++){
                double a=yaw+sign*.005*i;
                for(int end:new int[]{-1,1}){
                    for(int k=1;k<=61;k++)
                        footprint(turn,cx,cz,a,end*k*.5,end*sign*10.5);
                    for(int k=0;k<=21;k++)
                        footprint(turn,cx,cz,a,end*30.5,-end*sign*k*.5);
                }
            }
        }
    }
    public static void main(String[] args){
        // A single column between the old oblique sample rays must be enough to veto motion.
        double u=Math.sqrt(.5);
        require(!Lookout.scan(.5,.5,u,-u,6,16,12,false,0,false,(x,z,d,h)->{
            require(d==2&&h==13,"tug depth or headroom");
            return x!=12||z!=-14;
        }),"diagonal bridge pier");
        require(!Lookout.scan(.5,.5,0,-1,10,30,20,false,0,false,
            (x,z,d,h)->x!=0||z!=-33||d<=2),"shallow flagship route");
        require(!Lookout.scan(.5,.5,0,-1,10,30,20,false,0,false,
            (x,z,d,h)->x!=0||z!=-33||h<=20),"low bridge");
        int[] probes={0};
        require(!Lookout.scan(.5,.5,0,-1,4,10,5,false,0,false,(x,z,d,h)->{
            require(d==2&&h==6,"packet dimensions");
            probes[0]++;
            return false;
        })&&probes[0]==1,"unknown area must abort immediately");
        var pivot=columns(.5,.5,0,true,1,true);
        require(pivot.contains(key(19,-26))&&pivot.contains(key(-19,26)),"right bow / left stern");
        require(!pivot.contains(key(-19,-26))&&!pivot.contains(key(19,26)),"wrong turning direction");
        require(!pivot.contains(key(0,-36))&&columns(.5,.5,0,true,1,false).contains(key(0,-36)),
            "stationary turn should not require a full ahead run");
        for(double angle:new double[]{0,.19,Math.PI/4,1.74,3.8,5.57})sweep(-34.27,9.41,angle);
        require(!Lookout.scan(0,0,0,0,6,16,12,false,0,false,(x,z,d,h)->true),"zero heading");
        require(!Lookout.scan(0,0,Double.NaN,1,6,16,12,false,0,false,(x,z,d,h)->true),"invalid heading");
        System.out.println("LookoutTest OK oblique piers, swept bow and stern, pivot, loaded-area veto, depth and height");
    }
}
