package pro.erez.social;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import com.linceros.couplesmod.init.CouplesAttachments;
import static net.minecraft.commands.Commands.*;

public final class SocialCommands {
    private interface Action { void run() throws Exception; }
    private static int run(CommandSourceStack source,Action action){
        try{action.run();return 1;}catch(Exception error){
            String code=error instanceof IllegalArgumentException||error instanceof IllegalStateException?error.getMessage():"operation_failed";
            source.sendFailure(Component.translatable("erez_social.error."+code));return 0;
        }
    }
    private static ServerPlayer player(CommandSourceStack s)throws CommandSyntaxException{return s.getPlayerOrException();}
    private static FamilyStore families(CommandSourceStack s){return FamilyStore.get(s.getServer());}
    private static void modify(CommandSourceStack s,Action operation)throws Exception{
        var store=families(s);var before=store.registry.snapshot(System.currentTimeMillis());
        try{operation.run();store.flush(s.getServer());}catch(Exception error){store.registry=FamilyRegistry.restore(before,System.currentTimeMillis());store.setDirty();throw error;}
    }
    private static void changed(CommandSourceStack s,Action operation)throws Exception{modify(s,operation);s.sendSuccess(()->Component.translatable("erez_social.saved"),false);}
    public static void register(RegisterCommandsEvent event){
        event.getDispatcher().register(literal("family").requires(s->s.getEntity() instanceof ServerPlayer)
            .executes(c->run(c.getSource(),()->info(c.getSource())))
            .then(literal("create").then(argument("name",StringArgumentType.greedyString()).executes(c->run(c.getSource(),()->changed(c.getSource(),()->families(c.getSource()).registry.create(player(c.getSource()).getUUID(),StringArgumentType.getString(c,"name"),System.currentTimeMillis()))))))
            .then(literal("rename").then(argument("name",StringArgumentType.greedyString()).executes(c->run(c.getSource(),()->changed(c.getSource(),()->families(c.getSource()).registry.rename(player(c.getSource()).getUUID(),StringArgumentType.getString(c,"name")))))))
            .then(literal("invite").then(argument("player",EntityArgument.player()).executes(c->run(c.getSource(),()->invite(c.getSource(),EntityArgument.getPlayer(c,"player"),FamilyRegistry.Role.ADULT)))))
            .then(literal("adopt").then(argument("player",EntityArgument.player()).executes(c->run(c.getSource(),()->invite(c.getSource(),EntityArgument.getPlayer(c,"player"),FamilyRegistry.Role.CHILD)))))
            .then(literal("accept").then(argument("invitation",UuidArgument.uuid()).executes(c->run(c.getSource(),()->changed(c.getSource(),()->families(c.getSource()).registry.accept(player(c.getSource()).getUUID(),UuidArgument.getUuid(c,"invitation"),System.currentTimeMillis()))))))
            .then(literal("decline").then(argument("invitation",UuidArgument.uuid()).executes(c->run(c.getSource(),()->changed(c.getSource(),()->families(c.getSource()).registry.reject(player(c.getSource()).getUUID(),UuidArgument.getUuid(c,"invitation")))))))
            .then(literal("leave").executes(c->run(c.getSource(),()->changed(c.getSource(),()->families(c.getSource()).registry.leave(player(c.getSource()).getUUID())))))
            .then(literal("owner").then(argument("player",EntityArgument.player()).executes(c->run(c.getSource(),()->changed(c.getSource(),()->families(c.getSource()).registry.transferOwner(player(c.getSource()).getUUID(),EntityArgument.getPlayer(c,"player").getUUID()))))))
            .then(literal("vehicles").then(argument("share",BoolArgumentType.bool()).executes(c->run(c.getSource(),()->changed(c.getSource(),()->families(c.getSource()).registry.shareVehicles(player(c.getSource()).getUUID(),BoolArgumentType.getBool(c,"share"))))))));
        event.getDispatcher().register(literal("shekel").requires(s->s.getEntity() instanceof ServerPlayer)
            .executes(c->run(c.getSource(),()->{
                var p=player(c.getSource());p.sendSystemMessage(Component.translatable("erez_social.balance",BankRuntime.balance(p.server,p.getUUID())));
                for(var t:BankRuntime.service(p.server).history(p.getUUID(),5)){
                    String state=t.pending()?"pending":t.reason().equals("ok")?"completed":"rejected";
                    p.sendSystemMessage(Component.translatable("erez_social.transfer_row",Component.translatable("erez_social.direction."+t.direction().name().toLowerCase(Locale.ROOT)),t.amount(),Component.translatable("erez_social.transfer."+state),t.id().toString().substring(0,8)));
                }
            }))
            .then(literal("fromdiscord").then(argument("amount",LongArgumentType.longArg(1,10000000)).executes(c->run(c.getSource(),()->transfer(c.getSource(),TransferJournal.Direction.TO_GAME,LongArgumentType.getLong(c,"amount"))))))
            .then(literal("todiscord").then(argument("amount",LongArgumentType.longArg(1,10000000)).executes(c->run(c.getSource(),()->transfer(c.getSource(),TransferJournal.Direction.TO_DISCORD,LongArgumentType.getLong(c,"amount")))))));
        event.getDispatcher().register(literal("erezsocial_bridge").requires(s->s.hasPermission(4)&&s.getEntity()==null)
            .then(literal("chat")
                .then(literal("poll").executes(c->json(c.getSource(),()->{
                    if(!Social.config.chatBridge())throw new IllegalStateException("chat_disabled");
                    return Map.of("version",1,"messages",ChatStore.get(c.getSource().getServer()).poll(c.getSource().getServer()));
                })))
                .then(literal("ack").then(argument("id",UuidArgument.uuid()).executes(c->json(c.getSource(),()->{
                    if(!Social.config.chatBridge())throw new IllegalStateException("chat_disabled");
                    var id=UuidArgument.getUuid(c,"id");ChatStore.get(c.getSource().getServer()).acknowledge(c.getSource().getServer(),id);return Map.of("version",1,"id",id,"acked",true);
                })))))
            .then(literal("status").executes(c->json(c.getSource(),()->{
                var server=c.getSource().getServer();var core=ModList.get().getModContainerById("interstice").orElseThrow().getModInfo().getVersion().toString();
                var players=server.getPlayerList().getPlayers().stream().map(p->Map.of("uuid",p.getUUID().toString(),"name",p.getGameProfile().getName())).toList();
                return Map.of("version",1,"pack",Social.config.packVersion(),"minecraft",server.getServerVersion(),"core",core,"players",players,"maxPlayers",server.getMaxPlayers());
            })))
            .then(literal("transfers")
                .then(literal("poll").executes(c->json(c.getSource(),()->{enabled();return Map.of("version",1,"transfers",BankRuntime.service(c.getSource().getServer()).pending(8));})))
                .then(literal("ack").then(argument("id",UuidArgument.uuid()).executes(c->json(c.getSource(),()->{enabled();var t=BankRuntime.service(c.getSource().getServer()).acknowledge(UuidArgument.getUuid(c,"id"));return Map.of("version",1,"id",t.id(),"phase",t.phase());}))))
                .then(literal("settle").then(argument("id",UuidArgument.uuid()).then(argument("player",UuidArgument.uuid()).then(argument("direction",StringArgumentType.word()).then(argument("amount",LongArgumentType.longArg(1,10000000)).then(argument("approved",BoolArgumentType.bool()).then(argument("reason",StringArgumentType.word()).then(argument("discord",StringArgumentType.word()).executes(c->json(c.getSource(),()->{
                    enabled();String discord=StringArgumentType.getString(c,"discord");
                    var service=BankRuntime.service(c.getSource().getServer());var before=service.get(UuidArgument.getUuid(c,"id"));
                    var t=service.settle(UuidArgument.getUuid(c,"id"),UuidArgument.getUuid(c,"player"),TransferJournal.Direction.valueOf(StringArgumentType.getString(c,"direction")),LongArgumentType.getLong(c,"amount"),BoolArgumentType.getBool(c,"approved"),StringArgumentType.getString(c,"reason"),discord.equals("none")?"":discord);
                    var player=c.getSource().getServer().getPlayerList().getPlayer(t.player());
                    if(before!=null&&before.pending()&&player!=null)player.sendSystemMessage(Component.translatable(t.reason().equals("ok")?"erez_social.transfer_complete":"erez_social.transfer_rejected",t.amount()));
                    return Map.of("version",1,"id",t.id(),"phase",t.phase());
                }))))))))))));
    }
    private interface JsonResult {Object get()throws Exception;}
    private static int json(CommandSourceStack s,JsonResult action){
        try{String result=FamilyStore.JSON.toJson(action.get());s.sendSuccess(()->Component.literal(result),false);return 1;}
        catch(Exception error){s.sendSuccess(()->Component.literal("{\"version\":1,\"error\":\"bridge_operation_failed\"}"),false);return 0;}
    }
    private static void enabled(){if(!Social.config.economyBridge())throw new IllegalStateException("bridge_offline");}
    private static void transfer(CommandSourceStack s,TransferJournal.Direction direction,long amount)throws Exception{
        enabled();var p=player(s);BankRuntime.service(p.server).request(p.getUUID(),direction,amount,System.currentTimeMillis());
        p.sendSystemMessage(Component.translatable("erez_social.transfer_pending",amount));
    }
    private static void invite(CommandSourceStack s,ServerPlayer target,FamilyRegistry.Role role)throws Exception{
        var invited=new FamilyRegistry.Invitation[1];modify(s,()->invited[0]=families(s).registry.invite(player(s).getUUID(),target.getUUID(),role,System.currentTimeMillis()));var i=invited[0];
        target.sendSystemMessage(Component.translatable("erez_social.invitation",player(s).getGameProfile().getName(),Component.translatable("erez_social.role."+role.name().toLowerCase(Locale.ROOT)))
            .append(Component.literal(" [").append(Component.translatable("erez_social.accept").withStyle(style->style.withColor(0x9dbfcb).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/family accept "+i.id())))).append("]")));
        s.sendSuccess(()->Component.translatable("erez_social.invited"),false);
    }
    private static void info(CommandSourceStack s)throws Exception{
        var p=player(s);var registry=families(s).registry;var f=registry.family(p.getUUID());
        if(f==null)p.sendSystemMessage(Component.translatable("erez_social.no_family"));
        else {
            p.sendSystemMessage(Component.literal("◆ "+f.name()).withStyle(style->style.withColor(0x9dbfcb)));
            for(var m:f.members().values()){
                var profile=p.server.getProfileCache().get(m.id());String name=profile.map(com.mojang.authlib.GameProfile::getName).orElse(m.id().toString());
                p.sendSystemMessage(Component.literal(name+" · ").append(Component.translatable("erez_social.role."+m.role().name().toLowerCase(Locale.ROOT))).append(m.id().equals(f.owner())?" ★":""));
            }
            p.sendSystemMessage(Component.translatable("erez_social.vehicle_share",f.members().get(p.getUUID()).shareVehicles()));
        }
        for(var i:registry.incoming(p.getUUID(),System.currentTimeMillis()))p.sendSystemMessage(Component.translatable("erez_social.pending_invitation",i.id().toString()));
        var relation=p.getData(CouplesAttachments.RELATIONSHIP.get());
        relation.partnerUuid().ifPresent(partner->p.sendSystemMessage(Component.translatable("erez_social.couple",p.server.getProfileCache().get(partner).map(com.mojang.authlib.GameProfile::getName).orElse(partner.toString()))));
    }
    private SocialCommands(){}
}
