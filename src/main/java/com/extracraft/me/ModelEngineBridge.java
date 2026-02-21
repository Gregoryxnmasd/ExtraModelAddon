package com.extracraft.me;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;

public final class ModelEngineBridge {

    private final JavaPlugin plugin;

    private Plugin mePlugin;
    private Class<?> meApiClass;
    private ClassLoader meCl;

    private Class<?> activeModelApiClass; // com.ticxo.modelengine.api.model.ActiveModel

    private Method mCreateActiveModel;
    private Method mCreateModeledEntityBE;
    private Method mCreateModeledEntityEntity;

    // ModeledEntity.addModel(ActiveModel, boolean)
    private Method mAddModel;

    // Animation
    private Method mGetAnimationHandler; // ActiveModel.getAnimationHandler()
    private Method mPlayAnimation;       // AnimationHandler.playAnimation(String,double,double,double,boolean)
    private Method mStopAnimation;       // AnimationHandler.stopAnimation(String)
    private Method mForceStopAnimation;  // AnimationHandler.forceStopAnimation(String)

    // Dummy (preferred)
    private Class<?> dummyClass;
    private Method dummyRegisterData;
    private Method dummySetDetectingPlayers;
    private Method dummySyncLocation;
    private Method dummySetForceViewing;
    private Method dummySetForceHidden;
    private Method dummySetRemoved;

