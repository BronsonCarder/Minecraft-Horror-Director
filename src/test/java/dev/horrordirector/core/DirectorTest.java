package dev.horrordirector.core;

import java.nio.file.*;
import java.util.*;
import static dev.horrordirector.core.Schedule.*;

public final class DirectorTest {
    private static int checks;
    private static final String FRIEND = "distantfriends:friend";
    private static final String PATH = "events/sightings/";
    private static final UUID A = new UUID(0,1), B = new UUID(0,2);
    private static final Set<String> TAGS = Set.of("spread","herobrine","herobrineEntity","creeping");

    private static void check(boolean result, String what) {
        ++checks;
        if (!result) throw new AssertionError(what);
    }
    private static Profile config(String text) { return Profile.parse(text.lines().toList()); }
    private static void invalid(String text) {
        try { config(text); throw new AssertionError("Accepted " + text); }
        catch (IllegalArgumentException expected) { ++checks; }
    }
    private static void lifecycle() {
        var a = new Rule("a", Set.of("shared"), 10, true, "");
        var b = new Rule("b", Set.of("shared", "second"), 5, true, "");
        var c = new Rule("c", Set.of("second"), 0, true, "");
        var d = new Rule("d", Set.of(), 0, false, "");
        var rules = List.of(a,b,c,d);
        var s = new Schedule(Mode.ENFORCE, rules, State.EMPTY);
        check(s.request("none", 0).reason()==Reason.UNMANAGED, "unconfigured");
        check(s.request("d", 0).reason()==Reason.DISABLED, "hard veto");
        var first = s.request("a", 0);
        check(first.allow() && first.ticket()!=0, "reservation");
        check(s.request("b", 0).reason()==Reason.RESERVED, "same tick");
        check(s.state().equals(State.EMPTY), "never persist an attempt");
        check(s.resolve("a", first.ticket(), null), "failed native attempt");
        var next = s.request("a", 0);
        check(next.allow(), "failed native attempt has no cost");
        check(!s.resolve("a", first.ticket(), A), "stale callback");
        check(s.resolve("a", next.ticket(), A), "start");
        check(!s.resolve("a", next.ticket(), A), "duplicate callback");
        check(s.request("a", 0).reason()==Reason.ACTIVE, "self exclusion");
        check(s.request("b", 0).blocker().equals("a"), "conflict attribution");
        var parallel = s.request("c", 0);
        check(parallel.allow() && s.resolve("c", parallel.ticket(), B), "coexistence");
        check(s.state().active().size()==2, "two survivors");
        var saved = s.state();
        s = new Schedule(Mode.ENFORCE,rules,saved);
        s.reconcile(90, B::equals);
        check(s.request("b", 90).reason()==Reason.ACTIVE, "second group active");
        s.reconcile(91, id -> false);
        check(s.request("b", 99).reason()==Reason.COOLDOWN, "inherited wait in a shared group");
        s = new Schedule(Mode.ENFORCE,rules,s.state());
        check(!s.request("b", 99).allow(), "restart during cooldown");
        check(s.request("b", 100).allow(), "exact boundary");
        check(saved.active().size()==2 && saved.recovery().isEmpty(), "detached state");
        var off = new Schedule(Mode.OFF, rules,saved);
        check(off.request("d", 0).allow() && off.counts().isEmpty(), "off has no decisions");
        var separate = new Schedule(Mode.ENFORCE,rules,State.EMPTY);
        check(separate.request("b",1).allow(), "world isolation");
    }

