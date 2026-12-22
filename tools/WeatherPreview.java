import dev.horrordirector.core.*;
import java.nio.file.*;
import java.util.*;

/** Estimate pacing with the 1.3.0 timer ranges and Horror Director's actual decision path. */
public final class WeatherPreview {
    private static final int WORLDS = 100_000, WEEKS = 8, WEEK = 7 * 24_000;
    private static final Random RNG = new Random(121105L);

    public static void main(String[] args) throws Exception {
        var profile = Profile.parse(Files.readAllLines(Path.of(args[0])));
        var rule = profile.sources().get(Profile.WEATHER);
        if (rule == null || !rule.enabled()) throw new IllegalArgumentException("An enabled weather.storm rule is required");
        var model = new Profile(Schedule.Mode.ENFORCE, Map.of(Profile.WEATHER,rule), false, false,
                profile.stormPacing(), Map.of());
        int[] first = new int[WEEKS], total = new int[WEEKS];
        for (int world=0; world<WORLDS; world++) {
            var engine = new EncounterEngine(model, Schedule.State.EMPTY);
            if (!rule.gate().isEmpty()) engine.gate(rule.gate(), true);
            if (rule.guideMessages()>0) engine.setGuideCount(new UUID(0,1), rule.guideMessages());
            var weather = engine.events();
            boolean seen = false;
            long due = 1 + RNG.nextInt(12_000,180_001);
            while (due < WEEKS * WEEK) {
                var decision = weather.stormDue(due, () -> RNG.nextInt(100));
                if (decision == NativeEvents.StormStart.HOLD) throw new AssertionError("Unexpected conflict");
                if (decision == NativeEvents.StormStart.ALLOW) {
                    int week = (int)(due / WEEK);
                    if (!seen) ++first[week];
                    seen = true;
                    ++total[week];
                    weather.storm(true,due);
                    due += 1 + RNG.nextInt(12_000,24_001);
                    weather.storm(false,due);
                    // A conflict holds the timer at one, so fast-forward to the
                    // later of the next natural opportunity or the recovery deadline.
                    due += Math.max(1L + RNG.nextInt(12_000,180_001),rule.cooldownTicks());
                } else {
                    due += RNG.nextInt(12_000,180_001);
                }
            }
        }
        System.out.println("100,000 simulated worlds, enforce mode, weather cycling, gates open, no competing events");
        int visited = 0;
        for (int w=0; w<WEEKS; ++w) {
            visited += first[w];
            System.out.printf(Locale.ROOT, "Days %2d–%2d  mean %.3f starts this week, %5.1f%% have seen a storm by now%n",
                    w*7,(w+1)*7-1,(double)total[w]/WORLDS,100.0*visited/WORLDS);
        }
    }
}