    public ModelEngineBridge(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        clear();

        mePlugin = findModelEnginePlugin();
        if (mePlugin == null) return;
        if (!mePlugin.isEnabled()) return;

        try {
            meCl = mePlugin.getClass().getClassLoader();

            meApiClass = findSuperclassByName(mePlugin.getClass(), "com.ticxo.modelengine.api.ModelEngineAPI");
            if (meApiClass == null) {
                plugin.getLogger().warning("ModelEngineBridge: ModelEngineAPI not found in superclass chain: " + mePlugin.getClass().getName());
                return;
            }

            // Load API interfaces via ModelEngine classloader
            activeModelApiClass = Class.forName("com.ticxo.modelengine.api.model.ActiveModel", true, meCl);
            Class<?> animationHandlerApi = Class.forName("com.ticxo.modelengine.api.animation.handler.AnimationHandler", true, meCl);

            // Resolve API static methods
            mCreateActiveModel = meApiClass.getMethod("createActiveModel", String.class);
            mCreateModeledEntityBE = findStaticByNameAndParamTypeName(meApiClass, "createModeledEntity", "com.ticxo.modelengine.api.entity.BaseEntity");
            mCreateModeledEntityEntity = findStaticByParams(meApiClass, "createModeledEntity", Entity.class).orElse(null);

            // Resolve AnimationHandler methods (interface, stable)
            mPlayAnimation = animationHandlerApi.getMethod("playAnimation", String.class, double.class, double.class, double.class, boolean.class);
            mStopAnimation = animationHandlerApi.getMethod("stopAnimation", String.class);
            mForceStopAnimation = animationHandlerApi.getMethod("forceStopAnimation", String.class);

            // Try Dummy
            try {
                dummyClass = Class.forName("com.ticxo.modelengine.api.entity.Dummy", true, meCl);
                dummyRegisterData = findMethod(dummyClass, "registerData").orElse(null);
                dummySetDetectingPlayers = findMethod(dummyClass, "setDetectingPlayers", boolean.class).orElse(null);
                dummySyncLocation = findMethod(dummyClass, "syncLocation", Location.class).orElse(null);
                dummySetForceViewing = findMethod(dummyClass, "setForceViewing", Player.class, boolean.class).orElse(null);
                dummySetForceHidden = findMethod(dummyClass, "setForceHidden", Player.class, boolean.class).orElse(null);
                dummySetRemoved = findMethod(dummyClass, "setRemoved", boolean.class).orElse(null);
            } catch (Throwable ignored) {
                dummyClass = null;
            }

        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "ModelEngineBridge: reload failed", t);
            clear();
        }
    }

    public boolean isReady() {
        return mePlugin != null && mePlugin.isEnabled()
                && meApiClass != null
                && activeModelApiClass != null
                && mCreateActiveModel != null
                && (mCreateModeledEntityBE != null || mCreateModeledEntityEntity != null);
    }

    public String statusLine() {
        String found = (mePlugin == null ? "NO" : "YES(" + mePlugin.getName() + ")");
        String enabled = (mePlugin != null && mePlugin.isEnabled()) ? "YES" : "NO";
        String api = (meApiClass != null ? "YES" : "NO");
        String active = (activeModelApiClass != null ? "YES" : "NO");
        String be = (mCreateModeledEntityBE != null ? "YES" : "NO");
        String ent = (mCreateModeledEntityEntity != null ? "YES" : "NO");
        String dummy = (dummyClass != null ? "YES" : "NO");
        return "found=" + found + " enabled=" + enabled + " api=" + api + " activeModel=" + active + " createBE=" + be + " createEntity=" + ent + " dummy=" + dummy;
    }

    public Optional<SpawnedModel> spawnForPlayer(Player viewer, String modelId, Location location) {
        if (!isReady()) return Optional.empty();

        if (dummyClass != null && mCreateModeledEntityBE != null) {
            Optional<SpawnedModel> viaDummy = spawnViaDummy(viewer, modelId, location);
            if (viaDummy.isPresent()) return viaDummy;
        }

        if (mCreateModeledEntityEntity != null) {
            return spawnViaCarrier(viewer, modelId, location);
        }

        return Optional.empty();
    }

    public boolean move(SpawnedModel sm, Location loc) {
        if (sm == null) return false;
        try {
            if (sm.kind() == SpawnedModel.Kind.DUMMY) {
                if (dummySyncLocation != null) dummySyncLocation.invoke(sm.base(), loc);
                return true;
            }
            if (sm.kind() == SpawnedModel.Kind.CARRIER_ENTITY) {
                ((Entity) sm.base()).teleport(loc);
                return true;
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "ModelEngineBridge: move failed", t);
        }
        return false;
    }

    public boolean playAnimation(SpawnedModel sm, String animation, boolean loop, double speed, double fadeIn, double fadeOut) {
        if (sm == null || sm.activeModel() == null) return false;
        try {
            Object activeModel = sm.activeModel();

            if (mGetAnimationHandler == null) {
                mGetAnimationHandler = activeModel.getClass().getMethod("getAnimationHandler");
            }
            Object handler = mGetAnimationHandler.invoke(activeModel);
            if (handler == null) return false;

            mPlayAnimation.invoke(handler, animation, fadeIn, fadeOut, speed, loop);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "ModelEngineBridge: playAnimation failed", t);
            return false;
        }
    }

    public boolean stopAnimation(SpawnedModel sm, String animation, boolean force) {
        if (sm == null || sm.activeModel() == null) return false;
        try {
            Object activeModel = sm.activeModel();
            if (mGetAnimationHandler == null) mGetAnimationHandler = activeModel.getClass().getMethod("getAnimationHandler");
            Object handler = mGetAnimationHandler.invoke(activeModel);
            if (handler == null) return false;

            if (force) mForceStopAnimation.invoke(handler, animation);
            else mStopAnimation.invoke(handler, animation);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "ModelEngineBridge: stopAnimation failed", t);
            return false;
        }
    }

    public boolean despawn(SpawnedModel sm) {
        if (sm == null) return false;
        try {
            if (sm.kind() == SpawnedModel.Kind.DUMMY) {
                if (dummySetRemoved != null) dummySetRemoved.invoke(sm.base(), true);
                return true;
            }
            if (sm.kind() == SpawnedModel.Kind.CARRIER_ENTITY) {
                ((Entity) sm.base()).remove();
                return true;
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "ModelEngineBridge: despawn failed", t);
        }
        return false;
    }

    public void hideFromJoiner(SpawnedModel sm, Player joiner, JavaPlugin ownerPlugin) {
        if (sm == null || joiner == null) return;
        try {
            if (sm.kind() == SpawnedModel.Kind.DUMMY) {
                if (dummySetForceHidden != null) dummySetForceHidden.invoke(sm.base(), joiner, true);
            } else if (sm.kind() == SpawnedModel.Kind.CARRIER_ENTITY) {
                joiner.hideEntity(ownerPlugin, (Entity) sm.base());
            }
        } catch (Throwable ignored) {}
    }

    // ---- internals ----

    private Optional<SpawnedModel> spawnViaDummy(Player viewer, String modelId, Location location) {
        try {
            Object dummy = newDummyInstance();
            if (dummy == null) return Optional.empty();

            if (dummyRegisterData != null) dummyRegisterData.invoke(dummy);
            if (dummySetDetectingPlayers != null) dummySetDetectingPlayers.invoke(dummy, false);
            if (dummySyncLocation != null) dummySyncLocation.invoke(dummy, location);

            if (dummySetForceViewing != null) dummySetForceViewing.invoke(dummy, viewer, true);
            if (dummySetForceHidden != null) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!p.getUniqueId().equals(viewer.getUniqueId())) {
                        dummySetForceHidden.invoke(dummy, p, true);
                    }
                }
                // Defensive: ensure viewer is never flagged hidden.
                try { dummySetForceHidden.invoke(dummy, viewer, false); } catch (Throwable ignored) {}
            }

            Object modeledEntity = mCreateModeledEntityBE.invoke(null, dummy);
            Object activeModel = mCreateActiveModel.invoke(null, modelId);

            attachModel(modeledEntity, activeModel);

            // Defensive ordering: re-apply per-viewer visibility next tick (avoids tracking race).
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    if (dummySyncLocation != null) dummySyncLocation.invoke(dummy, location);
                    if (dummySetForceViewing != null) dummySetForceViewing.invoke(dummy, viewer, true);
                    if (dummySetForceHidden != null) dummySetForceHidden.invoke(dummy, viewer, false);
                } catch (Throwable ignored) {}
            });

            return Optional.of(new SpawnedModel(SpawnedModel.Kind.DUMMY, dummy, modeledEntity, activeModel, modelId));
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "ModelEngineBridge: spawnViaDummy failed (fallback may be used)", t);
            return Optional.empty();
        }
    }

    private Optional<SpawnedModel> spawnViaCarrier(Player viewer, String modelId, Location location) {
        try {
            World w = location.getWorld();
            if (w == null) return Optional.empty();

            ArmorStand carrier = w.spawn(location, ArmorStand.class, as -> {
                as.setInvisible(true);
                as.setMarker(true);
                as.setGravity(false);
                as.setSilent(true);
                as.setInvulnerable(true);
                as.setCollidable(false);
                as.setPersistent(false);
            });

            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getUniqueId().equals(viewer.getUniqueId())) p.showEntity(plugin, carrier);
                else p.hideEntity(plugin, carrier);
            }

            // Defensive: re-apply visibility shortly after spawn (avoids tracking/hide-show races).
            Bukkit.getScheduler().runTask(plugin, () -> applyCarrierVisibility(carrier, viewer));
            Bukkit.getScheduler().runTaskLater(plugin, () -> applyCarrierVisibility(carrier, viewer), 2L);
            Bukkit.getScheduler().runTaskLater(plugin, () -> applyCarrierVisibility(carrier, viewer), 10L);

            Object modeledEntity = mCreateModeledEntityEntity.invoke(null, carrier);
            Object activeModel = mCreateActiveModel.invoke(null, modelId);

            attachModel(modeledEntity, activeModel);

            return Optional.of(new SpawnedModel(SpawnedModel.Kind.CARRIER_ENTITY, carrier, modeledEntity, activeModel, modelId));
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "ModelEngineBridge: spawnViaCarrier failed", t);
            return Optional.empty();
        }
    }

    private void applyCarrierVisibility(Entity carrier, Player viewer) {
        try {
            UUID viewerId = viewer.getUniqueId();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getUniqueId().equals(viewerId)) {
                    p.showEntity(plugin, carrier);
                } else {
                    p.hideEntity(plugin, carrier);
                }
            }

            // Extra safety: if Paper reports viewer can't see, re-show and warn once.
            try {
                if (!viewer.canSee(carrier)) {
                    viewer.showEntity(plugin, carrier);
                    plugin.getLogger().warning("ModelEngineBridge: viewer can't see carrier after spawn (re-show applied). viewer=" + viewer.getName());
                }
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
    }

    private void attachModel(Object modeledEntity, Object activeModel) throws Exception {
        // Correct signature on ME R4.0.9: addModel(com.ticxo.modelengine.api.model.ActiveModel, boolean)
        if (mAddModel == null) {
            try {
                mAddModel = modeledEntity.getClass().getMethod("addModel", activeModelApiClass, boolean.class);
            } catch (NoSuchMethodException ignored) {
                for (Method m : modeledEntity.getClass().getMethods()) {
                    if (!m.getName().equals("addModel")) continue;
                    Class<?>[] p = m.getParameterTypes();
                    if (p.length == 2 && (p[1] == boolean.class || p[1] == Boolean.class) && p[0].isInstance(activeModel)) {
                        mAddModel = m;
                        break;
                    }
                }
            }
        }
        if (mAddModel == null) throw new NoSuchMethodException(modeledEntity.getClass().getName() + ".addModel(ActiveModel,boolean)");
        mAddModel.invoke(modeledEntity, activeModel, true);
    }

    private Object newDummyInstance() {
        try {
            Constructor<?> ctor = dummyClass.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (Throwable t) {
            return null;
        }
    }

    private void clear() {
        mePlugin = null;
        meApiClass = null;
        meCl = null;

        activeModelApiClass = null;

        mCreateActiveModel = null;
        mCreateModeledEntityBE = null;
        mCreateModeledEntityEntity = null;

        mAddModel = null;

        mGetAnimationHandler = null;
        mPlayAnimation = null;
        mStopAnimation = null;
        mForceStopAnimation = null;

        dummyClass = null;
        dummyRegisterData = null;
        dummySetDetectingPlayers = null;
        dummySyncLocation = null;
        dummySetForceViewing = null;
        dummySetForceHidden = null;
        dummySetRemoved = null;
    }

    private Plugin findModelEnginePlugin() {
        Plugin p = Bukkit.getPluginManager().getPlugin("ModelEngine");
        if (p != null) return p;

        for (Plugin pl : Bukkit.getPluginManager().getPlugins()) {
            try {
                String main = pl.getDescription().getMain();
                if ("com.ticxo.modelengine.core.ModelEngine".equals(main)) return pl;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Class<?> findSuperclassByName(Class<?> start, String wanted) {
        Class<?> c = start;
        while (c != null) {
            if (c.getName().equals(wanted)) return c;
            c = c.getSuperclass();
        }
        return null;
    }

    private static Optional<Method> findMethod(Class<?> c, String name, Class<?>... params) {
        try {
            return Optional.of(c.getMethod(name, params));
        } catch (NoSuchMethodException e) {
            return Optional.empty();
        }
    }

    private static Optional<Method> findStaticByParams(Class<?> c, String name, Class<?>... params) {
        try {
            Method m = c.getMethod(name, params);
            if ((m.getModifiers() & java.lang.reflect.Modifier.STATIC) == 0) return Optional.empty();
            return Optional.of(m);
        } catch (NoSuchMethodException e) {
            return Optional.empty();
        }
    }

    private static Method findStaticByNameAndParamTypeName(Class<?> c, String name, String param0TypeName) {
        for (Method m : c.getMethods()) {
            if (!m.getName().equals(name)) continue;
            if ((m.getModifiers() & java.lang.reflect.Modifier.STATIC) == 0) continue;
            if (m.getParameterCount() != 1) continue;
            if (m.getParameterTypes()[0].getName().equals(param0TypeName)) return m;
        }
        return null;
    }
}
