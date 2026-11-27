package pro.erez.interstice.vehicle;

import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.ship.*;
/** Administrative operations are explicit, bounded to loaded plots, and never carry a PIN. */
@EventBusSubscriber(modid=Interstice.ID)
public final class VehicleCommands {
    public static final class Owners extends SavedData {
        UUID legacyOwner;
        static Owners load(CompoundTag t,HolderLookup.Provider p){var o=new Owners();if(t.hasUUID("LegacyOwner"))o.legacyOwner=t.getUUID("LegacyOwner");return o;}
        @Override public CompoundTag save(CompoundTag t,HolderLookup.Provider p){if(legacyOwner!=null)t.putUUID("LegacyOwner",legacyOwner);return t;}
    }
    private static Owners data(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Owners::new,Owners::load),"interstice_vehicle_ownership");}
    public static void adoptLegacy(BlockEntity e){var s=VehicleAccess.security(e);if(s!=null&&s.owner()==null&&e.getLevel() instanceof ServerLevel w){var id=data(w.getServer()).legacyOwner;if(id!=null){s.claim(id);VehicleAccess.changed(e);}}}
    public static List<BlockEntity> loaded(MinecraftServer server){var out=new ArrayList<BlockEntity>();for(var world:server.getAllLevels()){var container=dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(world);if(container==null)continue;for(var body:container.getAllSubLevels()){var b=body.getPlot().getBoundingBox();long volume=(long)(b.maxX()-b.minX()+1)*(b.maxY()-b.minY()+1)*(b.maxZ()-b.minZ()+1);if(volume>100000)continue;for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++){var e=world.getBlockEntity(new BlockPos(x,y,z));if(VehicleAccess.security(e)!=null)out.add(e);}}}return out;}
    public static String snapshot(MinecraftServer server){var list=new com.google.gson.JsonArray();for(var e:loaded(server)){var o=new com.google.gson.JsonObject();var body=dev.ryanhcode.sable.Sable.HELPER.getContaining(e);var at=body.logicalPose().transformPosition(e.getBlockPos().getCenter());var s=VehicleAccess.security(e);o.addProperty("body",body.getUniqueId().toString());o.addProperty("type",e instanceof Rd01Controller?"rd01":e instanceof HummerController?"hummer":e instanceof EitanController?"eitan":"skat");o.addProperty("dimension",e.getLevel().dimension().location().toString());o.addProperty("anchor",e.getBlockPos().toShortString());o.addProperty("x",at.x);o.addProperty("y",at.y);o.addProperty("z",at.z);o.addProperty("owner",s.owner()==null?"":s.owner().toString());o.addProperty("pin_configured",s.configured());if(e instanceof HummerController h){o.addProperty("fuel",h.fuelTicks);o.addProperty("occupants",Integer.bitCount(h.occupiedMask));o.addProperty("speed",h.speed);}if(e instanceof EitanController c){o.addProperty("fuel",c.fuelTicks);o.addProperty("occupants",Integer.bitCount(c.occupiedMask));o.addProperty("speed",c.speed);}list.add(o);}return list.toString();}
    @SubscribeEvent public static void commands(RegisterCommandsEvent event){if(!net.neoforged.fml.ModList.get().isLoaded("sable"))return;event.getDispatcher().register(Commands.literal("erezvehicle")
        .then(Commands.literal("access").executes(c->{var p=c.getSource().getPlayerOrException();BlockEntity e=null;if(p.getVehicle() instanceof HummerSeatEntity h)e=h.controller();else if(p.getVehicle() instanceof EitanSeatEntity s)e=s.controller();else if(p.getVehicle() instanceof SkatSeatEntity s){var hit=p.pick(12,1,false);if(hit instanceof net.minecraft.world.phys.BlockHitResult b)e=VehicleAccess.anchor(p.level(),b.getBlockPos());}else {var hit=p.pick(8,1,false);if(hit instanceof net.minecraft.world.phys.BlockHitResult b)e=VehicleAccess.anchor(p.level(),b.getBlockPos());}if(e==null)return 0;VehicleNetwork.open(p,e);return 1;}))
        .then(Commands.literal("admin").requires(s->s.hasPermission(4))
            .then(Commands.literal("list").executes(c->{c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(snapshot(c.getSource().getServer())),false);return 1;}))
            .then(Commands.literal("adopt").then(Commands.argument("owner",UuidArgument.uuid()).executes(c->{var d=data(c.getSource().getServer());d.legacyOwner=UuidArgument.getUuid(c,"owner");d.setDirty();for(var e:loaded(c.getSource().getServer()))VehicleAccess.register(e);c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal("Legacy vehicle ownership assigned; existing owners preserved"),false);return 1;})))
            .then(Commands.literal("profile").then(Commands.argument("seconds",IntegerArgumentType.integer(5,120)).executes(c->{VehicleMetrics.start(IntegerArgumentType.getInteger(c,"seconds"));return 1;})))
            .then(Commands.literal("stats").executes(c->{c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(VehicleMetrics.report()),false);return 1;}))
            .then(Commands.literal("spawn").then(Commands.literal("hummer").executes(c->spawnNearbyHummer(c.getSource())).then(Commands.argument("at",BlockPosArgument.blockPos()).executes(c->spawnHummer(c.getSource(),BlockPosArgument.getBlockPos(c,"at"),c.getSource().getEntity() instanceof ServerPlayer p?p.getUUID():data(c.getSource().getServer()).legacyOwner)).then(Commands.argument("owner",UuidArgument.uuid()).executes(c->spawnHummer(c.getSource(),BlockPosArgument.getBlockPos(c,"at"),UuidArgument.getUuid(c,"owner")))))).then(Commands.literal("eitan").then(Commands.argument("at",BlockPosArgument.blockPos()).executes(c->{EitanAssembly.create(c.getSource().getLevel(),BlockPosArgument.getBlockPos(c,"at"),c.getSource().getEntity() instanceof ServerPlayer p?p.getUUID():data(c.getSource().getServer()).legacyOwner);return 1;}).then(Commands.argument("owner",UuidArgument.uuid()).executes(c->{EitanAssembly.create(c.getSource().getLevel(),BlockPosArgument.getBlockPos(c,"at"),UuidArgument.getUuid(c,"owner"));return 1;})))).then(Commands.literal("skat").then(Commands.argument("at",BlockPosArgument.blockPos()).executes(c->{SkatAssembly.create(c.getSource().getLevel(),BlockPosArgument.getBlockPos(c,"at"),data(c.getSource().getServer()).legacyOwner);return 1;}))))));}

    private static int spawnHummer(net.minecraft.commands.CommandSourceStack source,BlockPos at,UUID owner){
        try{HummerAssembly.create(source.getLevel(),at,owner).whenComplete((body,error)->source.getServer().execute(()->{
            if(error==null)source.sendSuccess(()->net.minecraft.network.chat.Component.literal("Хаммер создан: "+at.toShortString()),false);
            else source.sendFailure(net.minecraft.network.chat.Component.literal("Не удалось завершить сборку Хаммера."));
        }));return 1;}catch(IllegalArgumentException e){source.sendFailure(net.minecraft.network.chat.Component.literal(hummerFailure(e)));return 0;}
    }
    /** Search only loaded terrain near the player; never replace terrain or retry accepted assembly. */
    private static int spawnNearbyHummer(net.minecraft.commands.CommandSourceStack source)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        var player=source.getPlayerOrException();var level=source.getLevel();var base=player.blockPosition();
        for(int radius:new int[]{6,10,14})for(int[] d:new int[][]{{radius,0},{-radius,0},{0,radius},{0,-radius},{radius,radius},{-radius,radius},{radius,-radius},{-radius,-radius}})for(int dy:new int[]{0,-1,1,-2,2,-3,3}){
            var at=base.offset(d[0],dy,d[1]);boolean floor=true;
            for(var mount:HummerData.MOUNTS){var hub=mount.hub();var support=at.offset((int)Math.round(hub[0]),-1,(int)Math.round(hub[2]));if(!level.hasChunkAt(support)||!level.getBlockState(support).isFaceSturdy(level,support,Direction.UP)){floor=false;break;}}
            if(!floor)continue;
            try{HummerAssembly.create(level,at,player.getUUID()).whenComplete((body,error)->source.getServer().execute(()->{
                if(error==null)source.sendSuccess(()->net.minecraft.network.chat.Component.literal("Хаммер создан рядом: "+at.toShortString()),false);
                else source.sendFailure(net.minecraft.network.chat.Component.literal("Не удалось завершить сборку Хаммера."));
            }));return 1;}catch(IllegalArgumentException blocked){/* No blocks were written: continue the bounded site search. */}
        }
        source.sendFailure(net.minecraft.network.chat.Component.literal("Рядом нет свободной площадки. Укажи место: /erezvehicle admin spawn hummer <x> <y> <z>. Нужна свободная зона 4 × 7 блоков."));return 0;
    }
    public static String hummerFailure(IllegalArgumentException error){
        String message=String.valueOf(error.getMessage());
        if(message.contains("overlaps an existing vehicle"))return "Место занимает другая машина.";
        if(message.contains("contains entities"))return "В зоне появления находится игрок, существо или выпавший предмет.";
        if(message.startsWith("Clear loaded Hummer site required: "))return "Появлению мешает блок: "+message.substring("Clear loaded Hummer site required: ".length())+". Нужна свободная зона 4 × 7 блоков.";
        if(message.contains("safe creator exit"))return "Нет безопасного места для выхода игрока. Отойди от площадки.";
        return "Не удалось создать Хаммер на этом месте.";
    }
    private VehicleCommands(){}
}
