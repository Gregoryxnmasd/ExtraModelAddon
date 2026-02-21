package com.extracraft;

import com.extracraft.commands.ExtraModelCommand;
import com.extracraft.me.ModelEngineBridge;
import com.extracraft.store.PlayerModelStore;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class ExtraModelAddon extends JavaPlugin {

    public static final String BUILD_ID = "2026020101";

    private ModelEngineBridge modelEngineBridge;
    private PlayerModelStore store;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.modelEngineBridge = new ModelEngineBridge(this);
        this.store = new PlayerModelStore(this, modelEngineBridge);

        getLogger().info("ExtraModelAddon enabled. Build=" + BUILD_ID);

        var cmd = getCommand("extramodel");
        if (cmd != null) {
            var exec = new ExtraModelCommand(this, store, modelEngineBridge);
            cmd.setExecutor(exec);
            cmd.setTabCompleter(exec);
        } else {
            getLogger().severe("Command 'extramodel' missing from plugin.yml!");
        }

        Bukkit.getPluginManager().registerEvents(store, this);

        getLogger().info("ModelEngine status: " + modelEngineBridge.statusLine());
    }

    @Override
    public void onDisable() {
        if (store != null) {
            store.clearAllPlayers();
        }
    }

    public String msgPrefix() {
        return getConfig().getString("messages.prefix", "&8[&bModels&8]&r ");
    }
}
