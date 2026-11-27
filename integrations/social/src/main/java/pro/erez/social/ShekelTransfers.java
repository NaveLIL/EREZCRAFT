package pro.erez.social;

import java.util.*;
import java.util.function.Supplier;
import pro.erez.social.TransferJournal.*;

/** Called serially by the server. Both the account and journal share one durable commit. */
public final class ShekelTransfers {
    public interface Bank {
        long balance(UUID player);
        void change(UUID player,long delta);
        void persist();
    }
    private final Map<UUID,Transfer> book;
    private final Bank bank;
    private final Supplier<UUID> ids;
    public ShekelTransfers(Map<UUID,Transfer> book,Bank bank){this(book,bank,UUID::randomUUID);}
    public ShekelTransfers(Map<UUID,Transfer> book,Bank bank,Supplier<UUID> ids){this.book=book;this.bank=bank;this.ids=ids;}
    public Transfer request(UUID player,Direction direction,long amount,long now){
        if(amount<1||amount>10_000_000||now<0)throw new IllegalArgumentException("invalid_amount");
        if(book.size()>=50_000)throw new IllegalStateException("transfer_capacity");
        var own=book.values().stream().filter(t->t.player().equals(player)).toList();
        if(own.stream().filter(Transfer::pending).count()>=2)throw new IllegalStateException("transfer_pending");
        if(own.stream().anyMatch(t->now-t.createdAt()<2000))throw new IllegalStateException("transfer_cooldown");
        if(direction==Direction.TO_DISCORD&&bank.balance(player)<amount)throw new IllegalStateException("insufficient_funds");
        UUID id=ids.get();if(book.containsKey(id))throw new IllegalStateException("duplicate_id");
        var t=new Transfer(id,player,direction,amount,direction==Direction.TO_DISCORD?Phase.RESERVED:Phase.REQUESTED,now,"","");
        long delta=direction==Direction.TO_DISCORD?-amount:0;
        mutate(t,null,delta);return t;
    }
    public Transfer settle(UUID id,UUID player,Direction direction,long amount,boolean approved,String reason,String discordId){
        var previous=require(id);previous.requireIdentity(player,direction,amount);
        var next=previous.decision(approved,reason,discordId); // validates before touching a balance
        if(previous.terminal()){
            if(!previous.reason().equals(next.reason())||!previous.discordId().equals(next.discordId()))throw new IllegalStateException("decision_mismatch");
            return previous;
        }
        long delta=approved&&direction==Direction.TO_GAME?amount:!approved&&direction==Direction.TO_DISCORD?amount:0;
        mutate(next,previous,delta);return next;
    }
    public Transfer acknowledge(UUID id){
        var previous=require(id);if(previous.phase()==Phase.ACKED)return previous;
        var next=previous.acknowledged();mutate(next,previous,0);return next;
    }
    public List<Transfer> pending(int limit){
        return book.values().stream().filter(t->t.phase()!=Phase.ACKED).limit(Math.clamp(limit,1,20)).toList();
    }
    public Transfer get(UUID id){return book.get(id);}
    public List<Transfer> history(UUID player,int limit){
        return book.values().stream().filter(t->t.player().equals(player)).sorted(Comparator.comparingLong(Transfer::createdAt).reversed()).limit(Math.clamp(limit,1,10)).toList();
    }
    private Transfer require(UUID id){var t=book.get(id);if(t==null)throw new IllegalArgumentException("unknown_transfer");return t;}
    private void mutate(Transfer next,Transfer old,long delta){
        if(delta!=0)bank.change(next.player(),delta);
        book.put(next.id(),next);
        try{bank.persist();}catch(RuntimeException error){
            if(old==null)book.remove(next.id());else book.put(old.id(),old);
            if(delta!=0)bank.change(next.player(),-delta);
            throw error;
        }
    }
}
