package com.extracraft.me;

public record SpawnedModel(
        Kind kind,
        Object base,
        Object modeledEntity,
        Object activeModel,
        String modelId
) {
    public enum Kind { DUMMY, CARRIER_ENTITY }
}
