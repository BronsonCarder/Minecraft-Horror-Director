package dev.horrordirector.compat;

import net.minecraft.server.MinecraftServer;

/** Implemented only by the matching mod's per-world saved data. */
public interface WeatherBinding {
    void hd$bindWeather(MinecraftServer server);
}
