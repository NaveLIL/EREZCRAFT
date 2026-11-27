package pro.erez.interstice.vehicle;

import net.minecraft.core.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/** Static chunk terrain. No entity, ticker, random tick, or per-cell inventory. */
public final class RoadSurfaceBlock extends Block {
    // Minecraft integer properties are nonnegative; encode signed sixteenths with +2.
    public static final IntegerProperty BASE=IntegerProperty.create("base",0,20),RISE=IntegerProperty.create("rise",0,4);
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty MARK=BooleanProperty.create("mark");
    private static final VoxelShape[] CACHE=new VoxelShape[21*5*4];
    public RoadSurfaceBlock(){super(Properties.ofFullCopy(Blocks.STONE).strength(3,12));registerDefaultState(stateDefinition.any().setValue(BASE,18).setValue(RISE,2).setValue(FACING,Direction.NORTH).setValue(MARK,false));}
    public static int base(BlockState s){return s.getValue(BASE)-2;}
    public static int rise(BlockState s){return s.getValue(RISE)-2;}
    public static BlockState profile(BlockState s,int base,int rise){return s.setValue(BASE,base+2).setValue(RISE,rise+2);}
    @Override public boolean useShapeForLightOcclusion(BlockState s){return true;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(BASE,RISE,FACING,MARK);}
    public static double u(Direction direction,double x,double z){return switch(direction){case NORTH->1-z;case SOUTH->z;case EAST->x;default->1-x;};}
    public static double x(Direction d,double u,double v){return d==Direction.EAST?u:d==Direction.WEST?1-u:v;}
    public static double z(Direction d,double u,double v){return d==Direction.NORTH?1-u:d==Direction.SOUTH?u:v;}
    public static double height(BlockState s,double x,double z){return RoadMath.height(base(s),rise(s),u(s.getValue(FACING),x,z));}
    public static VoxelShape form(BlockState s){
        int base=base(s),rise=rise(s),f=s.getValue(FACING).get2DDataValue(),key=((base+2)*5+rise+2)*4+f;
        var cached=CACHE[key];if(cached!=null)return cached;
        var direction=s.getValue(FACING);var pieces=new java.util.ArrayList<VoxelShape>();
        for(int i=0;i<8;i++){
            double a=i/8.,b=(i+1)/8.,height=RoadMath.height(base,rise,(a+b)/2);if(height<=0)continue;
            double x0=x(direction,a,0),x1=x(direction,b,1),z0=z(direction,a,0),z1=z(direction,b,1);
            pieces.add(Shapes.box(Math.min(x0,x1),0,Math.min(z0,z1),Math.max(x0,x1),height,Math.max(z0,z1)));
        }
        return CACHE[key]=pieces.isEmpty()?Shapes.empty():Shapes.or(pieces.getFirst(),pieces.subList(1,pieces.size()).toArray(VoxelShape[]::new)).optimize();
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return form(s);}
    @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return form(s);}
    @Override protected boolean propagatesSkylightDown(BlockState s,BlockGetter w,BlockPos p){return Math.min(base(s),base(s)+rise(s))<16;}
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return s.rotate(m.getRotation(s.getValue(FACING)));}
}
