package net.lostfromsleep.puhu;

import net.minecraft.resources.ResourceLocation;

/** {@code ResourceLocation} gained a factory in 1.20.5 and lost its public constructor. */
public final class Ids {

    private Ids() {
    }

    public static ResourceLocation of(String namespace, String path) {
        //? if >=1.20.5 {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
        //?} else
        /*return new ResourceLocation(namespace, path);*/
    }

    public static ResourceLocation puhu(String path) {
        return of(Puhu.MOD_ID, path);
    }
}
