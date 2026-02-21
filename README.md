# ExtraModelAddon 1.0.4 (Build 20260130234649)

This build fixes the exact error you posted:

`NoSuchMethodException: ModeledEntityImpl.addModel(ActiveModelImpl, boolean)`

Cause: ModelEngine expects the API interface type:
`addModel(com.ticxo.modelengine.api.model.ActiveModel, boolean)`

Fix: this build loads the ActiveModel interface using ModelEngine's classloader and resolves:
`getMethod("addModel", ActiveModel.class, boolean.class)`.

Also restores:
- /extramodel anim
- /extramodel stop
