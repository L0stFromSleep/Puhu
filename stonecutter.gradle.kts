plugins {
    id("dev.kikugie.stonecutter")
    // Loaded here, not only per module, so both plugins share one classloader: applied separately
    // they land in different ones and architectury's transform task fails casting loom's extension.
    id("architectury-plugin") apply false
    id("dev.architectury.loom") apply false
}

stonecutter active "1.21.1"

allprojects {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases")
        maven("https://maven.architectury.dev/")
        maven("https://maven.minecraftforge.net/")
        maven("https://api.modrinth.com/maven")
        mavenCentral()
    }
}
