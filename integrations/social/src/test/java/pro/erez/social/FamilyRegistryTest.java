package pro.erez.social;

import com.google.gson.Gson;
import java.util.*;
import static pro.erez.social.FamilyRegistry.*;

/** Behavioral checks for consent, stale invitations, persistence and grants. */
public final class FamilyRegistryTest {
    static int checks;
    static void need(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void denied(String code,Runnable f){checks++;try{f.run();throw new AssertionError("Expected "+code);}catch(IllegalArgumentException e){if(!code.equals(e.getMessage()))throw new AssertionError(e);}}
    public static void main(String[] args){
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),d=UUID.randomUUID();long now=1_800_000_000_000L;
        var r=new FamilyRegistry();var f=r.create(a,"Семья Эрез",now);
        need(r.family(a).id().equals(f.id()));need(r.family(a).members().get(a).role()==Role.ADULT);
        need(!r.vehicleAllowed(a,b));denied("already_member",()->r.create(a,"Другая",now));
        denied("name",()->r.rename(a,"§4admin"));need(r.family(a).name().equals("Семья Эрез"));
        var invite=r.invite(a,b,Role.ADULT,now);need(r.family(b)==null);
        denied("invitation_missing",()->r.accept(c,invite.id(),now+1));
        denied("already_invited",()->r.invite(a,b,Role.CHILD,now+2));
        r.accept(b,invite.id(),now+3);need(r.family(b).id().equals(f.id()));
        denied("invitation_missing",()->r.accept(b,invite.id(),now+4));
        need(!r.vehicleAllowed(a,b));r.shareVehicles(a,true);need(r.vehicleAllowed(a,b));need(!r.vehicleAllowed(b,a));
        r.shareVehicles(a,false);need(!r.vehicleAllowed(a,b));
        var child=r.invite(b,c,Role.CHILD,now+5);r.accept(c,child.id(),now+6);
        need(r.family(c).members().get(c).parents().equals(Set.of(b)));
        denied("adult_required",()->r.invite(c,d,Role.CHILD,now+7));
        denied("owner_required",()->r.rename(b,"Другая"));
        denied("transfer_owner_first",()->r.leave(a));
        var stale=r.invite(b,d,Role.ADULT,now+8);r.leave(b);
        need(r.family(b)==null);need(r.family(c).members().get(c).parents().isEmpty());
        denied("invitation_missing",()->r.accept(d,stale.id(),now+9));
        var exp=r.invite(a,d,Role.ADULT,now+10);
        denied("invitation_missing",()->r.accept(d,exp.id(),now+10+INVITATION_MS));
        var inv=r.invite(a,b,Role.ADULT,now+20);r.accept(b,inv.id(),now+21);r.shareVehicles(a,true);
        var gson=new Gson();String encoded=gson.toJson(r.snapshot(now+22));
        var restored=restore(gson.fromJson(encoded,Snapshot.class),now+23);
        need(restored.family(c).id().equals(f.id()));need(restored.vehicleAllowed(a,c));
        restored.leave(c);need(!restored.vehicleAllowed(a,c));
        restored.transferOwner(a,b);need(restored.family(b).owner().equals(b));restored.leave(a);need(!restored.vehicleAllowed(a,b));
        restored.leave(b);need(restored.all().isEmpty());
        var duplicate=new Snapshot(List.of(r.family(a),r.family(a)),List.of());denied("invalid_save",()->restore(duplicate,now+24));
        var capped=new FamilyRegistry();capped.create(a,"Дом",now);
        for(int i=0;i<MAX_PENDING;i++)capped.invite(a,UUID.randomUUID(),Role.ADULT,now);
        denied("pending_limit",()->capped.invite(a,d,Role.ADULT,now));
        need(capped.expire(now+INVITATION_MS));need(capped.outgoing(a,now+INVITATION_MS).isEmpty());
        var full=new FamilyRegistry();full.create(a,"Большой дом",now);
        for(int i=1;i<MAX_MEMBERS;i++){UUID id=UUID.randomUUID();var q=full.invite(a,id,Role.ADULT,now);full.accept(id,q.id(),now);}
        denied("family_full",()->full.invite(a,d,Role.ADULT,now));
        System.out.println("{\"passed\":true,\"family_behavior_checks\":"+checks+"}");
    }
}
