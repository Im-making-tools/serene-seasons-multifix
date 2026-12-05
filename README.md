# Serene Seasons Multifix

This multifix mod for **Minecraft 1.21.1 on NeoForge** just mashes up multiple other mods for Serene Seasons to look good with Distant Horizons + sprincles a bit of its own ideas.

A Serene Seasons add-on . It refreshes chunk snow and ice when terrain loads or the season changes, can hide deciduous leaves in late autumn and winter, and updates visible Distant Horizons terrain without regenerating it.

![Minecraft landscape switching from summer to winter and back](media/demo.gif)

[Watch the original MP4](media/demo.mp4). This real-time clip running with Turbo for Distant Horizons.

For **fabric** see [Serene Seasons X Distant Horizons](https://modrinth.com/mod/serene-seasons-x-distant-horizons)

This mod also implements tree leave visibility in config just like in [Serene Seasons Better Winter](https://modrinth.com/mod/serene-seasons-better-winter)

## How distant snow updates

Multifix reuses Distant Horizons’ saved terrain columns: compressed stacks of blocks with biome and lighting data. When building a mesh, it reads each column from the top down and uses the biome and current season to decide whether to draw a white top face or cap exposed water with ice. Those decisions are temporary mesh-building flags, not extra snow or ice metadata saved in the LOD database.

The client rebuilds visible meshes in batches from those same columns. It doesn’t need to regenerate terrain or wait for the server to update the actual snow and ice blocks.

## Installation

- **Required:** Minecraft 1.21.1, NeoForge 21.1.113 or newer in the 21.1 series, and Serene Seasons 10.1.0 or newer for this Minecraft version (plus its GlitchCore dependency).
- **Singleplayer:** Install the mod in your client. The integrated server handles chunk updates.
- **Multiplayer:** Install it on the server for real snow, ice, and server-side leaf rules, and on clients for leaf rendering and Distant Horizons updates.
- Distant Horizons is optional. Without it, the regular chunk and leaf features still work.

## Supported integrations

| Mod | What Multifix supports |
| --- | --- |
| Serene Seasons | Required. Drives the seasonal refresh; tested with 10.1.0.9. |
| Distant Horizons | The 3.3 series, tested with 3.3.3. Refreshes visible LOD colors, snow, ice, and leaf visibility. |
| Turbo for Distant Horizons | Optional; tested with 1.6.0 alongside DH 3.3.3. Supports seasonal refreshes of Turbo-rendered LODs. |
| Snow Real Magic | The 12.x series, tested with 12.2.8. Uses snowy variants where the mod allows them. |
| Immersive Snow Reloaded | Tested with 1.2.6. Multifix handles its chunk snow/ice processing by default to avoid unsafe chunk loads. |
| Snow Under Trees | Tested with 1.7. Includes under-canopy snow in Distant Horizons where the biome and mod settings allow it. |
| Dynamic Trees and Dynamic Trees Plus | Deciduous leaves are supported where these mods use vanilla leaves or leaves recognized by Multifix. |
| Sodium | Includes a client rendering hook for Sodium 0.8.x; tested with 0.8.14 beta 3. |

### Outside the support scope

- **Fabric, legacy Forge, and other Minecraft versions** are not supported by this build.
- **Other LOD renderers** such as Voxy do not receive Multifix's Distant Horizons season updates. DH and Turbo releases outside the versions above are not verified.
- **Other snow, weather, or season mods** have no dedicated integration unless listed above. They may coexist, but mods that also place or melt snow can override the result. Modded leaves aren't guaranteed to disappear unless recognized by Multifix.

## Configuration

Leaf visibility can be changed without restarting: loaded chunks and LODs refresh to reflect it. 
For LOD surfaces, **Approximate** favors speed; **Detailed** also checks snow support, block light, and cold-water shores.

