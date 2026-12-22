package dev.horrordirector.compat;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Guard optional targets before Mixin tries to transform a different version of a mod. */
public final class OptionalMods implements IMixinConfigPlugin {
    public static boolean installed(String id, String version) {
        return FabricLoader.getInstance().getModContainer(id)
                .map(mod -> version.equals(mod.getMetadata().getVersion().getFriendlyString()))
                .orElse(false);
    }

    public static boolean guide() { return installed("ancientbuilders", "0.5.2-dev"); }
    public static boolean white() { return installed("whiteenderman", "0"); }

    public static boolean weather() { return installed("horror_weather", "1.3.0"); }
    public static boolean echo() { return installed("echoprotocol", "0.5.0-beta.2"); }
    public static boolean hollow() { return installed("thehollow", "1.3.0"); }

    public static boolean friends() { return installed("distantfriends", "0.9.5"); }
    public static boolean serverHorror() { return installed("serversidehorror", "5.3"); }
    public static boolean cave() { return installed("claustrophobia", "1.0.3b"); }

    @Override public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.endsWith(".GuideVoiceMixin")) return guide();
        if (mixin.endsWith(".WhiteEndermanMixin")) return white();
        if (mixin.endsWith(".WeatherMixin")) return weather();
        if (mixin.endsWith(".EchoDirectorMixin") || mixin.endsWith(".EchoAudioMixin")) return echo();
        if (mixin.endsWith(".HollowGateMixin") || mixin.endsWith(".WhispererMixin")
                || mixin.endsWith(".ImpostorNameMixin")) return hollow();
        if (mixin.endsWith(".FriendNamesMixin")) return friends();
        if (mixin.endsWith(".ServerHorrorMixin")) return serverHorror();
        if (mixin.endsWith(".CavePacketMixin") || mixin.endsWith(".CaveSoundMixin")) return cave();
        return true;
    }

    @Override public void onLoad(String pkg) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> targets, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
