package com.teamcatboyz.horrorweather;

import net.minecraft.server.world.ServerWorld;

/** Synthetic shape for the weather fields, world binding and mutation hooks. */
public class HorrorWeatherSavedData {
    private boolean raining;
    private int rainTime = 1;
    public static HorrorWeatherSavedData get(ServerWorld world) { return new HorrorWeatherSavedData(); }
    public void tickWeather() { if (--rainTime == 0) raining = !raining; }
    public void start(String type, int time) { raining = true; rainTime = time; }
    public void stop(int rain, int thunder) { raining = false; rainTime = rain; }
    public boolean active() { return raining; }
}
