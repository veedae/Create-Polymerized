package com.zurrtum.create.infrastructure.polymer.block;

import com.google.gson.JsonObject;

final class VeinCarrierModel {
    private VeinCarrierModel() {}

    static void apply(JsonObject vein, String crackModel) {
        // Multipart shares its first particle material across all states. An explicit variant
        // takes precedence for the two faceless carriers and leaves real veins on vanilla multipart.
        if (!vein.has("multipart") || vein.has("variants"))
            throw new IllegalStateException("Unexpected sculk vein blockstate format");
        JsonObject carrier = new JsonObject();
        carrier.addProperty("model", crackModel);
        JsonObject variants = new JsonObject();
        variants.add("down=false,up=false,north=false,south=false,west=false,east=false", carrier);
        vein.add("variants", variants);
    }
}
