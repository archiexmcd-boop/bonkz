# BONKReplica (development source)

A single Paper plugin project targeting the requested Minecraft 26.3 line. Includes a BONK-style lobby palette, selector/profile inventories, practice teleport, queue and an ice knockback arena prototype.

## Build
Requires JDK 25 and Gradle 9.x. Run `gradle build`; output is in `build/libs/`.

## Install
1. Build the project.
2. Put the resulting JAR in the Paper server `plugins` folder.
3. Start the server.
4. Run `/bonk setlobby` at your chosen lobby spawn.
5. Run `/bonk build` to generate the basic lobby floor and ice arena.

## Important limitations
This is an early implementation, not a verified exact server clone. The videos show custom map geometry and several selector menus; the current code recreates the visible colour language and core ice-knockback flow, but does not yet reproduce every mode, NPC, exact menu entry, map detail, skin, or server-side resource-pack delivery. The resource pack is supplied separately and currently provides a namespaced pixel-glyph font.
