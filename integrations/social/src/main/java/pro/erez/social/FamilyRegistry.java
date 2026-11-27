package pro.erez.social;

import java.util.*;

/** Server-thread household graph. Roles are voluntary game roles, not player ages. */
public final class FamilyRegistry {
    public enum Role { ADULT, CHILD }
    public record Member(UUID id, Role role, Set<UUID> parents, boolean shareVehicles) {
        public Member { Objects.requireNonNull(id); Objects.requireNonNull(role); parents=Set.copyOf(parents); }
    }
    public record Family(UUID id, UUID owner, String name, Map<UUID,Member> members, long createdAt) {
        public Family { Objects.requireNonNull(id); Objects.requireNonNull(owner); name=validName(name); members=Collections.unmodifiableMap(new LinkedHashMap<>(members)); }
    }
    public record Invitation(UUID id, UUID from, UUID to, UUID family, Role role, long expiresAt) {}
    public record Snapshot(List<Family> families, List<Invitation> invitations) {}
    public static final int MAX_MEMBERS=32, MAX_PENDING=16;
    public static final long INVITATION_MS=300_000;
    private final Map<UUID,Family> families=new LinkedHashMap<>();
    private final Map<UUID,UUID> membership=new HashMap<>();
    private final Map<UUID,Invitation> invitations=new LinkedHashMap<>();

