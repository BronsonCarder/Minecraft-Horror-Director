package dev.horrordirector.audio;

import java.util.*;
import static dev.horrordirector.audio.Routes.Mode.*;

public final class RoutesTest {
    private static int checks;
    private static void check(Object actual, Object expected) {
        if (!Objects.equals(actual, expected))
            throw new AssertionError(actual + " != " + expected);
        ++checks;
    }

    private static Routes<String> index(Map<String,String> files, List<String> layers) {
        return Routes.index(files, id -> id.equals("minecraft:sample"), id -> layers,
                x -> x, "music", "ambiance", (id, i) -> "alt" + i);
    }

    public static void main(String[] args) {
        // Compare every ordering of up to four layers against a filtered resource stack.
        String[] packs = {"vanilla", "other", "music", "ambiance"};
        for (int n = 1; n <= 4; ++n) {
            for (int bits = 0; bits < (1 << (2*n)); ++bits) {
                var layers = new ArrayList<String>();
                for (int j = 0; j < n; j++) layers.add(packs[(bits >> (2*j)) & 3]);
                String top = layers.getLast();
                Map<String,String> files = new HashMap<>(Map.of("minecraft:sample", top, "other:id", "music"));
                var routes = index(files, layers);
                for (var mode : List.of(BASE, MUSIC, AMBIANCE, BOTH)) {
                    String expected = top;
                    boolean fallback = layers.contains("vanilla") || layers.contains("other");
                    if (fallback) for (String p : layers) {
                        if (p.equals("music") && mode != MUSIC && mode != BOTH) continue;
                        if (p.equals("ambiance") && mode != AMBIANCE && mode != BOTH) continue;
                        expected = p;
                    }
                    check(files.get(routes.select("minecraft:sample", mode)), expected);
                    check(routes.select("other:id", mode), "other:id");
                    check(routes.select("missing", mode), "missing");
                }
                check(files.get("minecraft:sample"), top);
            }
        }
        var files = new HashMap<>(Map.of("minecraft:sample", "music", "alt0", "foreign"));
        var routes = index(files, List.of("vanilla","music"));
        check(routes.size(), 0);
        check(routes.missing(), 1);
        check(files.get("alt0"), "foreign");
        files.remove("alt0");
        check(index(files,List.of()).missing(),1);
        check(index(files,List.of("vanilla","other")).size(),0);
        routes = index(files, List.of("vanilla","music"));
        check(routes.select("minecraft:sample", BASE), "alt0");
        check(routes.select("minecraft:sample", BOTH), "minecraft:sample");
        check(routes.select("minecraft:sample", BASE), "alt0");
        check(Routes.empty().select("minecraft:sample", BASE), "minecraft:sample");
        check(NIGHT.at(12999),BASE);
        check(NIGHT.at(13000),BOTH);
        check(NIGHT.at(22999),BOTH);
        check(NIGHT.at(23000),BASE);
        check(NIGHT.at(37000),BOTH);
        check(MUSIC.at(12000),MUSIC);
        System.out.println("Passed " + checks + " audio routing checks.");
    }
}
