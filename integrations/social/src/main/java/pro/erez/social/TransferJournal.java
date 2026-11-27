package pro.erez.social;

import java.util.*;

/** Immutable transfer decisions, persisted in the same NBT as the game bank balance. */
public final class TransferJournal {
    public enum Direction { TO_GAME, TO_DISCORD }
    public enum Phase { REQUESTED, RESERVED, APPLIED, REJECTED, ACKED }
    public record Transfer(UUID id,UUID player,Direction direction,long amount,Phase phase,long createdAt,String reason,String discordId) {
        public Transfer {
            Objects.requireNonNull(id);Objects.requireNonNull(player);Objects.requireNonNull(direction);Objects.requireNonNull(phase);
            if(amount<1||amount>10_000_000||createdAt<0||reason==null||reason.length()>80||discordId==null||(!discordId.isEmpty()&&!discordId.matches("[0-9]{17,22}")))throw new IllegalArgumentException("invalid_transfer");
            if(phase==Phase.REQUESTED&&direction!=Direction.TO_GAME||phase==Phase.RESERVED&&direction!=Direction.TO_DISCORD)throw new IllegalArgumentException("invalid_transfer");
            boolean pending=phase==Phase.REQUESTED||phase==Phase.RESERVED;
            if(pending&&(!reason.isEmpty()||!discordId.isEmpty()))throw new IllegalArgumentException("invalid_transfer");
            if(!pending&&(!Set.of("ok","not_linked","not_member","insufficient_funds","wallet_limit").contains(reason)
                ||phase==Phase.APPLIED&&!reason.equals("ok")||phase==Phase.REJECTED&&reason.equals("ok")
                ||reason.equals("ok")&&discordId.isEmpty()))throw new IllegalArgumentException("invalid_transfer");
        }
        public boolean pending(){return phase==Phase.REQUESTED||phase==Phase.RESERVED;}
        public boolean terminal(){return phase==Phase.APPLIED||phase==Phase.REJECTED||phase==Phase.ACKED;}
        public Transfer decision(boolean approved,String reason,String subject){return new Transfer(id,player,direction,amount,approved?Phase.APPLIED:Phase.REJECTED,createdAt,reason,subject);}
        public Transfer acknowledged(){if(!terminal())throw new IllegalArgumentException("not_settled");return new Transfer(id,player,direction,amount,Phase.ACKED,createdAt,reason,discordId);}
        public void requireIdentity(UUID player,Direction direction,long amount){if(!this.player.equals(player)||this.direction!=direction||this.amount!=amount)throw new IllegalArgumentException("transfer_mismatch");}
    }
    public static Map<UUID,Transfer> restore(List<Transfer> rows){
        var map=new LinkedHashMap<UUID,Transfer>();if(rows==null||rows.size()>50_000)throw new IllegalStateException("Invalid transfer journal");
        for(var t:rows)if(t==null||map.putIfAbsent(t.id,t)!=null)throw new IllegalStateException("Duplicate transfer id");
        return map;
    }
    private TransferJournal(){}
}
