package com.extracraft.commands;

import com.extracraft.ExtraModelAddon;
import com.extracraft.me.ModelEngineBridge;
import com.extracraft.me.SpawnedModel;
import com.extracraft.store.PlayerModelStore;
import com.extracraft.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.*;

public final class ExtraModelCommand implements CommandExecutor, TabCompleter {

    private final ExtraModelAddon plugin;
    private final PlayerModelStore store;
    private final ModelEngineBridge bridge;

    public ExtraModelCommand(ExtraModelAddon plugin, PlayerModelStore store, ModelEngineBridge bridge) {
        this.plugin = plugin;
        this.store = store;
        this.bridge = bridge;
    }

    private String pfx() { return TextUtil.colorize(plugin.msgPrefix()); }
    private void msg(CommandSender s, String text) { s.sendMessage(pfx() + TextUtil.colorize(text)); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("extramodel.admin")) { msg(sender, "&cNo permission."); return true; }
        if (args.length == 0) { msg(sender, "&7Usage: /" + label + " <spawn|move|anim|stop|despawn|clear|list|reload> ..."); return true; }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("reload")) {
            plugin.reloadConfig();
            bridge.reload();
            msg(sender, "&aReloaded. &7ME: &f" + bridge.statusLine());
            return true;
        }

        if (!bridge.isReady()) {
            msg(sender, "&cModelEngine API not ready. &7ME: &f" + bridge.statusLine());
            return true;
        }

        switch (sub) {
            case "spawn" -> spawn(sender, label, args);
            case "move" -> move(sender, label, args);
            case "anim" -> anim(sender, label, args);
            case "stop" -> stop(sender, label, args);
            case "despawn" -> despawn(sender, label, args);
            case "clear" -> clear(sender, label, args);
            case "list" -> list(sender, label, args);
            default -> msg(sender, "&7Unknown subcommand.");
        }
        return true;
    }

    private void spawn(CommandSender sender, String label, String[] args) {
        if (args.length < 3) {
            msg(sender, "&7/" + label + " spawn <player> <modelId> [here|world x y z yaw pitch]");
            msg(sender, "&7/" + label + " spawn <player> <key> <modelId> [here|world ...]");
            return;
        }
        Player viewer = Bukkit.getPlayerExact(args[1]);
        if (viewer == null) { msg(sender, "&cPlayer not found."); return; }

        String key;
        String modelId;
        int locStart;

        if (args.length >= 4 && (args[3].equalsIgnoreCase("here") || Bukkit.getWorld(args[3]) != null)) {
            key = autoKey();
            modelId = args[2];
            locStart = 3;
        } else if (args.length == 3) {
            key = autoKey();
            modelId = args[2];
            locStart = 3;
        } else {
            key = args[2];
            modelId = args[3];
            locStart = 4;
        }

        // Strict coordinate parsing when explicit world coords are provided.
        if (args.length > locStart && !args[locStart].equalsIgnoreCase("here") && args.length >= locStart + 4) {
            if (Bukkit.getWorld(args[locStart]) == null) {
                msg(sender, "&cUnknown world: &f" + args[locStart]);
                return;
            }
        }

        Location loc = parseLocation(viewer, args, locStart);

        store.remove(viewer.getUniqueId(), key);
        Optional<SpawnedModel> spawned = bridge.spawnForPlayer(viewer, modelId, loc);
        if (spawned.isEmpty()) {
            msg(sender, "&cSpawn failed. &7ME: &f" + bridge.statusLine());
            return;
        }
        store.put(viewer.getUniqueId(), key, spawned.get());
        msg(sender, "&aSpawned &f" + modelId + "&a as &f" + key + "&a. &7(use &flast&7)");
    }

    private void move(CommandSender sender, String label, String[] args) {
        if (args.length < 3) { msg(sender, "&7/" + label + " move <player> <key|last> [here|world x y z yaw pitch]"); return; }
        Player viewer = Bukkit.getPlayerExact(args[1]);
        if (viewer == null) { msg(sender, "&cPlayer not found."); return; }

        SpawnedModel model = store.get(viewer.getUniqueId(), args[2]).orElse(null);
        if (model == null) { msg(sender, "&cUnknown key (or no 'last' yet)."); return; }

        if (args.length > 3 && !args[3].equalsIgnoreCase("here") && args.length >= 7) {
            if (Bukkit.getWorld(args[3]) == null) {
                msg(sender, "&cUnknown world: &f" + args[3]);
                return;
            }
        }
        Location loc = parseLocation(viewer, args, 3);
        msg(sender, bridge.move(model, loc) ? "&aMoved." : "&cMove failed.");
    }

    private void anim(CommandSender sender, String label, String[] args) {
        if (args.length < 4) { msg(sender, "&7/" + label + " anim <player> <key|last> <animation> [loop] [speed] [fadeIn] [fadeOut]"); return; }
        Player viewer = Bukkit.getPlayerExact(args[1]);
        if (viewer == null) { msg(sender, "&cPlayer not found."); return; }

        SpawnedModel model = store.get(viewer.getUniqueId(), args[2]).orElse(null);
        if (model == null) { msg(sender, "&cUnknown key (or no 'last' yet)."); return; }

        String anim = args[3];
        boolean loop = args.length >= 5 ? Boolean.parseBoolean(args[4]) : true;
        double speed = args.length >= 6 ? parseDouble(args[5], 1.0) : 1.0;
        double fadeIn = args.length >= 7 ? parseDouble(args[6], 0.3) : 0.3;
        double fadeOut = args.length >= 8 ? parseDouble(args[7], 0.3) : 0.3;

        msg(sender, bridge.playAnimation(model, anim, loop, speed, fadeIn, fadeOut) ? "&aPlaying." : "&cAnim failed.");
    }

    private void stop(CommandSender sender, String label, String[] args) {
        if (args.length < 4) { msg(sender, "&7/" + label + " stop <player> <key|last> <animation> [force]"); return; }
        Player viewer = Bukkit.getPlayerExact(args[1]);
        if (viewer == null) { msg(sender, "&cPlayer not found."); return; }

        SpawnedModel model = store.get(viewer.getUniqueId(), args[2]).orElse(null);
        if (model == null) { msg(sender, "&cUnknown key (or no 'last' yet)."); return; }

        String anim = args[3];
        boolean force = args.length >= 5 && Boolean.parseBoolean(args[4]);

        msg(sender, bridge.stopAnimation(model, anim, force) ? "&aStopped." : "&cStop failed.");
    }

    private void despawn(CommandSender sender, String label, String[] args) {
        if (args.length < 3) { msg(sender, "&7/" + label + " despawn <player> <key|last>"); return; }
        Player viewer = Bukkit.getPlayerExact(args[1]);
        if (viewer == null) { msg(sender, "&cPlayer not found."); return; }

        msg(sender, store.remove(viewer.getUniqueId(), args[2]) ? "&aDespawned." : "&cUnknown key (or no 'last' yet).");
    }

    private void clear(CommandSender sender, String label, String[] args) {
        if (args.length < 2) { msg(sender, "&7/" + label + " clear <player>"); return; }
        Player viewer = Bukkit.getPlayerExact(args[1]);
        if (viewer == null) { msg(sender, "&cPlayer not found."); return; }
        store.clear(viewer.getUniqueId());
        msg(sender, "&aCleared.");
    }

    private void list(CommandSender sender, String label, String[] args) {
        if (args.length < 2) { msg(sender, "&7/" + label + " list <player>"); return; }
        Player viewer = Bukkit.getPlayerExact(args[1]);
        if (viewer == null) { msg(sender, "&cPlayer not found."); return; }

        var keys = store.keys(viewer.getUniqueId());
        String last = store.getLastKey(viewer.getUniqueId()).orElse(null);
        msg(sender, keys.isEmpty() ? "&7No models." : "&aKeys: &f" + String.join(", ", keys) + (last != null ? " &7(last=&f" + last + "&7)" : ""));
    }

    private Location parseLocation(Player viewer, String[] args, int startIdx) {
        if (args.length > startIdx && args[startIdx].equalsIgnoreCase("here")) {
            return viewer.getLocation().clone();
        }
        if (args.length >= startIdx + 4) {
            World w = Bukkit.getWorld(args[startIdx]);
            if (w == null) return viewer.getLocation().clone();
            double x = parseDouble(args[startIdx + 1], viewer.getLocation().getX());
            double y = parseDouble(args[startIdx + 2], viewer.getLocation().getY());
            double z = parseDouble(args[startIdx + 3], viewer.getLocation().getZ());
            float yaw = args.length >= startIdx + 5 ? (float) parseDouble(args[startIdx + 4], viewer.getLocation().getYaw()) : viewer.getLocation().getYaw();
            float pitch = args.length >= startIdx + 6 ? (float) parseDouble(args[startIdx + 5], viewer.getLocation().getPitch()) : viewer.getLocation().getPitch();
            return new Location(w, x, y, z, yaw, pitch);
        }
        return viewer.getLocation().clone();
    }

    private static String autoKey() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static double parseDouble(String s, double def) { try { return Double.parseDouble(s); } catch (Exception e) { return def; } }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission("extramodel.admin")) return List.of();

        if (args.length == 1) return filter(args[0], List.of("spawn","move","anim","stop","despawn","clear","list","reload"));

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (args.length == 2 && !sub.equals("reload")) {
            return filter(args[1], Bukkit.getOnlinePlayers().stream().map(Player::getName).toList());
        }

        if (args.length == 3 && List.of("move","anim","stop","despawn").contains(sub)) {
            Player p = Bukkit.getPlayerExact(args[1]);
            if (p == null) return List.of("last");
            List<String> out = new ArrayList<>();
            out.add("last");
            out.addAll(store.keys(p.getUniqueId()));
            return filter(args[2], out);
        }

        if (sub.equals("spawn")) {
            if (args.length == 3) return List.of("<modelId>","<key>");
            if (args.length == 4) {
                List<String> c = new ArrayList<>();
                c.add("here");
                c.addAll(Bukkit.getWorlds().stream().map(World::getName).toList());
                return filter(args[3], c);
            }
        }
        if (sub.equals("anim")) {
            if (args.length == 4) return List.of("<animation>");
            if (args.length == 5) return filter(args[4], List.of("true","false"));
        }
        if (sub.equals("stop")) {
            if (args.length == 4) return List.of("<animation>");
            if (args.length == 5) return filter(args[4], List.of("true","false"));
        }
        return List.of();
    }

    private static List<String> filter(String prefix, List<String> options) {
        if (prefix == null || prefix.isEmpty()) return options;
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : options) if (o.toLowerCase(Locale.ROOT).startsWith(p)) out.add(o);
        return out;
    }
}
