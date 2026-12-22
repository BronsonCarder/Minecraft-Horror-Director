package dev.horrordirector.client;

import dev.horrordirector.compat.OptionalMods;
import java.util.Arrays;
import net.minecraft.client.sound.SoundSystem;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class CaveClientTest {
    @Test void caveSoundHandler() {
        assertTrue(OptionalMods.cave());
        assertTrue(Arrays.stream(SoundSystem.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().contains("hd$caveAudio")));
        assertFalse(DirectorClient.holds(Identifier.of("claustrophobia", "ambient")));
    }
}
