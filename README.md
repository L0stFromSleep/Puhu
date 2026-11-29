# Puhu

Puhu scales the world around the player instead of the player around the world. Shrink down and
blocks chisel into a sub-grid you build and mine in, cell by cell. Grow up and blocks swell into a
supergrid of giant blocks, up to 16x16x16, that you build and mine the same way at your own size.
Both grids render, collide, path-find and light like normal Minecraft at every step.

This document is for other mod authors: how the multi-loader build is laid out, how to add Puhu as
a build dependency, how to call it as a library, and the `/puhu` commands it ships for players and
admins. For what the mod does in game, see the mod description; this is the technical reference.

Mod id `puhu`, Java package root `net.lostfromsleep.puhu`.

## Build targets

The project is built with [Architectury](https://docs.architectury.dev/) (one `common` module,
one module per loader) and [Stonecutter](https://stonecutter.kikugie.dev/) (one *node* per
Minecraft version inside each loader *branch*), so a Gradle project path is
`:<loader>:<minecraft version>`.

| Minecraft | Fabric | Forge | NeoForge |
|---|---|---|---|
| 1.21.1 | verified (server + client) | - | verified |
| 1.21 | verified | - | verified |
| 1.20.4 | verified | builds | starts clean |
| 1.20.1 | verified | verified | - |
| 1.19.4 | verified | builds | - |
| 1.19.2 | verified | verified | - |

"verified" means the jar builds and a dev server starts with every mixin applied and the
blockstate-light, game-rule and command checks passing. Fabric 1.21.1 is additionally checked on a
real client. "builds" means the jar builds but the dev run was not got working here.

Which loaders exist per version is upstream's choice, not a gap here:

- **Forge 1.21.1 does not exist here.** Architectury API has no Forge build after the 1.20.x line:
  `dev.architectury:architectury-forge` stops at `10.1.20`, and `architectury-forge:13.0.6` is a
  404. On 1.21.1 the Forge-family target is NeoForge.
- **NeoForge 1.20.1 and earlier do not exist here.** NeoForge only took its own package namespace
  from 1.20.2; its 1.20.1 build is a Forge fork on `net.minecraftforge.*`, which the Forge branch
  already compiles against and which NeoForge 1.20.1 loads. Below 1.20.2 the Forge-family target
  is Forge.
- **1.16.5 is not viable.** Forge 36 pins it to Java 8, and the shared source uses records,
  pattern-matching `instanceof` and `var` throughout. Stonecutter preprocesses APIs, not syntax, so
  supporting it would mean rewriting the whole codebase to Java 8 and keeping it that way for every
  other version.

Both unused nodes keep their `gradle.properties` with verified pins, so each is one line in
`settings.gradle` if that ever changes.

Build one target with `./gradlew :neoforge:1.21.1:build`; the jar lands in
`<loader>/versions/<version>/build/libs/puhu-<loader>-<version>-<mod_version>.jar`.

Notes on the toolchain, since the pinned versions are load-bearing:

- Gradle **9.9.3** and JDK **21**. Architectury Loom 1.17 needs Gradle 9; Stonecutter 0.10 needs
  JVM 25, so Stonecutter is pinned to **0.9.8**, the newest that runs on JDK 21.
- The root build script is `stonecutter.gradle.kts`, **not** `build.gradle` - Stonecutter replaces
  the root build script, so a `build.gradle` at the root is ignored. Shared repositories therefore
  live in `allprojects { }` in `stonecutter.gradle.kts`.
- `architectury-plugin` and `dev.architectury.loom` are declared in that root script with
  `apply false`. Applied only per module they land in separate classloaders and architectury's
  transform task dies casting loom's extension.
- The `common` module deliberately has no `group` or `version`: setting either makes Gradle resolve
  the loader modules' `transformProduction*` dependencies variant-aware, and they stop matching.
- `dev.architectury:architectury` (the common artifact) is **compile-only**. It carries the same
  implementation classes as `architectury-fabric`/`-neoforge`, and both on one classpath means
  interface and implementation load from different jars.
- Forge bundles MixinExtras itself (`include`), since Fabric and NeoForge ship it and Forge does
  not. Adding it as a runtime library *as well* splits the package across two JPMS modules.

