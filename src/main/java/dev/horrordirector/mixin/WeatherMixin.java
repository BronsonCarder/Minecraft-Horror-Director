package dev.horrordirector.mixin;

import dev.horrordirector.compat.WeatherBinding;
import dev.horrordirector.fabric.HorrorDirector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.teamcatboyz.horrorweather.HorrorWeatherSavedData", remap = false)
abstract class WeatherMixin implements WeatherBinding {
    @Shadow(remap = false) private boolean raining;
    @Shadow(remap = false) private int rainTime;
    @Unique private MinecraftServer hd$weatherServer;

    @Inject(method = "get", at = @At("RETURN"), remap = false)
    private static void hd$weatherData(ServerWorld world, CallbackInfoReturnable<Object> cir) {
        if (world.getRegistryKey() == World.OVERWORLD && cir.getReturnValue() instanceof WeatherBinding data)
            data.hd$bindWeather(world.getServer());
    }

    @Override public void hd$bindWeather(MinecraftServer server) {
        hd$weatherServer = server;
        HorrorDirector.stormObserved(server, raining);
    }

    @Inject(method = "tickWeather", at = @At("HEAD"), remap = false)
    private void hd$beforeWeather(CallbackInfo ci) {
        // Native code decrements first and toggles at zero. Leave one tick pending on a hold.
        if (hd$weatherServer != null && !raining && rainTime == 1 && !HorrorDirector.stormDue(hd$weatherServer))
            rainTime = 2;
    }

    @Inject(method = {"tickWeather", "start", "stop"}, at = @At("RETURN"), remap = false, require = 3)
    private void hd$weatherChanged(CallbackInfo ci) {
        if (hd$weatherServer != null) HorrorDirector.stormObserved(hd$weatherServer, raining);
    }
}
