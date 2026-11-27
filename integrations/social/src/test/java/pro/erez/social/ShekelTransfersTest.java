package pro.erez.social;

import java.util.*;
import pro.erez.social.TransferJournal.*;

public final class ShekelTransfersTest {
    static int checks;
    static final UUID PLAYER=UUID.fromString("12345678-1234-4234-9234-1234567890ab");
    static final String DISCORD="123456789012345678";
    static class Fixture implements ShekelTransfers.Bank {
        long balance=100,diskBalance=100;boolean fail;int writes;
        Map<UUID,Transfer> book=new LinkedHashMap<>(),disk=new LinkedHashMap<>();
        ShekelTransfers transfers=new ShekelTransfers(book,this);
        public long balance(UUID p){return balance;}
        public void change(UUID p,long delta){if(balance+delta<0)throw new IllegalStateException("overdraft");balance+=delta;}
        public void persist(){writes++;if(fail)throw new IllegalStateException("disk");diskBalance=balance;disk=new LinkedHashMap<>(book);}
        void crash(){balance=diskBalance;book=TransferJournal.restore(new ArrayList<>(disk.values()));transfers=new ShekelTransfers(book,this);}
        Transfer request(Direction d,long a,long at){return transfers.request(PLAYER,d,a,at);}
        Transfer settle(Transfer t,boolean yes,String reason){return transfers.settle(t.id(),t.player(),t.direction(),t.amount(),yes,reason,DISCORD);}
    }
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void reject(Runnable action){checks++;try{action.run();throw new AssertionError("accepted "+checks);}catch(IllegalArgumentException|IllegalStateException expected){}}
    public static void main(String[] args){
        for(Direction direction:Direction.values())for(boolean approved:List.of(true,false)){
            var f=new Fixture();var t=f.request(direction,30,10000);
            check(f.balance==(direction==Direction.TO_DISCORD?70:100));f.crash();
            check(f.book.get(t.id()).pending());
            var result=f.settle(t,approved,approved?"ok":"not_member");
            long expected=approved?(direction==Direction.TO_GAME?130:70):100;
            check(f.balance==expected);f.crash();
            check(f.settle(t,approved,approved?"ok":"not_member").equals(result));check(f.balance==expected);
            reject(()->f.settle(t,!approved,approved?"not_member":"ok"));
            f.transfers.acknowledge(t.id());f.crash();check(f.book.get(t.id()).phase()==Phase.ACKED);
            f.settle(t,approved,approved?"ok":"not_member");check(f.balance==expected);
            f.transfers.acknowledge(t.id());check(f.balance==expected);
        }
        for(Direction direction:Direction.values()){
            var f=new Fixture();f.fail=true;reject(()->f.request(direction,30,10000));
            check(f.book.isEmpty()&&f.balance==100);f.crash();check(f.book.isEmpty()&&f.balance==100);
            f.fail=false;var t=f.request(direction,30,20000);long reserved=f.balance;
            f.fail=true;reject(()->f.settle(t,true,"ok"));check(f.book.get(t.id()).pending()&&f.balance==reserved);
            f.crash();check(f.book.get(t.id()).pending()&&f.balance==reserved);
            f.fail=false;f.settle(t,true,"ok");long paid=f.balance;
            f.fail=true;reject(()->f.transfers.acknowledge(t.id()));check(f.book.get(t.id()).phase()==Phase.APPLIED&&f.balance==paid);
            f.crash();check(f.book.get(t.id()).phase()==Phase.APPLIED&&f.balance==paid);
        }
        var f=new Fixture();reject(()->f.request(Direction.TO_DISCORD,101,10000));
        reject(()->f.request(Direction.TO_GAME,0,10000));reject(()->f.request(Direction.TO_GAME,10000001,10000));
        var a=f.request(Direction.TO_GAME,10,10000);reject(()->f.request(Direction.TO_GAME,10,10001));
        f.request(Direction.TO_GAME,10,12000);reject(()->f.request(Direction.TO_GAME,10,14000));
        reject(()->f.transfers.acknowledge(a.id()));
        reject(()->f.transfers.settle(UUID.randomUUID(),PLAYER,Direction.TO_GAME,10,true,"ok",DISCORD));
        reject(()->f.transfers.settle(a.id(),UUID.randomUUID(),Direction.TO_GAME,10,true,"ok",DISCORD));
        reject(()->f.transfers.settle(a.id(),PLAYER,Direction.TO_GAME,11,true,"ok",DISCORD));
        reject(()->f.transfers.settle(a.id(),PLAYER,Direction.TO_DISCORD,10,true,"ok",DISCORD));
        reject(()->f.transfers.settle(a.id(),PLAYER,Direction.TO_GAME,10,true,"ok",""));
        reject(()->new Transfer(a.id(),PLAYER,Direction.TO_GAME,10,Phase.APPLIED,10000,"not_member",DISCORD));
        reject(()->new Transfer(a.id(),PLAYER,Direction.TO_GAME,10,Phase.REQUESTED,10000,"ok",DISCORD));
        reject(()->TransferJournal.restore(List.of(a,a)));
        check(f.balance==100);
        System.out.println("{\"passed\":true,\"checks\":"+checks+",\"scope\":\"transfer state machine, atomic failure rollback and cold replay\"}");
    }
}