    public static String validName(String value) {
        if(value==null)throw fail("name");
        String n=value.strip();
        if(n.codePointCount(0,n.length())<2||n.codePointCount(0,n.length())>24||!n.matches("[\\p{L}\\p{N} _'-]+"))throw fail("name");
        return n;
    }
    private static IllegalArgumentException fail(String code){return new IllegalArgumentException(code);}
    public Family family(UUID member){return families.get(membership.get(member));}
    public List<Family> all(){return List.copyOf(families.values());}
    public List<Invitation> incoming(UUID to,long now){expire(now);return invitations.values().stream().filter(i->i.to.equals(to)).toList();}
    public List<Invitation> outgoing(UUID from,long now){expire(now);return invitations.values().stream().filter(i->i.from.equals(from)).toList();}
    private Family requireFamily(UUID actor){var f=family(actor);if(f==null)throw fail("no_family");return f;}
    private Family requireAdult(UUID actor){var f=requireFamily(actor);if(f.members.get(actor).role!=Role.ADULT)throw fail("adult_required");return f;}
    private void put(Family f){families.put(f.id,f);for(UUID id:f.members.keySet())membership.put(id,f.id);}
    public Family create(UUID owner,String name,long now){
        if(family(owner)!=null)throw fail("already_member");
        var f=new Family(UUID.randomUUID(),owner,name,Map.of(owner,new Member(owner,Role.ADULT,Set.of(),false)),now);put(f);return f;
    }
    public void rename(UUID actor,String name){var f=requireFamily(actor);if(!f.owner.equals(actor))throw fail("owner_required");put(new Family(f.id,f.owner,name,f.members,f.createdAt));}
    public Invitation invite(UUID actor,UUID target,Role role,long now){
        expire(now);var f=requireAdult(actor);Objects.requireNonNull(target);Objects.requireNonNull(role);
        if(actor.equals(target)||family(target)!=null)throw fail("already_member");
        if(f.members.size()>=MAX_MEMBERS)throw fail("family_full");
        if(incoming(target,now).size()>=MAX_PENDING||outgoing(actor,now).size()>=MAX_PENDING)throw fail("pending_limit");
        if(invitations.values().stream().anyMatch(i->i.to.equals(target)&&i.family.equals(f.id)))throw fail("already_invited");
        var i=new Invitation(UUID.randomUUID(),actor,target,f.id,role,Math.addExact(now,INVITATION_MS));invitations.put(i.id,i);return i;
    }
    public Family accept(UUID target,UUID token,long now){
        expire(now);var i=invitations.get(token);if(i==null||!i.to.equals(target))throw fail("invitation_missing");
        var f=families.get(i.family);
        if(f==null||!f.members.containsKey(i.from)||f.members.get(i.from).role!=Role.ADULT)throw fail("invitation_missing");
        if(family(target)!=null)throw fail("already_member");if(f.members.size()>=MAX_MEMBERS)throw fail("family_full");
        var members=new LinkedHashMap<>(f.members);members.put(target,new Member(target,i.role,i.role==Role.CHILD?Set.of(i.from):Set.of(),false));
        var updated=new Family(f.id,f.owner,f.name,members,f.createdAt);put(updated);
        invitations.values().removeIf(p->p.to.equals(target));return updated;
    }
    public void reject(UUID actor,UUID token){var i=invitations.get(token);if(i==null||(!i.to.equals(actor)&&!i.from.equals(actor)))throw fail("invitation_missing");invitations.remove(token);}
    public void shareVehicles(UUID actor,boolean enabled){var f=requireFamily(actor);var members=new LinkedHashMap<>(f.members);var m=members.get(actor);members.put(actor,new Member(actor,m.role,m.parents,enabled));put(new Family(f.id,f.owner,f.name,members,f.createdAt));}
    public boolean vehicleAllowed(UUID owner,UUID visitor){var f=family(owner);return f!=null&&f.members.get(owner).shareVehicles&&f.members.containsKey(visitor);}
    public void transferOwner(UUID actor,UUID target){var f=requireFamily(actor);if(!f.owner.equals(actor))throw fail("owner_required");var next=f.members.get(target);if(next==null||next.role!=Role.ADULT)throw fail("adult_required");put(new Family(f.id,target,f.name,f.members,f.createdAt));}
    public void leave(UUID actor){
        var f=requireFamily(actor);if(f.owner.equals(actor)&&f.members.size()>1)throw fail("transfer_owner_first");
        membership.remove(actor);
        if(f.members.size()==1)families.remove(f.id);
        else {var members=new LinkedHashMap<UUID,Member>();for(var m:f.members.values())if(!m.id.equals(actor)){var parents=new HashSet<>(m.parents);parents.remove(actor);members.put(m.id,new Member(m.id,m.role,parents,m.shareVehicles));}put(new Family(f.id,f.owner,f.name,members,f.createdAt));}
        invitations.values().removeIf(i->i.from.equals(actor)||i.to.equals(actor)||!families.containsKey(i.family));
    }
    public boolean expire(long now){return invitations.values().removeIf(i->i.expiresAt<=now);}
    public Snapshot snapshot(long now){expire(now);return new Snapshot(all(),List.copyOf(invitations.values()));}
    public static FamilyRegistry restore(Snapshot s,long now){
        var r=new FamilyRegistry();if(s==null)throw fail("invalid_save");
        for(var f:s.families){
            if(f.members.isEmpty()||f.members.size()>MAX_MEMBERS||!f.members.containsKey(f.owner)||f.members.get(f.owner).role!=Role.ADULT||r.families.containsKey(f.id))throw fail("invalid_save");
            for(var e:f.members.entrySet()){
                var m=e.getValue();if(!e.getKey().equals(m.id)||r.membership.containsKey(m.id)||m.parents.size()>2||m.parents.contains(m.id))throw fail("invalid_save");
                if(m.role==Role.ADULT&&!m.parents.isEmpty())throw fail("invalid_save");
                for(UUID parent:m.parents)if(!f.members.containsKey(parent)||f.members.get(parent).role!=Role.ADULT)throw fail("invalid_save");
            }
            r.put(f);
        }
        for(var i:s.invitations){
            if(i.id==null||i.from==null||i.to==null||i.family==null||i.role==null||i.from.equals(i.to)||r.invitations.containsKey(i.id))throw fail("invalid_save");
            var f=r.families.get(i.family);
            if(i.expiresAt>now&&f!=null&&f.members.containsKey(i.from)&&f.members.get(i.from).role==Role.ADULT&&r.family(i.to)==null){
                if(r.incoming(i.to,now).size()>=MAX_PENDING||r.outgoing(i.from,now).size()>=MAX_PENDING)throw fail("invalid_save");
                r.invitations.put(i.id,i);
            }
        }
        return r;
    }
}
