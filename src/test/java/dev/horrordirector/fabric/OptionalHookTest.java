package dev.horrordirector.fabric;

import com.ancientbuilders.mod.guide.GuideVoice;
import dev.horrordirector.compat.OptionalMods;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import tfar.whiteenderman.WhiteEnderman;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies transformed synthetic targets. Native behavior is covered by the pack validation plan. */
final class OptionalHookTest {
    @Test void guideFixture() {
        assertTrue(OptionalMods.guide());
        assertTrue(Arrays.stream(GuideVoice.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().contains("hd$guideSent")));
    }

    @Test void conversionFixture() {
        assertTrue(OptionalMods.white());
        assertTrue(Arrays.stream(WhiteEnderman.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().contains("hd$beforeConversion")));
        assertTrue(WhiteEnderman.onEntityJoinLevel(null, null, false));
    }
}
