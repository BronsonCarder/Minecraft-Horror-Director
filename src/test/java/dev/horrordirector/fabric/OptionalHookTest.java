package dev.horrordirector.fabric;

import com.ancientbuilders.mod.guide.GuideVoice;
import dev.horrordirector.compat.OptionalMods;
import java.util.Arrays;
import java.util.UUID;
import com.teamcatboyz.horrorweather.HorrorWeatherSavedData;
import com.spooftify.thehollow.director.EventGate;
import com.spooftify.thehollow.director.WhispererDirector;
import dev.yeldos.echoprotocol.echo.EchoEventDirector;
import dev.yeldos.echoprotocol.audio.AudioResidueManager;
import dev.horrordirector.compat.WeatherBinding;
import static org.junit.jupiter.api.Assertions.assertFalse;
import org.junit.jupiter.api.Test;
import tfar.whiteenderman.WhiteEnderman;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies transformed synthetic targets. Native behavior is covered by the pack validation plan. */
final class OptionalHookTest {
    private static void handler(Class<?> type, String name) {
        assertTrue(Arrays.stream(type.getDeclaredMethods()).anyMatch(m -> m.getName().contains(name)), name);
    }

    @Test void weatherFixture() {
        assertTrue(OptionalMods.weather());
        handler(HorrorWeatherSavedData.class, "hd$weatherData");
        handler(HorrorWeatherSavedData.class, "hd$beforeWeather");
        handler(HorrorWeatherSavedData.class, "hd$weatherChanged");
        var data = new HorrorWeatherSavedData();
        assertTrue(data instanceof WeatherBinding);
        data.tickWeather();
        assertTrue(data.active());
        data.stop(2, 3);
        assertFalse(data.active());
        data.start("test", 1);
        data.tickWeather();
        assertFalse(data.active());
    }

    @Test void echoFixture() {
        assertTrue(OptionalMods.echo());
        handler(EchoEventDirector.class, "hd$echoReady");
        handler(EchoEventDirector.class, "hd$registered");
        handler(AudioResidueManager.class, "hd$audioPlayed");
        assertFalse(new EchoEventDirector().nativeVeto());
        assertFalse(new AudioResidueManager().play(null, "", 0, false, true));
    }

    @Test void hollowFixture() {
        assertTrue(OptionalMods.hollow());
        handler(EventGate.class, "hd$hollowReady");
        handler(EventGate.class, "hd$hollowNote");
        handler(WhispererDirector.class, "hd$whisper");
        var player = new UUID(1,2);
        assertFalse(EventGate.ready(player, 0));
        assertTrue(EventGate.ready(player, 1));
        EventGate.note(player, 1);
    }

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
