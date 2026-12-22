package com.mrbysco.distantfriends;

public record PlayerData(String name, String texture) {
    public PlayerData(String name) { this(name,null); }
}
