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
        var story = config("mode=enforce\nfog.source=fog.sightings\nfog.gate=guide_ready");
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

    private static void story() throws Exception {
        String text = Files.readString(Path.of("examples/ancient-builders.conf"));
        var profile = config(text.replace("mode=audit","mode=enforce"));
        String path = PATH + "stalking";
        var e = new EncounterEngine(profile, new State(Map.of(), Map.of(), Set.of("guide_ready")));
        check(e.usesGuide() && !e.function("watching",path,1), "old manual flag cannot bypass threshold");
        check(e.guideSent(A) && e.guideSent(A) && e.guideSent(B), "record three sends");
        check(!e.function("watching",path,2) && e.counts().get("fog.GUIDE_PENDING")==2, "never pool recipients");
        check(e.natural(FRIEND,B,2), "friend remains eligible");
        e.endTick(2,id -> false);
        var before = e.state();
        e = new EncounterEngine(profile, before);
        check(!e.function("watching",path,3), "two after restart");
        check(e.guideSent(A) && e.function("watching",path,3), "third permits immediately");
        check(before.guideCounts().get(A)==2 && e.state().guideCounts().get(A)==3, "immutable snapshot");
        e.armorStandLoaded(B,Set.of("spread","herobrine","herobrineEntity","stalking"));
        e.endTick(3,B::equals);
        check(e.setGuideCount(A,0) && e.state().active().containsKey("fog"), "reseeding leaves encounter running");
        check(!e.function("watching",path,4) && e.counts().get("fog.GUIDE_PENDING")==2, "relock");
        check(e.setGuideCount(A,3) && !e.function("watching",path,5) &&
                e.counts().get("fog.ACTIVE")==1, "threshold cannot override conflicts");
        check(!e.setGuideCount(A,-1), "reject negative seed");
        check(e.setGuideCount(A,Integer.MAX_VALUE) && !e.guideSent(A) &&
                e.state().guideCounts().get(A)==Integer.MAX_VALUE, "no overflow");
        var audit = new EncounterEngine(config(text),e.state());
        check(audit.state().equals(State.EMPTY) && audit.function("watching",path,1)
                && audit.counts().get("fog.GUIDE_PENDING")==1, "audit preview starts clean");
        check(audit.setGuideCount(A,3) && audit.function("watching",path,2)
                && audit.counts().get("fog.PERMITTED")==1, "audit preview unlock");
        var solo = new EncounterEngine(config(Files.readString(Path.of("examples/survival-horror.conf"))
                .replace("mode=audit","mode=enforce")),before);
        check(!solo.usesGuide() && !solo.guideSent(A) && !solo.setGuideCount(A,7)
                && solo.state().guideCounts().equals(before.guideCounts()), "no unrelated tracking or erasure");
        check(solo.function("watching",path,0), "independent example");
        var both = new EncounterEngine(config("mode=enforce\nf.source=fog.sightings\nf.guideMessages=2\nf.gate=other"),before);
        check(!both.function("watching",path,0) && both.gate("other",true)
                && both.function("watching",path,0), "manual and automatic conditions compose");
        var fresh = new EncounterEngine(profile,State.EMPTY);
        check(!fresh.function("watching",path,1) && fresh.status(1).contains("fog=3"), "world isolation and status");
        check(fresh.setGuideCount(B,3) && new EncounterEngine(profile,fresh.state()).function("watching",path,1),
                "seeded existing save");
        var higher = config(text.replace("mode=audit","mode=enforce").replace("guideMessages=3","guideMessages=4"));
        check(!new EncounterEngine(higher,fresh.state()).function("watching",path,1), "raised threshold on reload");
        invalid("f.source=fog.sightings\nf.guideMessages=-1");
        invalid("f.source=fog.sightings\nf.guideMessages=three");
        invalid("f.source=fog.sightings\nf.guideMessages=1\nf.guideMessages=2");
    }

    private static void optional() throws Exception {
        var extra = Files.readString(Path.of("examples/optional-rules.conf"));
        check(config(extra).mode()==Mode.OFF, "snippets alone are inert");
        for (String name : List.of("ancient-builders","survival-horror")) {
            var raw = Files.readString(Path.of("examples/"+name+".conf")) + "\n" + extra;
            var enforce = config(raw.replace("mode=audit","mode=enforce"));
            var e = new EncounterEngine(enforce,State.EMPTY);
            check(e.whiteConversion(A,1) && !e.natural(FRIEND,B,1), "conversion reserves visitor");
            e.whiteLoaded(B);
            e.endTick(1,id -> true);
            check(e.state().active().isEmpty() && e.counts().get("white.FAILED")==1, "original survives failed conversion");
            check(e.whiteConversion(B,2), "retry without cooldown");
            e.whiteLoaded(B);
            e.endTick(2,id -> false);
            check(e.state().active().isEmpty(), "replacement gone before tick end");
            check(e.whiteConversion(B,3), "new conversion");
            e.whiteLoaded(B);
            e.endTick(3,B::equals);
            check(e.state().active().get("white").equals(B) && !e.natural(FRIEND,A,4), "confirmed white");
            e.endTick(4,id -> false);
            check(!e.whiteConversion(A,1203) && e.natural(FRIEND,A,1204), "recovery deadline");
            check(!e.whiteConversion(B,1204), "blocked before replacing original");
            for (String mob : List.of("creeper","enderman","skeleton","zombie"))
                check(!e.natural("mutantmonsters:mutant_"+mob,B,1204), "configured " + mob);
            check(e.natural("mutantmonsters:mutant_snow_golem",B,1204), "other types unaffected");
            var audit = new EncounterEngine(config(raw),State.EMPTY);
            check(audit.natural(FRIEND,B,0) && audit.whiteConversion(A,0)
                    && audit.counts().get("white.RESERVED")==1, "audit lets conversion proceed");
        }
    }

    private static void effects() throws Exception {
        String text = Files.readString(Path.of("examples/ancient-builders.conf"));
        var story = config(text.replace("mode=audit","mode=enforce"));
        var e = new EncounterEngine(story, State.EMPTY);
        var effects = List.of(EncounterEngine.SHRINE, "events/ghost_miner/start_mining",
                "events/sounds/footsteps", "events/door_open/create_door_ghost", "events/relighting_shrine/relight",
                "events/burning_base/burn", "events/chilled_candles/douse", "events/crimson_curse/curse",
                "events/dreadful_donation/donate", "events/torch_break/break");
        var audit = new EncounterEngine(config(text), State.EMPTY);
        var old = new EncounterEngine(config("mode=enforce\nf.source=fog.sightings\nf.enabled=false"), State.EMPTY);
        for (String p : effects) {
            check(!e.function("watching",p,1,true), "held " + p);
            check(audit.function("watching",p,1,true), "audit " + p);
            check(old.function("watching",p,1,true), "backward compatibility " + p);
            check(e.function("elsewhere",p,1,true), "namespace " + p);
        }
        check(audit.counts().equals(e.counts()) && e.counts().size()==10, "separate reasons for ten effects");
        check(e.function("watching","events/ghost_miner/start_mining",2,false), "server-scheduled miner continuation");
        for (String p : List.of("main/tick","main/20tick","events/general/slept","events/start_events",
                "events/ghost_miner/continue_as_ghost_miner","events/ghost_miner/place_blocks",
                "events/block_detection/technical/placed_fire/complete_check","events/block_detection/placed_fire",
                "events/sounds/footsteps/wood/step2","events/chilled_candles/try_douse","events/burning_base/try_burn",
                "events/crimson_curse/try_curse","events/torch_break/try_break","events/dreadful_donation/try_donate"))
            check(e.function("watching",p,2,true), "keep maintenance and rolls " + p);
        check(EncounterEngine.isShrineTrace(Set.of("fireTrace","onShrine","found"),36), "in reach");
        check(!EncounterEngine.isShrineTrace(Set.of("fireTrace","onShrine"),36.01), "outside reach");
        for (var tags : List.of(Set.of("fireTrace"), Set.of("onShrine"), Set.of("fireTrace","onShrine","logged")))
            check(!EncounterEngine.isShrineTrace(tags,0), "unrelated or already logged trace");
        var shrine = Set.of("spread","herobrine","herobrineEntity","shrine","model");
        audit.armorStandLoaded(B,shrine);
        audit.endTick(2,id -> true);
        check(audit.state().active().isEmpty(), "audit-denied direct shrine stays outside simulation");
        check(e.setGuideCount(A,3), "unlocked effects");
        for (String p : effects) check(e.function("watching",p,3,true), "eligible " + p);
        e.endTick(3,id -> true);
        check(e.state().active().isEmpty() && e.state().recovery().isEmpty(), "no charge for ambient checks");
        e.armorStandLoaded(B,shrine);
        e.endTick(4,id -> true);
        check(e.state().active().isEmpty(), "late unrelated shrine");
        check(e.function("watching",EncounterEngine.SHRINE,5,true), "direct shrine eligible");
        e.armorStandLoaded(A,shrine);
        e.endTick(5,A::equals);
        check(e.state().active().get("fog").equals(A) && !e.natural(FRIEND,B,6), "direct shrine tracked");
        e.endTick(6,id -> false);
        check(!e.function("watching","events/torch_break/break",7,true), "effect respects cooldown");
        check(e.function("watching",EncounterEngine.SHRINE,6006,true)
                && e.function("watching",PATH+"creeping",6006,true), "nested creeping");
        e.armorStandLoaded(A,TAGS);
        e.armorStandLoaded(B,shrine);
        e.endTick(6006,B::equals);
        check(e.state().active().get("fog").equals(B) && e.counts().get("fog.STARTED")==2,
                "shrine replaces nested creeping exactly once");
        invalid("f.source=fog.sightings\nf.includeEffects=yes");
        invalid("w.source=whiteenderman.conversion\nw.includeEffects=true");
    }

    private static void nativeEvents() throws Exception {
        String rules = Files.readString(Path.of("examples/optional-rules.conf"));
        String text = Files.readString(Path.of("examples/survival-horror.conf"))
                .replace("mode=audit","mode=enforce") + "\n" + rules;
        var profile = config(text);
        var e = new EncounterEngine(profile,State.EMPTY);
        var n = e.events();
        String fog = PATH+"stalking";
        check(allowStorm(n,1), "dry to storm eligible");
        n.storm(true,1);
        n.storm(true,2);
        check(!n.hollowReady(A,2) && !n.echoReady(B,2) && !e.function("watching",fog,2), "active storm");
        check(e.counts().get("storm.STARTED")==1 && e.state().observed().equals(Set.of("storm")), "one weather lifecycle");
        e = new EncounterEngine(profile,e.state());
        n = e.events();
        check(!e.natural(FRIEND,A,3), "saved weather protects startup");
        n.storm(true,3);
        e.endTick(3,id -> false);
        check(!n.echoReady(A,4) && e.state().recovery().isEmpty(), "active weather survives reload");
        n.storm(false,5);
        n.storm(false,6);
        check(e.state().recovery().get("storm")==605 && e.counts().get("storm.FINISHED")==1, "single storm recovery");
        check(!allowStorm(n,604) && !n.hollowReady(A,604) && n.echoReady(A,605), "storm end boundary");
        n.echoRegistered(A,A,605);
        n.echoRegistered(A,B,605);
        n.echoRegistered(A,B,605);
        check(e.counts().get("echo.STARTED")==1 && e.status(1).contains("tracked echoes 2"), "paired echo");
        check(!allowStorm(n,605) && !n.hollowReady(B,605), "same tick echo excludes other sources");
        e.endTick(605,B::equals);
        check(!e.function("watching",fog,606) && !e.state().recovery().containsKey("echo"), "last echo holds");
        e.endTick(606,id -> false);
        check(e.counts().get("echo.FINISHED")==1 && e.state().recovery().get("echo")==1806, "one recovery after final echo");
        e = new EncounterEngine(profile,e.state());
        n = e.events();
        check(!n.hollowReady(A,1805) && n.hollowReady(A,1806), "restart during echo recovery");
        check(n.echoReady(A,1806) && allowStorm(n,1806), "readiness alone never reserves");
        e.endTick(1806,id -> false);
        n.hollowFired(A,1807);
        check(e.state().equals(State.EMPTY), "no cooldown from failed roll or stale signal");
        check(n.hollowReady(A,1807), "Hollow attempt");
        n.hollowFired(B,1807);
        check(e.state().recovery().isEmpty(), "unrelated player note");
        n.hollowFired(A,1807);
        n.hollowFired(A,1807);
        check(e.counts().get("hollow.STARTED")==1 && e.state().recovery().get("hollow")==3007, "whisper and note counted once");
        check(!n.hollowReady(B,1807) && !n.echoReady(B,1807) && !allowStorm(n,1807), "immediate suppression");
        check(n.echoReady(B,3007), "eligible residue");
        n.echoAudio(B,3007);
        check(e.state().recovery().get("echo")==4207 && !allowStorm(n,4206), "audio-only recovery");
        check(allowStorm(n,4207) && e.natural(FRIEND,B,4207), "eligible after residue");
        check(!allowStorm(n,4207) && !n.echoReady(A,4207) && !n.hollowReady(A,4207), "existing reservation wins");
        n.storm(true,4207);
        check(e.state().observed().contains("storm"), "explicit storm is observed during a conflict");
        var reload = new EncounterEngine(profile,e.state());
        reload.endTick(4208,id -> false);
        check(reload.state().observed().isEmpty() && reload.state().recovery().get("storm")==4808, "stale storm released");

        var gates = config(text+"\nstorm.gate=late\necho.guideMessages=2\nhollow.enabled=false");
        e = new EncounterEngine(gates,State.EMPTY);
        n = e.events();
        check(!allowStorm(n,1) && !n.echoReady(B,1) && !n.hollowReady(B,1), "three hard holds");
        check(e.gate("late",true) && allowStorm(n,2), "manual gate applies to storms");
        check(e.guideSent(B) && !n.echoReady(B,2) && e.guideSent(B) && n.echoReady(B,3), "Guide can unlock automatic echoes");
        n.echoRegistered(B,A,3);
        e = new EncounterEngine(gates,e.state());
        e.endTick(4,id -> false);
        check(e.state().recovery().get("echo")==1204, "absent echo after restart enters recovery");
        var changed = new EncounterEngine(config("mode=enforce\necho.source=fog.sightings"),
                new State(Map.of(),Map.of(),Set.of(),Map.of(),Set.of("echo")));
        check(changed.state().observed().isEmpty(), "changed rule cannot retain foreign active state");

        e = new EncounterEngine(config(text.replace("mode=enforce","mode=audit")),State.EMPTY);
        n = e.events();
        check(e.function("watching",fog,1), "audit starts with Fog reservation");
        check(n.echoReady(A,1) && n.hollowReady(A,1) && allowStorm(n,1), "audit never denies native gates");
        n.echoRegistered(A,B,1);
        n.echoAudio(A,1);
        n.hollowFired(A,1);
        n.storm(true,1);
        e.endTick(1,id -> true);
        n.storm(true,2);
        n.storm(false,3);
        check(e.state().equals(State.EMPTY), "audit-denied native starts charge nothing");
        check(e.counts().get("echo.ready.RESERVED")==1 && e.counts().get("hollow.ready.RESERVED")==1
                && e.counts().get("storm.due.RESERVED")==1, "audit reasons");
        check(n.hollowReady(B,4), "audit allowed");
        n.hollowFired(B,4);
        check(e.natural(FRIEND,A,4) && e.counts().get("friend.COOLDOWN")==1, "audit predicts confirmed gap");
        var unconfigured = new EncounterEngine(config("mode=enforce\nf.source=fog.sightings"),State.EMPTY);
        n = unconfigured.events();
        check(allowStorm(n,1) && n.echoReady(A,1) && n.hollowReady(B,1), "no implicit management");
        n.storm(true,1);
        n.echoRegistered(A,B,1);
        n.echoAudio(A,1);
        n.hollowFired(B,1);
        check(unconfigured.state().equals(State.EMPTY) && unconfigured.counts().isEmpty(), "no implicit observations");
        e = new EncounterEngine(config(text.replace("storm.groups=visitor","storm.groups=sky")), State.EMPTY);
        e.events().storm(true,1);
        check(e.function("watching",fog,2) && allowStorm(e.events(),2), "independent groups and no veto of active storm");
        invalid("a.source=echo.events\nb.source=echo.events");
        invalid("a.source=hollow.events\na.includeEffects=false");
        invalid("a.source=weather.storm\na.cooldownTicks=-1");
    }

    private static void serverHorrorAndCave() throws Exception {
        String rules = "mode=enforce\n" + Files.readString(Path.of("examples/optional-rules.conf"))
                .replace("cave.includeEffects=false", "cave.includeEffects=true");
        var profile = config(rules);
        String visitor = Profile.VISITORS, scare = Profile.SCARES;
        String head = EncounterEngine.HEAD, miner = EncounterEngine.GHOST;
        var e = new EncounterEngine(profile, State.EMPTY);
        var n = e.events();
        boolean[] active = {true, true};
        check(n.serverReady(visitor,"addFakeJoiner",1), "fake join attempt");
        e.endTick(1,id -> false);
        check(e.state().equals(State.EMPTY), "failed join has no cost");
        check(n.serverReady(scare,"fakeMining",2), "empty path attempted");
        n.serverStarted(scare, () -> false, 2);
        check(e.state().equals(State.EMPTY), "empty queue has no cost");
        check(n.serverReady(scare,"breakTorches",2) && n.serverReady(visitor,"spawnFakePlayer",2), "nested visitor");
        n.serverStarted(visitor, () -> active[0], 2);
        n.serverStarted(scare, () -> active[1], 2);
        e.endTick(2,id -> false);
        check(e.state().observed().equals(Set.of("visitors","scares")), "virtual actors and queued actions");
        check(!n.serverReady(visitor,"addFakeJoiner",3) && !n.serverReady(scare,"hitPlayerLightning",3),
                "no additional starts during active native events");
        n.serverStarted(scare,null,3);
        check(!e.beginCave(head,3) && !e.awaitingCave(), "blocked packet cannot claim entity");
        check(e.holdCaveSounds(3) && e.state().recovery().isEmpty(), "held audio, denied lightning has no cost");
        var reload = new EncounterEngine(profile,e.state());
        reload.endTick(4,id -> false);
        check(reload.state().observed().isEmpty() && reload.state().recovery().get("visitors")==1204,
                "cleared native maps cannot lock reload");
        active[1] = false;
        e.endTick(5,id -> false);
        check(e.state().observed().equals(Set.of("visitors")) && e.state().recovery().get("scares")==605,
                "drained queues cool separately");
        active[0] = false;
        e.endTick(8,id -> false);
        check(e.holdCaveSounds(1207) && !e.holdCaveSounds(1208), "last visitor determines recovery");
        check(n.serverReady(scare,"playScarySound",1208), "instant effect");
        n.serverStarted(scare,null,1208);
        n.serverStarted(scare,null,1210);
        check(e.state().recovery().get("scares")==1808, "no duplicate pulse");

        e = new EncounterEngine(profile,State.EMPTY);
        check(e.beginCave(head,1) && e.awaitingCave(), "head window");
        e.caveLoaded(miner,A);
        check(e.awaitingCave(), "wrong entity cannot confirm head");
        e.closeCave();
        e.caveLoaded(head,A);
        e.endTick(1,id -> true);
        check(e.state().equals(State.EMPTY) && e.counts().get("cave.FAILED")==1, "out of band spawn ignored");
        check(e.beginCave(miner,2) && !e.events().serverReady(visitor,"addFakeJoiner",2), "pending cave blocks join");
        e.caveLoaded(miner,B);
        e.caveLoaded(miner,A);
        e.closeCave();
        check(!e.beginCave(head,2) && !e.awaitingCave(), "second packet cannot steal reservation");
        e.endTick(2,id -> id.equals(B));
        check(e.state().active().equals(Map.of("cave",B)) && !e.holdCaveSounds(2), "first ghost keeps audio");
        e.endTick(3,id -> false);
        var counters = Map.copyOf(e.counts());
        check(e.holdCaveSounds(602) && !e.holdCaveSounds(603) && counters.equals(e.counts()), "audio polling is read-only");
        check(e.beginCave(head,603), "retry after recovery");
        e.caveLoaded(head,A);
        e.endTick(603,id -> false);
        check(e.state().equals(State.EMPTY), "entity gone before tick end");
        var gated = new EncounterEngine(config(rules + "\ncave.guideMessages=2"), State.EMPTY);
        check(gated.holdCaveSounds(1) && !gated.beginCave(head,1), "cave obeys story gate");
        gated.setGuideCount(A,2);
        check(!gated.holdCaveSounds(1), "gate released");
        var silent = new EncounterEngine(config(rules.replace("includeEffects=true","includeEffects=false")
                + "\ncave.enabled=false\nf.source=fog.sightings\nf.includeEffects=true"), State.EMPTY);
        check(!silent.usesCaveSounds() && !silent.beginCave(miner,1), "Fog and cave audio flags independent");

        var audit = new EncounterEngine(config(rules.replace("mode=enforce","mode=audit")),State.EMPTY);
        check(audit.beginCave(head,1), "audit permits first spawn");
        audit.caveLoaded(head,A);
        check(audit.beginCave(miner,1) && !audit.awaitingCave(), "audit cannot replace pending anchor");
        audit.caveLoaded(miner,B);
        check(audit.events().serverReady(visitor,"spawnFakePlayer",1)
                && audit.events().serverReady(scare,"hitPlayerLightning",1), "audit never suppresses");
        audit.events().serverStarted(visitor, () -> true, 1);
        audit.events().serverStarted(scare,null,1);
        audit.endTick(1,id -> true);
        check(audit.state().active().equals(Map.of("cave",A)) && audit.state().observed().isEmpty()
                && audit.state().recovery().isEmpty() && !audit.usesCaveSounds(), "audit only models admitted events");
        var inactive = new EncounterEngine(config("mode=enforce"), State.EMPTY);
        check(inactive.beginCave(head,1) && !inactive.awaitingCave() && !inactive.usesCaveSounds()
                && inactive.events().serverReady(visitor,"spawnFakePlayer",1), "unmanaged paths pass through");
        for (String cue : List.of("ambient","whispers","behind_you","shhhh"))
            check(EncounterEngine.caveSound("claustrophobia",cue), "explicit cue " + cue);
        check(!EncounterEngine.caveSound("claustrophobia","jumpscare")
                && !EncounterEngine.caveSound("minecraft","ambient.cave")
                && !EncounterEngine.caveSound("other","whispers"), "no blanket muting");
        invalid("a.source=serversidehorror.effects\na.includeEffects=true");
        invalid("a.source=claustrophobia.events\na.includeEffects=on");
    }

    private static boolean allowStorm(NativeEvents events, long now) {
        return events.stormDue(now, () -> 0) == NativeEvents.StormStart.ALLOW;
    }

    private static void weatherPacing() throws Exception {
        var noRoll = (java.util.function.IntSupplier) () -> { throw new AssertionError("unexpected roll"); };
        var allow = NativeEvents.StormStart.ALLOW;
        var skip = NativeEvents.StormStart.SKIP;
        var hold = NativeEvents.StormStart.HOLD;
        int[] days = {0,7,14,28,42}, chances = {5,15,35,65,100};
        for (String pack : List.of("ancient-builders","survival-horror")) {
            var raw = Files.readString(Path.of("examples/"+pack+".conf"));
            var p = config(raw.replace("mode=audit","mode=enforce"));
            var e = new EncounterEngine(p,State.EMPTY);
            for (int i=0; i<days.length; ++i) {
                long tick = days[i]*24000L;
                if (i>0) check(p.stormPacing().percent(tick-1)==chances[i-1], "last tick of previous stage");
                int accepted = 0;
                for (int draw=0; draw<100; ++draw) {
                    int roll = draw;
                    var result = e.events().stormDue(tick, () -> roll);
                    check(result == (roll<chances[i] ? allow : skip), "exact chance boundary " + i);
                    if (result==allow) ++accepted;
                }
                check(accepted==chances[i] && e.status(tick).contains(chances[i]+"% of eligible attempts"),
                        "curve and status agree");
            }
            check(e.events().stormDue(Long.MAX_VALUE,noRoll)==allow, "mature world stays at last stage");
            check(e.state().equals(State.EMPTY), "checks alone never create storms");
            check(e.counts().get("storm.roll.MISSED")==280 && e.counts().get("storm.roll.PASSED")==221,
                    "record successes and misses separately");
            check(e.status(0).contains("next 15% at day 7"), "next stage shown");
            e = new EncounterEngine(p, e.state());
            check(e.status(14*24000L).contains("35% of eligible"), "age derived from world after reload");
            var audit = new EncounterEngine(config(raw), State.EMPTY);
            check(audit.events().stormDue(0,()->99)==allow, "audit leaves a missed storm untouched");
            audit.events().storm(true,0);
            audit.events().storm(true,1);
            audit.events().storm(false,2);
            check(audit.state().equals(State.EMPTY) && audit.counts().get("storm.roll.MISSED")==1,
                    "audit miss never blocks others or charges a gap");
        }
        String text="mode=enforce\nw.source=weather.storm\nw.cooldownTicks=40";
        var legacy = new EncounterEngine(config(text),State.EMPTY);
        check(legacy.events().stormDue(1,noRoll)==allow, "no curve preserves native chances");
        var e = new EncounterEngine(config(text+"\nw.chanceByDay=0:0,5:50\nw.gate=open"), State.EMPTY);
        for (int i=0; i<50; ++i)
            check(e.events().stormDue(i,noRoll)==hold && hold.timer==2, "held timer retries without rolling");
        check(!e.counts().containsKey("w.roll.MISSED") && e.gate("open",true), "gate takes precedence");
        check(e.events().stormDue(50,noRoll)==skip && skip.timer==0, "miss selects a new native dry timer");
        e.events().storm(false,50);
        check(e.state().recovery().isEmpty(), "skipped storm costs no gap");
        e.events().storm(true,51);
        check(e.state().observed().contains("w") && e.events().stormDue(52,noRoll)==allow,
                "command start during zero chance remains active");
        e.events().storm(false,61);
        check(e.events().stormDue(100,noRoll)==hold && e.events().stormDue(101,noRoll)==skip,
                "cooldown wins over eligibility");
        check(e.events().stormDue(120000,()->49)==allow && allow.timer==1, "pass lets native timer expire");
        for (String bad : List.of("", "1:1","0:101","0:-1","0:30,0:40","0:10,5:20,4:30","0:20,", "0:10:2","0:5%"))
            invalid(text+"\nw.chanceByDay="+bad);
        invalid("f.source=fog.sightings\nf.chanceByDay=0:50");
    }

    private static void namePools() throws Exception {
        String cast = "friend.namePool=cast\nvisitors.namePool=cast\nhollow.namePool=cast\nnamePool.cast=AshVale, OldMason,RedQuarry";
        String extra = Files.readString(Path.of("examples/optional-rules.conf"));
        String example = Files.readString(Path.of("examples/survival-horror.conf"));
        for (String pack : List.of("ancient-builders","survival-horror")) {
            String text = Files.readString(Path.of("examples/"+pack+".conf"))+"\n"+extra;
            check(config(text).namePools().isEmpty(), "names opt in");
            var p = config(text+"\n"+cast);
            var f = p.namePools().get(Profile.FRIEND);
            check(f == p.namePools().get(Profile.VISITORS) && f == p.namePools().get(Profile.HOLLOW),
                    "three mods share one pool");
            check(f.names().equals(List.of("AshVale","OldMason","RedQuarry")), "preserve spelling");
            check(new EncounterEngine(p,State.EMPTY).status(0).contains("visitors=cast (3)"), "cast diagnostic");
            check(p.withSources(p.sources(),false).namePools().keySet().equals(Set.of(Profile.VISITORS,Profile.HOLLOW)),
                    "unknown Distant Friends version only disables its own override");
            check(p.withSources(Map.of(Profile.FRIEND,p.sources().get(Profile.FRIEND)),true)
                    .namePools().keySet().equals(Set.of(Profile.FRIEND)), "missing server horror");
            Random random = new Random(72);
            var seen = new HashSet<String>();
            for (int i=0;i<100;i++) seen.add(f.pick(random,id -> id.equalsIgnoreCase("ASHVALE"),"fallback"));
            check(seen.equals(Set.of("OldMason","RedQuarry")), "only available names appear");
            check(f.pick(random,id -> true,"fallback").equals("fallback"), "no safe choice uses original");
        }
        var solo = config(example+"\nfriend.namePool=solo\nnamePool.solo=OneName");
        check(solo.namePools().get(Profile.FRIEND).names().size()==1, "single recurring name");
        for (String bad : List.of("", "One,one","A,,B","Space Here","Text;message","abcdefghijklmnopq","../id"))
            invalid("namePool.cast="+bad);
        invalid("namePool.cast=A\nnamePool.cast=B");
        invalid(example+"\nfriend.namePool=missing");
        invalid("namePool.a=X\nf.source=fog.sightings\nf.namePool=a");
        invalid("namePool.a=X\nf.source=natural:minecraft:zombie\nf.namePool=a");
    }

    private static void castProgression() {
        String rules = """
                mode=enforce
                f.source=natural:distantfriends:friend
                v.source=serversidehorror.visitors
                h.source=hollow.events
                f.namePool=story
                v.namePool=story
                h.namePool=story
                namePool.story.Early.untilDay=2
                namePool.story.Late.fromDay=2
                namePool.story.Late.guideMessages=3
                namePool.story.Late.untilGuideMessages=5
                namePool.story.Late.gate=found
                namePool.story.Late.untilGate=release
                namePool.story=Early,Late
                """;
        var p = config(rules);
        var e = new EncounterEngine(p,State.EMPTY);
        check(e.usesGuide() && e.guideSent(A) && e.setGuideCount(B,2), "cast alone enables Guide counting");
        check(e.names(Profile.FRIEND,47999).equals(List.of("Early")), "before end day");
        check(e.names(Profile.FRIEND,48000).isEmpty(), "retirement at exact day");
        check(!e.natural(FRIEND,A,48000) && e.counts().get("f.NO_NAMES")==1, "no unprofiled natural friend");
        check(!e.scriptedJoinReady(48000,n -> false), "empty script pool cannot leak an alias");
        check(e.events().serverReady(Profile.VISITORS,"spawnFakePlayer",48000), "other visitors independent");
        check(e.gate("found",true) && !e.gate("unknown",true), "cast-only gate works");
        check(e.names(Profile.HOLLOW,48001).isEmpty(), "Guide counts never pool across players");
        check(e.guideSent(B), "third message");
        for (String source : List.of(Profile.FRIEND,Profile.HOLLOW,Profile.VISITORS))
            check(e.names(source,48002).equals(List.of("Late")), "shared unlock " + source);
        check(!e.scriptedJoinReady(48002,n -> true) && e.scriptedJoinReady(48002,n -> false),
                "online exclusion for a scheduled alias");
        check(e.gate("release",true) && e.names(Profile.HOLLOW,48003).isEmpty(), "manual retirement");
        check(e.explain("h",48003).toString().contains("retired while release is open"), "explain retirement");
        var restored = new EncounterEngine(p,e.state());
        check(restored.gate("release",false) && restored.names(Profile.HOLLOW,48004).equals(List.of("Late")),
                "stored cast-only gates and Guide counts");
        check(restored.setGuideCount(B,5) && restored.names(Profile.HOLLOW,48004).isEmpty(), "Guide retirement");
        check(restored.setGuideCount(B,3) && restored.names(Profile.HOLLOW,48004).size()==1,
                "lowering Guide progress reverses retirement");
        var audit = new EncounterEngine(config(rules.replace("enforce","audit")),State.EMPTY);
        check(audit.natural(FRIEND,B,48000) && audit.scriptedJoinReady(48000,n -> false), "audit passes empty pools");
        audit.events().serverStarted(Profile.VISITORS, () -> true, 48000);
        check(!audit.counts().containsKey("v.STARTED"), "audit ignores a scripted callback without candidates");
        check(audit.counts().get("v.addFakeJoiner.NO_NAMES")==1 && audit.state().equals(State.EMPTY), "audit records no reservation");
        String list = "namePool.x=One\n";
        for (String bad : List.of("namePool.x.Missing.gate=start","namePool.y.One.fromDay=1",
                "namePool.x.One.unknown=1","namePool.x.One.fromDay=-1","namePool.x.One.untilDay=0",
                "namePool.x.One.gate=bad!","namePool.x.One.untilGuideMessages=-1",
                "namePool.x.One.fromDay=2\nnamePool.x.One.untilDay=2",
                "namePool.x.One.guideMessages=3\nnamePool.x.One.untilGuideMessages=3",
                "namePool.x.One.gate=ready\nnamePool.x.One.untilGate=ready","namePool.x.One.gate=a\nnamePool.x.One.gate=b"))
            invalid(list+bad);
    }

    private static void curatorTools() {
        String raw = """
                mode=enforce
                fog.source=fog.sightings
                fog.groups=v
                fog.gate=chapter
                fog.guideMessages=3
                storm.source=weather.storm
                storm.groups=v
                storm.cooldownTicks=200
                """;
        var e = new EncounterEngine(config(raw),State.EMPTY);
        e.events().storm(true,10);
        e.setGuideCount(A,2);
        var before = e.state();
        var counts = Map.copyOf(e.counts());
        var history = e.history("",10);
        var why = e.explain("fog",12).toString();
        check(why.contains("gate chapter open") && why.contains("Guide 2/3") && why.contains("storm is active"),
                "simultaneous hard conditions and native activity");
        check(e.explain("unknown",12).toString().contains("unmanaged"), "unknown rule");
        check(e.state().equals(before) && e.counts().equals(counts) && history.equals(e.history("",10)),
                "explain is read-only");
        e.events().storm(false,20);
        check(e.explain("fog",21).toString().contains("199 ticks left"), "exact recovery remainder");
        for (int i=21; i<=220; ++i) e.function("watching",PATH+"creeping",i);
        var grouped = e.history("fog",10);
        check(grouped.size()==1 && grouped.getFirst().contains("x200") && grouped.getFirst().contains("DENIED GATE_CLOSED chapter"),
                "repeated blocked starts collapse without losing the reason");
        e.gate("chapter",true);
        e.guideSent(A);
        check(e.explain("fog",220).toString().contains("eligible"), "eligibility at boundary");
        check(e.function("watching",PATH+"creeping",220), "ready after unblocking");
        check(e.explain("storm",220).toString().contains("pending"), "pending blocker");
        e.endTick(220,id -> false);
        check(e.history("",1).getFirst().contains("FAILED"), "aborted start logged");
        e.function("watching",PATH+"creeping",221);
        e.armorStandLoaded(A,TAGS);
        e.endTick(221,id -> true);
        e.endTick(222,id -> false);
        var rows = e.history("fog",3);
        check(rows.get(0).contains("FINISHED") && rows.get(1).contains("STARTED") && rows.get(2).contains("PERMITTED"),
                "full encounter lifecycle newest first");
        for (int i=0;i<400;i++) {
            e.function("watching",PATH+"creeping",223+i);
            e.endTick(223+i,id -> false);
        }
        check(e.history("",999).size()==128 && e.history("storm",999).isEmpty(), "bounded eviction");
        var audit = new EncounterEngine(config(raw.replace("enforce","audit")),State.EMPTY);
        check(audit.function("watching",PATH+"lurking",10) && audit.history("",1).getFirst().contains("WOULD DENY"),
                "audit shows predicted denials");
    }

    private static void configurationReview() {
        String raw = """
                mode=enforce
                f.source=natural:distantfriends:friend
                f.namePool=story
                f.guideMessages=4
                f.gate=act2
                namePool.story=Early
                namePool.story.Early.untilGuideMessages=4
                namePool.unused=Unused
                storm.source=weather.storm
                storm.chanceByDay=0:0
                missing.source=hollow.events
                """;
        var checked = ConfigReview.inspect(raw.lines().toList(),id -> id.equals(Profile.HOLLOW) ? "missing mod" : null,true,false,true);
        String warnings = checked.warnings().toString();
        check(checked.running() && checked.skipped().equals(Map.of("missing","missing mod")),"skip one source");
        for (String s : List.of("missing mod","unused","cannot select Early","Automatic Guide","zero chance","no unconditional"))
            check(warnings.contains(s),"warn " + s);
        var fallback = ConfigReview.inspect(raw.lines().toList(),id -> null,false,true,true);
        check(fallback.active().namePools().isEmpty() && fallback.warnings().toString().contains("0.9.5"), "name mismatch only");
        for (String bad : List.of("", "mode=enforce", "mode=audit\nx.source=hollow.events",
                "mode=enforce\nx.source=weather.storm\nx.cooldownTicks=oops",
                "mode=enforce\na.source=fog.sightings\nb.source=fog.sightings","f.source=fog.sightings")) {
            try {
                ConfigReview.inspect(bad.lines().toList(),id -> id.equals(Profile.HOLLOW) ? "absent" : null,true,true,true);
                throw new AssertionError("Accepted unsafe live change " + bad);
            } catch (IllegalArgumentException expected) { ++checks; }
        }
        check(!ConfigReview.inspect(List.of("mode=off"),id -> null,true,true,true).running(), "explicit off accepted");
        try {
            config("mode=audit\nf.source=fog.sightings\nf.cooldownTicks=two");
            throw new AssertionError("Accepted invalid cooldown");
        } catch (IllegalArgumentException ex) {
            check(ex.getMessage().contains("Line 3") && ex.getMessage().contains("f.cooldownTicks"),"locate bad values");
        }
        check(!ConfigReview.inspect(List.of("a.source=hollow.events"),id -> null,true,true,false).running(),
                "startup still defaults to off");
    }

    private static void reconfiguration() {
        String raw = """
                mode=enforce
                fog.source=fog.sightings
                fog.guideMessages=1
                fog.gate=chapter
                fog.cooldownTicks=40
                storm.source=weather.storm
                storm.cooldownTicks=20
                echo.source=echo.events
                visitor.source=serversidehorror.visitors
                cave.source=claustrophobia.events
                cave.includeEffects=true
                cave.enabled=false
                """;
        var p = config(raw);
        var e = new EncounterEngine(p,State.EMPTY);
        e.guideSent(A);
        e.gate("chapter",true);
        e.function("watching",PATH+"creeping",1);
        try {
            e.reload(p,State.EMPTY);
            throw new AssertionError("Dropped an unresolved reservation");
        } catch (IllegalStateException expected) { ++checks; }
        e.armorStandLoaded(A,TAGS);
        var n = e.events();
        boolean[] busy = {true};
        n.serverReady(Profile.VISITORS,"spawnFakePlayer",1);
        n.serverStarted(Profile.VISITORS,()->busy[0],1);
        n.storm(true,1);
        n.echoRegistered(A,B,1);
        e.endTick(1,id -> true);
        check(e.holdCaveSounds(1), "cave audio held before reload");
        var next = config(raw.replace("fog.","newfog.").replace("newfog.sightings","fog.sightings")
                .replace("visitor.","ghost.").replace("cave.includeEffects=true","cave.includeEffects=false"));
        var history = e.history("",20);
        var copy = e.reload(next,State.EMPTY);
        copy.endTick(2,id -> true);
        check(copy.state().active().equals(Map.of("newfog",A)) && copy.state().observed().equals(Set.of("echo","storm","ghost")),
                "UUID, queues, echoes and weather survive rule renames");
        check(history.equals(copy.history("",20)) && !copy.holdCaveSounds(2), "trace kept and audio released");
        check(copy.state().openGates().contains("chapter") && copy.state().guideCounts().get(A)==1, "world progress kept");
        busy[0] = false;
        copy.endTick(3,id -> false);
        check(copy.state().observed().equals(Set.of("storm")) && copy.state().recovery().get("newfog")==43,
                "no fresh startup grace, queues release when drained");
        copy.events().storm(false,3);
        var again = copy.reload(p,State.EMPTY);
        check(again.state().recovery().equals(Map.of("fog",43L,"storm",23L)), "deadlines survive two renames");
        var replacement = again.reload(config("mode=enforce\nfog.source=hollow.events"),State.EMPTY);
        check(replacement.state().recovery().isEmpty(), "reused name cannot inherit a different source's delay");
        var saved = again.state();
        var audit = again.reload(config(raw.replace("enforce","audit")),saved);
        check(audit.state().equals(State.EMPTY) && audit.history("",10).isEmpty(), "fresh simulation on mode switch");
        audit.setGuideCount(A,99);
        audit.gate("chapter",true);
        var simulation = audit.reload(audit.profile(),saved);
        check(simulation.state().guideCounts().get(A)==99,"audit edits stay temporary across same-mode reload");
        check(simulation.reload(p,saved).state().equals(saved),"audit edits never enter enforced save");
    }

    private static void sampleCast() throws Exception {
        var extra = Files.readString(Path.of("examples/optional-rules.conf"))
                .replaceAll("(?m)^# (?=(?:namePool\\.cast|friend\\.namePool|visitors\\.namePool|hollow\\.namePool))","");
        for (String pack : List.of("ancient-builders","survival-horror")) {
            boolean story = pack.equals("ancient-builders");
            var base = Files.readString(Path.of("examples/"+pack+".conf"));
            var conditions = story ? extra : extra.replace("OldMason.guideMessages=3","OldMason.fromDay=7");
            var profile = config(base + "\n" + conditions);
            var e = new EncounterEngine(profile,State.EMPTY);
            check(e.usesGuide()==story, "independent story prerequisites in " + pack);
            check(e.names(Profile.FRIEND,0).equals(List.of("AshVale")), "initial cast for " + pack);
            if (story) e.setGuideCount(A,3);
            check(e.names(Profile.VISITORS,7*24000L).equals(List.of("AshVale","OldMason")), "second cast member");
            e.gate("quarry",true);
            e.gate("departure",true);
            check(e.names(Profile.HOLLOW,14*24000L).equals(List.of("AshVale","RedQuarry")), "manual and timed changes");
            check(e.names(Profile.FRIEND,28*24000L).equals(List.of("AshVale")), "sample retirement");
        }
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
        story();
        effects();
        optional();
        nativeEvents();
        serverHorrorAndCave();
        weatherPacing();
        namePools();
        sampleCast();
        castProgression();
        curatorTools();
        configurationReview();
        reconfiguration();
        randomized();
        System.out.println("Passed " + checks + " scheduler checks.");
    }
}
