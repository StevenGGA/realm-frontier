package mcc.live;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.core.BlockPos;

/** The mask is compiled into additive, non-overlapping drawings. A section is
 * never shared by two ranks, even when the bounding volumes intersect. */
record StageBook(List<Rank> ranks, int blocks, String revision) {
    record Part(String file,int x,int y,int z,int blocks,int width,int height,int depth,String sha) {
        BlockPos anchor(WonderPlan plan,BlockPos entrance) {
            return entrance.offset(x-plan.width()/2,y,z+1-plan.depth());
        }
        boolean authentic(Path base) throws Exception {
            return sha.equals(hash(bytes(base.resolve(file))));
        }
    }
    record Rank(String name,List<Part> parts,int blocks){}
    static final StageBook INVALID = new StageBook(List.of(),0,"");
    static String hash(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }
    private static byte[] bytes(Path file) throws IOException {
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>8_000_000)
            throw new IOException("Missing or oversized "+file.getFileName());
        return Files.readAllBytes(file);
    }
    static StageBook read(Path base,WonderPlan p,int count) throws Exception {
        Path index=base.resolve("index").resolve(p.code()+".stages.tsv");
        if(Files.size(index)>512_000)throw new IOException("Oversized index");
        byte[] raw=bytes(index);
        var digest=MessageDigest.getInstance("SHA-256");
        digest.update(raw);
        var ranks=new ArrayList<Rank>();
        int sum=0;
        for(String line:new String(raw,StandardCharsets.UTF_8).lines().toList()){
            var a=line.split("\t",-1);
            if(a.length!=10)throw new IOException(line);
            int r=Integer.parseInt(a[0]);
            if(r<=0||r>count||r<ranks.size()||r>ranks.size()+1||a[1].isBlank()||a[1].length()>48)
                throw new IOException(line);
            if(r>ranks.size())ranks.add(new Rank(a[1],new ArrayList<>(),0));
            Rank rank=ranks.get(r-1);
            String expected=String.format(Locale.ROOT,"%s/s%02d_n%03d.blueprint",
                p.code().toLowerCase(Locale.ROOT),r,rank.parts.size());
            if(!a[2].equals(expected)||!rank.name.equals(a[1])||rank.parts.size()>=1000)throw new IOException(line);
            byte[] bp=bytes(base.resolve(a[2]));
            digest.update(bp);
            var piece=new Part(a[2],Integer.parseInt(a[3]),Integer.parseInt(a[4]),Integer.parseInt(a[5]),
                Integer.parseInt(a[6]),Integer.parseInt(a[7]),Integer.parseInt(a[8]),Integer.parseInt(a[9]),hash(bp));
            long vol=(long)piece.width*piece.height*piece.depth;
            if(piece.width<1||piece.depth<1||piece.height<1||piece.width>208||piece.depth>208||piece.height>256||
                vol>2_650_000||piece.blocks<1||piece.blocks>vol||
                piece.x-piece.width/2<0||piece.x+(piece.width-1)/2>=p.width()||
                piece.z-piece.depth/2<0||piece.z+(piece.depth-1)/2>=p.depth()||
                piece.y<p.bottom()||piece.y>p.top()||piece.y+piece.height-1>p.top())throw new IOException(line);
            rank.parts.add(piece);
            sum=Math.addExact(sum,piece.blocks);
        }
        var rev=HexFormat.of().formatHex(digest.digest());
        if(ranks.size()!=count||!rev.equals(Files.readString(index.resolveSibling(p.code()+".stages.sha256")).strip()))
            throw new IOException("Incomplete or modified "+p.code());
        return new StageBook(ranks.stream().map(r->new Rank(r.name,List.copyOf(r.parts),
            r.parts.stream().mapToInt(Part::blocks).sum())).toList(),sum,rev);
    }
    Part part(int done,int index){
        if(done<0||done>=ranks.size())return null;
        var list=ranks.get(done).parts;
        return index<0||index>=list.size()?null:list.get(index);
    }
}