## What differs on older versions

The shared source compiles on all three Minecraft versions, mostly by using the older form
everywhere rather than branching. Where that was not possible, Stonecutter conditionals sit at the few signatures that
actually changed: block codecs, block entity and `SavedData` save/load, the `PathType` rename,
`playerWillDestroy`'s return, `isPathfindable`'s parameters, and the chunk-mesh buffer API, which
`Meshes` keeps in one place.

Most of the 1.19.2 delta is the 1.20 boundary - `Entity.level` became a method, `BlockPos.containing`
replaced a constructor, `sendSuccess` started taking a supplier, blocks lost their `Material`, JOML
replaced `com.mojang.math`, and the block registry moved to `BuiltInRegistries`. `Compat` holds
those as one-line bridges rather than scattering conditionals.

Three are real behaviour differences rather than renames, and all are documented at the code:

- **1.20.1 has no scale attribute**, so there is no vanilla way to resize an entity. The attribute
  backend reports a range of exactly 1 and does nothing; scaling on 1.20.1 needs Pehkui. On 1.21.1
  the vanilla attribute still works as a fallback.
- **1.20.1 and older have no `PathfindingContext`** and no shared path-type cache, so the mixin
  that switches that cache off for a scaled region applies to nothing there.
- **1.19.2 has no `canCutCorner` and no fabric-api model-loading API.** The first is a small
  predicate, inlined with vanilla's own rule; the second is replaced by a `BlockModelShaper` mixin
  that swaps the giant models after the cache is built.

## Module layout

```
common/      every loader-agnostic class, the renderers, assets, mixins, the access widener
fabric/      Fabric entry point + platform implementations + the Fabric baked model
neoforge/    NeoForge entry point + platform implementations + the NeoForge baked model
forge/       Forge entry point + platform implementations
```

`Puhu.init()` in `common` is the single entry point; each loader module's entry class only calls
it, so start-up order is identical everywhere.

### Platform services