    private static void integrations() throws Exception {
        String raw = Files.readString(Path.of("examples/survival-horror.conf"));
        var audit = new EncounterEngine(config(raw), State.EMPTY);
        check(audit.natural(FRIEND, A, 10), "audit natural");
        check(audit.function("watching", PATH+"stalking",10), "audit never blocks");
        check(audit.counts().get("fog.RESERVED")==1, "would deny");
        var survival = config(raw.replace("mode=audit","mode=enforce"));
        var e = new EncounterEngine(survival, State.EMPTY);
        check(e.natural(FRIEND,A,1), "ordinary attempt");
        check(!e.function("watching", PATH+"creeping",1), "cross-mod exclusion");
        e.endTick(1, id -> false);
        check(e.function("watching", PATH+"creeping",2), "no cost on failed natural spawn");
        e.armorStandLoaded(A, Set.of("herobrine","spread","creeping"));
        e.armorStandLoaded(B, Set.of("herobrine","spread","creeping","herobrineEntity","nightmare"));
        e.endTick(2, id -> true);
        check(e.state().active().isEmpty(), "unrelated stands");
        check(e.function("watching", PATH+"creeping",3), "second attempt");
        e.armorStandLoaded(A, TAGS);
        e.endTick(3, id -> false);
        check(e.counts().get("fog.FAILED")==2 && e.state().recovery().isEmpty(),"same-tick removal");
        check(e.function("watching", PATH+"creeping",4), "successful sighting");
        e.armorStandLoaded(A, TAGS);
        e.endTick(4, A::equals);
        check(!e.natural(FRIEND,B,5), "active sighting");
        check(e.natural("minecraft:zombie",B,5), "vanilla passthrough");
        check(e.function("other", PATH+"creeping",5), "namespace passthrough");
        for (String path : List.of("main/tick", "main/20tick", "main/reload", "events/general/slept",
                "events/general/kill/kill", PATH+"setup/models", PATH+"spotted", PATH+"test"))
            check(e.function("watching",path,5), "leave " + path);
        var reloaded = new EncounterEngine(survival,e.state());
        reloaded.endTick(5, id -> false);
        check(!reloaded.natural(FRIEND,B,6), "wait for chunks");
        reloaded.endTick(6, A::equals);
        reloaded.endTick(7, id -> false);
        check(!reloaded.natural(FRIEND,B,2406), "post-sighting cooldown");
        check(reloaded.natural(FRIEND,B,2407), "cooldown elapsed");
        reloaded.endTick(2407, B::equals);
        for (String kind : List.of("nightmare","stalking","creeping","lurking"))
            check(!reloaded.function("watching", PATH+kind,2408), "block only start " + kind);
        var lost = new EncounterEngine(survival, reloaded.state());
        for (int t=0;t<100;t++) lost.endTick(2409+t,id -> false);
        check(lost.state().active().isEmpty() && lost.state().recovery().get("friend")==3708, "bounded grace");
        var story = config(Files.readString(Path.of("examples/ancient-builders.conf")).replace("mode=audit","mode=enforce"));
        e = new EncounterEngine(story, State.EMPTY);
        check(!e.function("watching",PATH+"lurking",0), "flag starts closed");
        check(!e.gate("typo",true), "unknown flag");
        check(e.gate("guide_ready",true), "explicit open");
        e = new EncounterEngine(story, e.state());
        check(e.function("watching",PATH+"lurking",1), "gate saved");
        e.armorStandLoaded(A, Set.of("spread","herobrine","herobrineEntity","lurking"));
        e.endTick(1,A::equals);
        check(e.gate("guide_ready",false) && e.state().active().containsKey("fog"), "drain");
        check(!e.function("watching",PATH+"stalking",2) && e.counts().get("fog.GATE_CLOSED")==1,"veto precedence");
        var without = new EncounterEngine(config("mode=enforce"), State.EMPTY);
        check(without.function("watching",PATH+"nightmare",1) && without.natural(FRIEND,A,1)
              && without.counts().isEmpty(), "nothing implicitly enabled");
    }

    private static void randomized() {
        var r = new Random(271828);
        var rules = new ArrayList<Rule>();
        for (int i=0;i<12;i++) rules.add(new Rule("m"+i,Set.of("g"+(i%3)),i,true,""));
        var s = new Schedule(Mode.ENFORCE,rules,State.EMPTY);
        var busy = new HashMap<Integer,UUID>();
        var until = new long[3];
        var delays = new int[3];
        for (int now=0;now<5000;now++) {
            for (int g=0;g<3;g++) if (r.nextInt(4)==0 && busy.remove(g)!=null) until[g]=now+delays[g];
            s.reconcile(now,busy::containsValue);
            for (int n=0;n<4;n++) {
                int i=r.nextInt(rules.size()), g=i%3;
                var decision=s.request("m"+i,now);
                check(decision.allow()==(!busy.containsKey(g) && now>=until[g]),"model tick " + now);
                if (decision.allow()) {
                    UUID id=r.nextBoolean() ? null : new UUID(now,n);
                    s.resolve("m"+i,decision.ticket(),id);
                    if (id!=null) { busy.put(g,id); delays[g]=i; }
                }
            }
            if (now%37==0) s=new Schedule(Mode.ENFORCE,rules,s.state());
        }
    }

    public static void main(String[] args) throws Exception {
        check(config("").mode()==Mode.OFF, "no default management");
        for (String bad : List.of("mode=on","mode=off\nmode=audit","x.enabeld=true","x.source=natural:bad",
                "x.source=fog.sightings\nx.enabled=yes","x.source=fog.sightings\nx.cooldownTicks=-3",
                "x.source=fog.sightings\ny.source=fog.sightings","x.source=fog.sightings\nx.groups=a,,b",
                "x.source=fog.sightings\nx.gate=", "x.source=fog.sightings\nx.source=fog.sightings"))
            invalid(bad);
        lifecycle();
        integrations();
        randomized();
        System.out.println("Passed " + checks + " scheduler checks.");
    }
}
