package com.extracraft.store;

import com.extracraft.me.ModelEngineBridge;
import com.extracraft.me.SpawnedModel;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public final class PlayerModelStore implements Listener {

    private final JavaPlugin plugin;
    private final ModelEngineBridge bridge;

    private final Map<UUID, Map<String, SpawnedModel>> models = new HashMap<>();
    private final Map<UUID, String> lastKey = new HashMap<>();

    public PlayerModelStore(JavaPlugin plugin, ModelEngineBridge bridge) {
        this.plugin = plugin;
        this.bridge = bridge;
    }

    public Optional<SpawnedModel> get(UUID player, String keyOrLast) {
        String key = resolveKey(player, keyOrLast);
        if (key == null) return Optional.empty();
        return Optional.ofNullable(models.getOrDefault(player, Map.of()).get(key));
    }

    public Set<String> keys(UUID player) {
        return new TreeSet<>(models.getOrDefault(player, Map.of()).keySet());
    }

    public String resolveKey(UUID player, String keyOrLast) {
        if (keyOrLast == null) return null;
        if (keyOrLast.equalsIgnoreCase("last")) return lastKey.get(player);
        return keyOrLast;
    }

    public void setLastKey(UUID player, String key) {
        if (key == null) lastKey.remove(player);
        else lastKey.put(player, key);
    }

    public Optional<String> getLastKey(UUID player) {
        return Optional.ofNullable(lastKey.get(player));
    }

    public void put(UUID player, String key, SpawnedModel model) {
        models.computeIfAbsent(player, k -> new HashMap<>()).put(key, model);
        setLastKey(player, key);
    }

    public boolean remove(UUID player, String keyOrLast) {
        String key = resolveKey(player, keyOrLast);
        if (key == null) return false;

        var map = models.get(player);
        if (map == null) return false;

        SpawnedModel model = map.remove(key);
        if (model != null) {
            bridge.despawn(model);
            if (map.isEmpty()) models.remove(player);
            if (key.equalsIgnoreCase(lastKey.get(player))) lastKey.remove(player);
            return true;
        }
        return false;
    }

    public void clear(UUID player) {
        var map = models.remove(player);
        lastKey.remove(player);
        if (map != null) {
            for (SpawnedModel sm : map.values()) bridge.despawn(sm);
        }
    }

    public void clearAllPlayers() {
        for (UUID u : new ArrayList<>(models.keySet())) clear(u);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        clear(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player joiner = e.getPlayer();
        UUID joinerId = joiner.getUniqueId();
        for (Map.Entry<UUID, Map<String, SpawnedModel>> entry : models.entrySet()) {
            // Owner-only visibility: never hide a player's own models from themselves.
            if (entry.getKey().equals(joinerId)) continue;
            for (SpawnedModel sm : entry.getValue().values()) {
                bridge.hideFromJoiner(sm, joiner, plugin);
            }
        }
    }
}
