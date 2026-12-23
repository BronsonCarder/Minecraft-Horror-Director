package dev.horrordirector.fabric;

import com.mars.serversidehorror.CommonClass;
import com.mrbysco.distantfriends.entity.DistantFriend;
import com.mrbysco.distantfriends.PlayerData;
import dev.horrordirector.compat.FriendRoster;
import dev.horrordirector.core.NamePool;
import net.minecraft.entity.SpawnReason;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import net.mysterouswafle.claustrophobia.packets.ModPackets;
import com.ancientbuilders.mod.guide.GuideVoice;
import dev.horrordirector.compat.OptionalMods;
import java.util.Arrays;
import java.util.UUID;
import com.teamcatboyz.horrorweather.HorrorWeatherSavedData;
import com.spooftify.thehollow.director.EventGate;
import com.spooftify.thehollow.director.ImpostorDirector;
import com.spooftify.thehollow.config.HollowConfig;
import dev.horrordirector.core.Profile;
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

    @Test void friendNamesFixture() {
        assertTrue(OptionalMods.friends());
        handler(DistantFriend.class, "hd$friendNames");
        var entity = new DistantFriend();
        entity.initialize(null, null, SpawnReason.COMMAND, null);
        assertEquals("Native", entity.chosen);
        var nativeEntry = new PlayerData("ashvale","texture");
        var cache = List.of(nativeEntry,new PlayerData("Other"));
        var roster = FriendRoster.create(new NamePool("cast",List.of("AshVale","OldMason")));
        var view = roster.overlay(cache,List.of("AshVale","OldMason"));
        assertEquals(List.of(new PlayerData("OldMason")),roster.overlay(cache,List.of("OldMason")));
        assertTrue(roster.overlay(cache,List.of()).isEmpty());
        assertEquals(2, view.size());
        assertSame(nativeEntry, view.getFirst());
        assertEquals(new PlayerData("OldMason"),view.getLast());
        assertEquals("Other",cache.getLast().name());
        assertEquals(new PlayerData("AshVale"),roster.overlay(List.of(),List.of("AshVale")).getFirst());
        assertEquals("Default",HorrorDirector.castName(null, Profile.VISITORS, "Default"));
    }

    @Test void serverHorrorFixture() {
        assertTrue(OptionalMods.serverHorror());
        for (String name : new String[]{"visitor", "appeared", "join", "scriptedJoin", "joinName", "joined", "scare", "enqueued", "fired",
                "placement", "lightning", "success"}) handler(CommonClass.class, "hd$" + name);
        CommonClass.spawnFakePlayer(null, "", 1, false);
        assertTrue(CommonClass.addFakeJoiner(null, "", true));
        assertFalse(CommonClass.addFakeJoiner(null, "", ""));
        CommonClass.breakTorches(null, 0, 1);
        CommonClass.replaceTorches(null, 0, 1);
        CommonClass.fakeMining(null);
        CommonClass.fakeSteps(null);
        CommonClass.startFire(null, 1);
        CommonClass.particleJumpScare(null);
        assertFalse(CommonClass.placeSign(null, 0, 1));
        assertTrue(CommonClass.placeHead(null, "", 0, 1));
        assertTrue(CommonClass.playScarySound(null, 1));
        assertFalse(CommonClass.hitPlayerLightning(null));
    }

    @Test void caveFixture() {
        assertTrue(OptionalMods.cave());
        handler(ModPackets.class, "hd$head");
        handler(ModPackets.class, "hd$miner");
        handler(ModPackets.class, "hd$closeCave");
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
        handler(ImpostorDirector.class, "hd$impostorName");
        var config = new HollowConfig();
        assertEquals("Self", ImpostorDirector.select(config));
        config.impostorUseOtherPlayerName = true;
        assertEquals("Other", ImpostorDirector.select(config));
        config.impostorName = "Fixed";
        assertEquals("Fixed", ImpostorDirector.select(config));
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