Four things have no Architectury counterpart and are resolved per loader through
`net.lostfromsleep.puhu.platform.PuhuPlatform` (Architectury's `@ExpectPlatform`). Everything else
- registries, events, networking, commands, config folder, mod-loaded checks - goes through
Architectury directly.

| Service | NeoForge | Fabric | Forge |
|---|---|---|---|
| `giantPart` / `miniReplica` block | Subclass using NeoForge block extensions | Plain block; the `core.giant` mixins answer instead | Plain block; same mixins |
| `postBlockBreak` | `BlockEvent.BreakEvent` per block a scaled swing removes, so protection mods see them | `PlayerBlockBreakEvents.BEFORE` | Not implemented - breaks go ahead unseen |
| `onChunkSentToPlayer` | `ChunkWatchEvent.Sent` | `PlayerChunkSender` mixin (`ChunkMap` on 1.20.1) | Not implemented - clients then learn grids from per-change updates only, so grids that existed before a player arrived stay invisible until they change |
| `quads` / `particleIcon` | Asked per render layer with model data | Vanilla model, matched against the state's own chunk layer | As Fabric |
| world-render pass, block outline | `RenderLevelStageEvent`, `RenderHighlightEvent` | `WorldRenderEvents` | Not implemented - Forge draws no sub-grid or giant geometry yet |

What a block can only answer *per position* - mob path type, blast resistance, and the sound and
particles of a break - is a NeoForge block extension. Fabric and Forge get the same answers from
three small mixins in `core.giant` at the vanilla call sites, so a giant glass part paths, resists
and breaks as glass on every loader.

The renderers themselves are shared. `MiniReplicaSectionRenderer`, `ScaledBuildHighlight` and the
giant geometry in `GiantSlices` live in `common/` against `LevelRenderPass`, a small interface each
loader adapts its own render event to. Only the baked-model wrapper differs: NeoForge carries the
giant and position to bake time as `ModelData`, while Fabric's renderer API hands the position
straight to `emitBlockQuads`, and a per-quad `BlendMode` puts each part in the giant's own render
layer.

### What changed to make the code portable

- **Giant light is in the blockstate.** `GiantPartBlock` gained a `light` property (0-15) set when
  each part is placed, so vanilla lights, saves and syncs it. This replaces NeoForge's
  `AuxiliaryLightManager` and removed `Giants.relight` entirely - the client no longer needs a
  separate light sync at all.
- **The giant index is level-wide `SavedData`**, grouped by chunk, instead of a NeoForge chunk
  attachment.
- **Per-entity state rides a mixin** (`EntityScaleStateMixin` implementing `ScaleHolder`) instead
  of NeoForge entity attachments, and the same holder provides the persistent tag that replaced
  `Entity#getPersistentData()`.
- **Config is `config/puhu.properties`**, a plain commented key/value file, because
  `ModConfigSpec` is NeoForge-only. Keys and defaults are unchanged (see the table at the end).

## Adding Puhu to your build

Puhu isn't published to a public Maven repository yet. Build and publish it to your own machine's
local repository, then depend on that from your mod project.

**1. In the Puhu repo**, publish the target you need, and its sources, to `~/.m2`:

```bash
./gradlew :neoforge:1.21.1:publishToMavenLocal
```

This produces `net.lostfromsleep.puhu:puhu-neoforge-1.21.1:<mod_version>` (see `mod_version` in the
root `gradle.properties`) with a sources jar, so your IDE gets javadoc and navigation too.

**2. In your own mod's `build.gradle`**, add `mavenLocal()` to the repositories and depend on the
artifact:

```groovy
repositories {
    mavenLocal()
}

dependencies {
    implementation "net.neoforged:neoforge:${neo_version}"

    // compileOnly if your mod works without Puhu installed and only calls its API when present;
    // modImplementation / implementation if your mod requires Puhu at runtime too.
    compileOnly "net.lostfromsleep.puhu:puhu-neoforge-1.21.1:${puhu_version}"

    // So Puhu's own classes (and its block registries) are present in your dev run.
    runtimeOnly "net.lostfromsleep.puhu:puhu-neoforge-1.21.1:${puhu_version}"
}
```

Add `puhu_version=<the version you published>` to your `gradle.properties`. Puhu requires
Architectury API at runtime, so your dev run needs that too.

**3. Declare the dependency in your own `META-INF/neoforge.mods.toml`**, the same way Puhu itself
declares its own optional dependency on Pehkui:

```toml
[[dependencies.'yourmodid']]
    modId = "puhu"
    type = "optional"   # or "required" if your mod can't run without it
    versionRange = "[0.1,)"
    ordering = "AFTER"
    side = "BOTH"
```

If your dependency is optional, guard every call into Puhu's classes behind
`ModList.get().isLoaded("puhu")` - or, if your own mod is multi-loader,
`dev.architectury.platform.Platform.isModLoaded("puhu")` - so your mod still loads without it.

On Fabric the equivalent goes in your `fabric.mod.json`:

```json
"suggests": { "puhu": "*" }
```

## Using it as a library

Everything meant for other mods lives under `net.lostfromsleep.puhu.api`. Those classes are the
stable surface; everything else in the mod is free to change between versions. Each one is a
static facade over the system it fronts, documented in full on the class itself - the summaries
below are a map of what's there, not a replacement for reading the javadoc once you're using one.

### `ScaleAPI` - resizing any entity

The core of the mod: moving an entity's size through whichever backend is active (Pehkui if
installed and enabled, otherwise vanilla's scale attribute). Every reason to resize something is a
**source** - your own id plus a factor - and an entity's final scale is every source multiplied
together, so your ability and Puhu's own grids never fight each other.

```java
ResourceLocation GIANT_FORM = ResourceLocation.fromNamespaceAndPath("yourmod", "giant_form");

// Triple the player's size over 20 ticks.
ScaleAPI.setSource(player, GIANT_FORM, 3.0f, 20);

// Later, let them go back to whatever their other sources leave them at.
ScaleAPI.clearSource(player, GIANT_FORM, 20);

// Read it back.
float current = ScaleAPI.getCurrent(player);
float target = ScaleAPI.getTarget(player);
String backend = ScaleAPI.backendName(); // "pehkui" or "attribute"
```

`ScaleAPI.registerZone(ScaleZone)` adds a place in the world that resizes whoever stands in it,
exactly like Puhu's own mini-replica and giant-block zones. Implement `ScaleZone`: `id()` names your
source, `check(entity, held)` returns a `ScaleZone.Hold` (the scale to hold them at, and an optional
minimum step height) or `null` when the zone doesn't claim that entity. A zone below 1.0 only ever
shrinks; one above 1.0 only ever grows; and a player is only ever grown into a space proven to fit.

`ScaleAPI.stackOnZones(source)` marks one of your sources so it keeps applying on top of a zone
instead of being absorbed by it - use it for something that should still affect size while a player
is held by a mini replica or giant block, the way Puhu's own `/puhu scale set` command does.

### `ReplicaAPI` - the sub-grid, for a mod that wants tiny structures of its own

A **carrier** is one real block holding an edge³ grid of its own cells (each a `BlockState`).
Carriers render through Puhu's own renderer, collide as their shrunk shape, and are what a shrunk
player builds and mines into automatically - this API lets you make one yourself without a player
ever shrinking at all (a doll's house, a diorama, a miniature puzzle board).

```java
// A 16-edge carrier (4096 cells) at pos, uniformly showing the look of whatever block you pass in.
MiniReplicaBlockEntity carrier = ReplicaAPI.createFilled(serverLevel, pos, 16, Blocks.STONE.defaultBlockState());

// Or start empty and fill it in yourself.
MiniReplicaBlockEntity blank = ReplicaAPI.createEmpty(serverLevel, pos, 32);

// Check what's there.
boolean isOne = ReplicaAPI.isReplica(level, pos);
MiniReplicaBlockEntity existing = ReplicaAPI.getCarrier(level, pos);
```

Once you have a carrier, keep editing it with its own public methods - `cells()`, `editCells(...)`,
`upsample(...)` - the same ones Puhu's own mining and building code uses.

### `GiantAPI` - the supergrid counterpart

A **giant** is one block state blown up to cover a size³ cube of real blocks (size is 2, 4, 8 or
16), aligned to its own lattice the same way a sub-grid cell is. Each real block of the cube is a
*part*: it collides, mines and sounds as its share of the giant's own block, and draws as its
share of the giant's model through the vanilla chunk renderer.

```java
if (GiantAPI.canBeGiant(state) && GiantAPI.isValidSize(8)) {
    int placed = GiantAPI.place(serverLevel, pos, 8, state); // fills whatever in the cube can be replaced
}

GiantAPI.Info info = GiantAPI.find(level, pos); // null if pos isn't part of a giant
if (info != null) {
    System.out.println(info.state() + " at " + info.origin() + ", " + info.size() + "^3");
}

GiantAPI.remove(serverLevel, pos); // removes the whole giant pos is part of; nothing drops
```

A giant of a full cube (stone, dirt, glass...) can lose single parts and stays itself; any other
giant (stairs, fences, flowers...) breaks whole the moment any one part goes. `place` throws
`IllegalArgumentException` for a size `isValidSize` rejects or a state `canBeGiant` rejects, so
validate first if you're taking size or a block from user input. The overload that takes a
`Predicate<BlockPos>` lets you decide which spots of the cube the giant may take, if you want
something other than "replace anything replaceable."

### `ScaledBuildingAPI` - what grid size a player is currently on

```java
int cellsPerEdge = ScaledBuildingAPI.edgeFor(player);      // > 0 while shrunk, else 0
int blocksPerEdge = ScaledBuildingAPI.giantSizeFor(player); // > 0 while grown, else 0
```

Both are 0 at ordinary size, when the player builds and mines as vanilla does.

### What's *not* under `api/`

Everything else - `MiniReplicaBlockEntity`, `ReplicaCells`, the `giant` package, the mixins, the
renderer - is public Java but not a stability promise the way `api/` is. `ReplicaAPI` and
`GiantAPI` hand you concrete objects (`MiniReplicaBlockEntity`, block states) you can keep calling
directly, which is intentional; just expect their shape to be freer to change across versions than
the `api` package itself.

## Commands

Everything the mod can do is reachable under `/puhu`, independent of actually shrinking or growing
through gameplay. Subcommands default to acting on the command's own executor; a `target` branch
is also provided for anyone who needs to query or set another entity's scale.

| Command | Permission | What it does |
|---|---|---|
| `/puhu scale backend` | everyone | Reports which scale backend is active (`pehkui` or `attribute`). |
| `/puhu scale get` | everyone | Reports your own current/target scale and sources. |
| `/puhu scale get target <targets>` | level 2 | Same, for another entity or selector. |
| `/puhu scale set <factor> [<ticks>]` | level 2 | Sets your own scale through the command source, over `ticks` (default 0, instant). |
| `/puhu scale set target <targets> <factor> [<ticks>]` | level 2 | Same, for other entities. |
| `/puhu scale reset [<ticks>]` | level 2 | Clears the command source from yourself. |
| `/puhu scale reset target <targets> [<ticks>]` | level 2 | Same, for other entities. |
| `/puhu replica info` | everyone | Reports the mini replica carrier you're looking at: edge, 1/N scale, filled cells, editable or locked. |
| `/puhu replica create <edge>` | level 2 | Turns the block you're looking at into a carrier, filled with its own look at the given edge. |
| `/puhu giant info` | everyone | Reports the giant block you're looking at: its block, origin corner, size. |
| `/puhu giant grow <size>` | level 2 | Grows the block you're looking at to fill a `size`³ lattice cube around it. |
| `/puhu giant place <size> <block>` | level 2 | Places a new giant of `block` at `size`, centred on where you're looking. |
| `/puhu giant remove` | level 2 | Removes the whole giant you're looking at. Nothing drops. |

`<factor>` accepts 0.0001 to 100000. `<size>` for giant commands accepts 2, 4, 8 or 16. `<edge>` for
`replica create` accepts 2 to 256 (also capped by the `scaledBuildingMaxEdge` config option).
`<targets>` is a normal entity selector argument (`@s`, `@p`, a player name, `@e[type=...]`, ...).
Permission level 2 is the vanilla "gamemaster" level (ops by default); commands without that
requirement work for any player.

## Game rules

Whether a scaled player's break/place size follows their own scale is a per-world `/gamerule`,
not server config, so it can be toggled per world without a restart:

| Rule | Default | Meaning |
|---|---|---|
| `puhuScaledBuilding` | `true` | Whether a shrunk player places/mines at cell scale instead of full-size blocks. |
| `puhuGiantBuilding` | `true` | Whether a grown player places/mines at giant-block scale instead of full-size blocks. |

```
/gamerule puhuScaledBuilding false
/gamerule puhuGiantBuilding false
```

With a rule off, a scaled player of that kind places and mines full-size blocks as vanilla does,
regardless of their own scale.

## Config reference

Server-owned config (`config/puhu.properties`), useful to know if your mod interacts with Puhu's
grids. The file is written on first launch with a comment and the default above every key; delete a
line to restore its default:

| Key | Default | Meaning |
|---|---|---|
| `scaleUsePehkui` | `true` | Use Pehkui as the scale backend when it's installed; vanilla's scale attribute otherwise. |
| `scaleTransitionTicks` | `20` | How long a zone-triggered shrink or grow takes. |
| `miniReplicaShrinksPlayers` | `true` | Whether standing on a mini replica shrinks a player to its scale. |
| `giantBlocksGrowPlayers` | `true` | Whether standing on a giant block grows a player to its scale. |
| `scaledBuildingMaxEdge` | `256` | Finest cell grid a shrunk player builds in (cells per block edge). |
| `giantBuildingThreshold` | `1.5` | How big (as a multiple of full size) a player must be to build/mine at giant scale. |
| `giantBuildingMaxSize` | `16` | Biggest giant block a grown player places (blocks per edge). |
| `scaledMobPathfinding` | `true` | Whether shrunk/grown mobs plan paths on their own scale's lattice. |
| `scaledPathfindingThreshold` | `0.75` | How small (fraction of full size) a mob must be to path-find at its own scale. |
| `grownPathfindingThreshold` | `1.5` | How big (multiple of full size) a mob must be to path-find at its own scale. |
| `grownPathfindingMaxUnit` | `16` | Coarsest lattice a grown mob plans on (blocks per edge). |
