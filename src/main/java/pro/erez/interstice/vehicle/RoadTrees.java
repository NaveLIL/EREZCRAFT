package pro.erez.interstice.vehicle;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Bounded natural-tree preflight. No world writes or chunk generation. */
public final class RoadTrees {
    public static boolean log(BlockState s){return s.is(BlockTags.LOGS)&&!BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().contains("stripped");}
    public static boolean leaves(BlockState s){return s.is(BlockTags.LEAVES)&&(!s.hasProperty(LeavesBlock.PERSISTENT)||!s.getValue(LeavesBlock.PERSISTENT));}
    public static boolean vegetation(BlockState s){return log(s)||leaves(s);}
    public static Set<BlockPos> plan(ServerLevel world,BlockPos seed,Consumer<BlockPos> loaded){
        var logs=new LinkedHashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();queue.add(seed.immutable());boolean canopy=false,root=false;
        while(!queue.isEmpty()){
            var at=queue.removeFirst();if(logs.contains(at))continue;loaded.accept(at);if(!log(world.getBlockState(at)))continue;
            if(Math.abs(at.getX()-seed.getX())>8||Math.abs(at.getZ()-seed.getZ())>8||Math.abs(at.getY()-seed.getY())>32||logs.size()>=128)throw new IllegalArgumentException("tree_too_large");
            logs.add(at);loaded.accept(at.below());root|=world.getBlockState(at.below()).is(BlockTags.DIRT)||world.getBlockState(at.below()).is(BlockTags.SAND);
            for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
                if(x==0&&y==0&&z==0)continue;var next=at.offset(x,y,z);loaded.accept(next);var state=world.getBlockState(next);canopy|=leaves(state);if(log(state)&&!logs.contains(next))queue.add(next);
            }
        }
        if(logs.isEmpty()||!canopy||!root)throw new IllegalArgumentException("tree_not_natural");
        // Canopy outside the clearance prism decays normally, avoiding an unbounded
        // flood fill through a forest of touching leaves. Timber is collected.
        return Collections.unmodifiableSet(logs);
    }
    private RoadTrees(){}
}
