package pro.erez.interstice.vehicle;

import net.minecraft.commands.*;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import pro.erez.interstice.Interstice;
import java.util.*;

/** Bounded administration, merged with the existing fleet command tree. */
@EventBusSubscriber(modid=Interstice.ID)
public final class RoadCommands {
    @SubscribeEvent public static void commands(RegisterCommandsEvent e){if(!net.neoforged.fml.ModList.get().isLoaded("offroad"))return;e.getDispatcher().register(Commands.literal("erezvehicle").then(Commands.literal("admin").requires(s->s.hasPermission(4)).then(Commands.literal("spawn").then(Commands.literal("rd01").executes(c->nearby(c.getSource())).then(Commands.argument("at",BlockPosArgument.blockPos()).executes(c->spawn(c.getSource(),BlockPosArgument.getBlockPos(c,"at"),c.getSource().getEntity() instanceof ServerPlayer p?p.getUUID():null)).then(Commands.argument("owner",UuidArgument.uuid()).executes(c->spawn(c.getSource(),BlockPosArgument.getBlockPos(c,"at"),UuidArgument.getUuid(c,"owner")))))))));}
    private static int spawn(CommandSourceStack source,BlockPos at,UUID owner){try{Rd01Assembly.create(source.getLevel(),at,owner).whenComplete((body,error)->source.getServer().execute(()->{if(error==null)source.sendSuccess(()->Component.translatable("interstice.rd01.created"),false);else source.sendFailure(Component.translatable("interstice.rd01.create_failed"));}));return 1;}catch(IllegalArgumentException error){source.sendFailure(Component.literal(failure(error)));return 0;}}
    private static int nearby(CommandSourceStack source)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        var player=source.getPlayerOrException();var level=source.getLevel();var base=player.blockPosition();
        for(int radius:new int[]{9,14,20})for(int[] d:new int[][]{{radius,0},{-radius,0},{0,radius},{0,-radius},{radius,radius},{-radius,radius},{radius,-radius},{-radius,-radius}})for(int dy:new int[]{0,-1,1,-2,2}){
            var at=base.offset(d[0],dy,d[1]);boolean supported=true;
            for(var mount:Rd01Data.MOUNTS){var h=mount.hub();var p=at.offset((int)Math.floor(h[0]),-1,(int)Math.floor(h[2]));if(!level.hasChunkAt(p)||!level.getBlockState(p).isFaceSturdy(level,p,Direction.UP)){supported=false;break;}}
            if(!supported)continue;try{Rd01Assembly.create(level,at,player.getUUID()).whenComplete((body,error)->source.getServer().execute(()->{if(error==null)source.sendSuccess(()->Component.translatable("interstice.rd01.created"),false);else source.sendFailure(Component.translatable("interstice.rd01.create_failed"));}));return 1;}catch(IllegalArgumentException blocked){/* Read-only rejected site. */}
        }
        source.sendFailure(Component.translatable("interstice.rd01.site_required"));return 0;
    }
    public static String failure(IllegalArgumentException e){String text=String.valueOf(e.getMessage());String key=text.contains("overlaps")?"overlap":text.contains("entities")?"occupied":text.contains("creator exit")?"safe_exit":"site_required";return Component.translatable("interstice.rd01."+key).getString();}
    private RoadCommands(){}
}
