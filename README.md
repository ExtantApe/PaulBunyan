# PaulBunyan

A Paper plugin that makes trees fall. Chop a natural tree with an axe and it tips over and the logs land on the ground. Cut at the ground and a sapling goes back in. Cut higher and the stump grows into a new wild tree of its own.

**Status:** pre-release. 0.10.0 also asks Waycave (and any plugin named in `ask-plugins`) before a tree falls; with a real Waycave gate it passed 10 bot checks on 26.1.2, 26.2 and 26.3, including a control where asking nobody let the tree take leaves from the gate's zone. It has 132 unit tests. On 2026-12-02 the full bot suite on a throwaway Paper 26.3 server passed 352 of 357 checks. Three of the five failures (a 2x2 sapling, one lean direction and one regrowth tree) passed when their sections were run again. The other two were the Prism checks, which couldn't run then because Prism wouldn't start on the test server. With NBT-API added to the test jars, the full suite on 2026-12-05 passed 360 of 361 on 26.3, with both Prism checks, and 386 of 386 on 26.2 and on 26.1.2. That run covers `fall-danger` at `off` and `max`, per world and in creative, with checks that show a bot really does get hurt at `max`, so the checks that nobody is hurt at `off` mean something. The one-piece fall (0.5.0), slopes (0.6.0) and joined fallen logs (0.7.0) passed their bot checks on 26.1.2 and 26.3, though on 26.3 only the halved speed of fallen logs can be checked, not the break time. Regrowth (0.4.0) passed the bot suite (315 checks) on 26.1.2 only. The special axes (0.8.0) and the wedge, crosscut saw and peavey (0.9.0) passed bot runs on 26.1.2, with the saw, bucking and the regression suite also on 26.3. Felled blocks are written to Prism when it's installed. Bots saw that twice: with 0.2.0 on a copy of a real server on Paper 26.2 and 26.3, where a felled tree's 6 logs and 55 leaves showed in Prism under the player who chopped, and on 2026-12-05 on a throwaway Paper 26.3 server with Prism 4.5 and NBT-API 2.16.1, where a Prism lookup showed a felled oak's logs and leaves under the bot that chopped it. Growth recorded as PaulBunyan, and what the wedge, saw and peavey record, haven't been checked in Prism. A live server has run PaulBunyan with `fall-danger: max` since 2026-11-24 (0.10.0 since 2026-11-28), next to Rewild, but no test has checked how PaulBunyan and Rewild work together yet. Nobody has checked it in a real game client yet, so how the fall looks, sounds and feels, and whether older clients connected through ViaVersion show it properly, are untested. See [Testing](#testing).

- Requires Paper 26.1 or newer, on Java 25. Tested on 26.1.2, 26.2 and 26.3. Java Edition only.
- Replaces tree-felling plugins such as TreeAssist and LumberJack.

## What it does

- Chop any log of a natural tree with an axe. Everything below your cut stays standing as a stump, and the rest creaks for a second, then tips over toward its heaviest side, or away from you if it stands straight. It's drawn with block displays, so players need nothing installed. It cracks as it goes and thuds when it lands, with a puff of wood dust on each log.
- The logs land on the ground as logs, ready to chop again. Set `land-as: items` to drop them as items instead.
- **Fallen logs are joined.** Logs a fall left lying break at half speed (`fallen-log-speed`), with any tool, one log at a time, and chopping one never fells anything. Logs players place, and standing trees, break at normal speed. The plugin remembers which logs fell in the chunk's own data, so this lasts across restarts.
- **It comes down in one piece.** On flat ground the trunk lands whole. Across a gap or a ravine it lies from one side to the other, like a bridge, and up to two logs can stick out past an edge. Whatever hangs further over a drop breaks off in sections of two to five logs, and each section falls on in one piece until it hits something. The breaks come out the same way if the server stops mid-fall. Set `one-piece: false` to land each log on its own, as before.
- **Slopes.** Uphill, the tree strikes the slope before it's flat, lands short and its crown is crushed into the hill. Over a drop it tips past flat before it comes down. It always comes to rest flat on the block grid. Grass and flowers don't stop it. A tree leaning on a wall right beside it still lands flat, with what ends up inside the wall crushed. Set `terrain: false` to tip every tree to flat.
- How a log lands depends on where it ends up. One that comes down on logs that landed first stacks on them. One that would end up inside the ground, where the tree hit a slope, is crushed into a log item on top. One that drops more than 4 blocks breaks into a log item, and more than 12 splinters into two sticks. Both cutoffs are settings under `long-drop`.
- The leaves fall with the tree, and drop what they would have dropped if they'd decayed: saplings, sticks and apples.
- **Stumps grow back.** A stump left by a high cut is written down in `regrowth.txt`. About three in-game days later (`regrowth.stump-days`, with some random spread) it grows into a wild one-off tree of its own kind: a trunk that twists as it climbs, a few odd branches and a ragged crown, with a second kind of leaf mixed in for some species. The tree is made up by the plugin, and the same stump always gets the same tree, so a crash in the middle of growing finishes the same tree. It only grows where every block it needs is air or a small plant (short grass, fern, dead bush, snow), outside every GriefPrevention claim, with nothing of a build touching it, nobody standing in it and all of it loaded. If any of that fails it leaves everything alone and tries again about a quarter of a day later. It never replaces anything else. A stump someone chops down stays gone.
- **Saplings along the fall.** Once the logs a tree left lying are all gone (chopped, picked up or cleared), up to three saplings of its kind (`regrowth.sapling-max`) sprout where it lay, on grass or dirt, spread apart, outside claims. One that hasn't grown after 30 in-game days (`regrowth.sapling-days`) is removed. Dark and pale oak sprout one square of four, or none, because a single sapling never grows. This only happens when the logs landed as blocks, not with `land-as: items`, and only for falls that landed while the plugin was running.
- **Rewild.** If Rewild is installed, PaulBunyan tells it to keep the saplings it planted and the trees that grew from stumps or from those saplings. Rewild only listens once an admin respects PaulBunyan with `/rewild plugins`.
- A sapling is planted where the tree stood, free, if one can grow there. Dark and pale oak get four saplings in a square, or none if any of the four spots won't take one, because a single sapling never grows. Spruce and jungle get four where the trunk was 2x2, otherwise one. Mangroves get a propagule on the nearest mud or dirt within ten blocks of the trunk, since their roots cover the ground right around it. Huge fungi get a fungus, only on their own nylium.
- **Felling wedge, crosscut saw and peavey.** Set a wedge to choose where a tree falls, saw through sections alone or as a pair, and roll logs where you want them. See [Felling wedge, crosscut saw and peavey](#felling-wedge-crosscut-saw-and-peavey).
- **Special axes.** Eleven heads and eleven handle woods, each head with a small perk. Any special axe bucks 3 fallen logs at a swing, and 5, faster, on its own wood. See [Special axes](#special-axes).
- Sneak to chop one log the normal way.
- When a real tree won't fall, the action bar says why: it touches a build, it's too big, part of it is in someone's claim, or your axe is too worn. Chopping a log cabin or a log fence says nothing, because those aren't trees.
- The axe wears one point per log, with Unbreaking applied as usual. If the tree has more logs than the axe has uses left, it doesn't fall, and you get one log and a message.
- Every overworld tree falls, including 2x2 spruce and jungle, branching acacia, dark and pale oak, cherry, azalea and mangrove, and so do huge crimson and warped fungi.
- Creative players chop one log, unless `creative-fells` is on.

The owner's decisions behind these rules are in [docs/decisions.md](docs/decisions.md).

## Special axes

A special axe is built from a handle wood and a head. Craft it like an axe at a crafting table: the head material where the iron goes, and two stripped logs of the handle's wood where the sticks go. Every overworld and nether tree wood works as a handle: oak, spruce, birch, jungle, acacia, dark oak, mangrove, cherry, pale oak, crimson and warped. That makes 121 axes. The recipes show up in the recipe book. Nothing vanilla is changed, because no vanilla recipe uses stripped logs for an axe.

Any special axe bucks 3 fallen logs with one swing: the one you break and the next ones along the same trunk. On a tree of its handle's wood it swings half again as fast and bucks 5. Sneak to break just the one. Each log costs a use, as usual. An axe repairs at an anvil with its head material.

| Head | Made from | Uses | Perk |
| --- | --- | --- | --- |
| Copper | copper ingot | 250 | None: a plain, honest axe. |
| Iron | iron ingot | 333 | Wears a quarter slower. |
| Gold | gold ingot | 125 | Mines at speed 12, twice the others, and wears out twice as fast. |
| Emerald | emerald | 250 | Trees it fells drop twice the saplings, propagules and apples. |
| Amethyst | amethyst shard | 250 | Look at a tree while holding it and a line of purple dust, seen only by you, shows where it would fall. |
| Quartz | nether quartz | 250 | Twice as fast on crimson and warped stems. |
| Lapis | lapis lazuli | 250 | Felling a tree gives experience, about one point for every three logs. |
| Redstone | redstone dust | 250 | Fallen logs it bucks go straight into your inventory. What doesn't fit drops as usual. |
| Glowstone | glowstone dust | 250 | Logs it fells glow where they land for 30 seconds, outlined through walls, so none get lost in the undergrowth. |
| Obsidian | obsidian | 500 | Wears half as fast. |
| Prismarine | prismarine shard | 250 | Full speed underwater. |

Every other number matches an iron axe: mining speed 6 and the same damage. Special axes fell trees like any axe.

### Felling wedge, crosscut saw and peavey

| Tool | Recipe (crafting table) | What it does |
| --- | --- | --- |
| Small felling wedge | three iron ingots in an L: two down the left, one beside the bottom | Right-click the side of a one-block trunk to set it. The tree then falls straight away from the wedge, whatever its lean. Stacks to 16. |
| Large felling wedge | two small wedges side by side | The same, for 2x2 trunks. |
| Crosscut saw | two sticks with a gap between them, over three iron ingots | Hold right-click for three seconds on a fallen log to saw through its section, up to five logs. On a standing trunk, saw twice to fell it. Two players with saws on opposite sides of one trunk can take turns swinging (left-click) instead: each stroke between a third of a second and a second and a half after the other's, and eight good strokes cut a whole fallen trunk, up to 32 logs, or fell a standing tree. 250 uses, one per log. |
| Peavey | two iron ingots with a gap, over two sticks down the middle | Right-click a fallen log and its section, up to five logs, rolls one block sideways across its length, away from you. It won't roll into anything solid, onto a person or an animal, into a claim you can't build in, or off a drop of more than three blocks. A small step it drops down. 250 uses, one per roll. |

A wedge comes back to whoever set it when the tree falls, when its log is broken some other way, after ten minutes, or when the server stops. Right-click the trunk with an empty hand to take it back sooner. Only one wedge goes in a tree, and only in a tree that would fall. Everything the saw and peavey move or cut is done as the player, so claims, CoreProtect and Prism see it as theirs.

These tools are trial keys underneath, because that item has no recipe and no use of its own. A trial vault won't take one, and none of PaulBunyan's tools go into a vanilla recipe, so two special axes can't be combined into a plain iron axe.

### The resource pack

The axes and tools are drawn by PaulBunyan's own small resource pack. Each axe is a handle and a head as two layers, so every pairing has a picture without 121 of them. It's 16x16 in the vanilla look, drawn for this plugin, and it only adds files under `paulbunyan`, so it sits alongside other packs. The plugin writes it to `plugins/PaulBunyan/pack/PaulBunyan-pack.zip` at startup, and each GitHub release attaches the same file. `/paulbunyan pack` shows the path and SHA-1. The same version always builds the same bytes.

Serve it with [Packmule](https://github.com/ExtantApe/Packmule): upload the zip unchanged, add it to Packmule's pack list and list it for every world where people use the axes. Without the pack, players see a missing-texture axe. A server that doesn't send it can set `tools.resource-pack: false`, and the axes look like plain iron axes, still with their names and descriptions.

## What counts as a natural tree

The plugin only fells a tree it's sure of. When it isn't, the log breaks like vanilla and nothing else moves.

- **Leaves.** A tree needs leaves that grew naturally. The game marks leaves a player places, so a log cabin, a log fence or a "tree" built from placed logs and leaves never falls.
- **Builds.** If any log of the tree touches anything that isn't ground, plants or another tree (planks, glass, a torch, a sign, a fence), nothing falls. That covers a house built around a real tree.
- **Placed logs.** The plugin notes every log a player places from the moment it's installed. A placed log stuck to a natural tree stays where it is, and the rest of the tree falls. More than two placed logs touching it count as a build.
- **Two trees.** Where two trees share leaves, each leaf goes with whichever trunk is nearer, the same way the game decides decay. The other tree keeps its logs and its leaves.
- **Fungi** have no natural-leaves marker, so a huge fungus has to stand on its own nylium.

Limits:

- Logs placed before the plugin was installed, or by commands or WorldEdit, look natural. On their own they still never fall, because they have no natural leaves. Stuck to a real tree, they fall with it.
- Leaves touching a build don't stop a fall. Only logs do. A platform resting on leaves stays up after the leaves are gone.
- Trees bigger than `max-logs` (250) or `max-leaves` (3000) break like vanilla.
- A bee nest on a felled tree stays where it was, in the air, bees and all.

## Getting hit

`fall-danger` works like difficulty. At `off`, the default, nobody is ever hurt: anyone right by the trunk is knocked back as it goes, and anyone the tree lands on is flung clear, harder the bigger the hit. At `max`, falling leaves and wood hurt, a log on the head takes 12 health (six hearts), and a trunk landing on someone kills them. If LanternGraves is installed, their things go in a grave as with any death. Set a level per world with `fall-danger-worlds`. Players in creative or spectator are never hurt.

A tree cut above the ground leaves its stump standing, and no sapling is planted there. The stump grows back by itself instead (see above).

## Where logs land

A log never replaces a block. It comes to rest on the first block below it. If that block has a full top, the log becomes a block. On a torch, slab, sign, flower, crop, chest or water it drops as an item instead, and the block underneath is left alone. Logs that would land in lava or fire, fall into the void, end up buried under a steep slope, or land in a GriefPrevention claim the player can't build in, or in a place guarded by a plugin named in `ask-plugins` (Waycave's gates by default), go to the player's inventory, and anything that doesn't fit is dropped at their feet.

The log you chop yourself drops as an item, the same as in vanilla, so lava right beside the trunk can catch it.

Logs never land inside a player, mob or boat, and nobody on or under a falling tree takes fall damage for ten seconds.

## Regrowth list

`plugins/PaulBunyan/regrowth.txt` is plain text, one fact per line, written to a temporary file and moved into place so a crash leaves a whole file. It's saved within five seconds of a change and when the plugin stops. Don't edit it while the server runs. Times are the world's game time in ticks, and world names are URL-encoded.

| Line | What it is |
| --- | --- |
| `stump world species seed due growing x,y,z;...` | A stump waiting to grow: the top standing log of each trunk column, the seed that decides its tree and when it's due. `growing` is 1 while a tree is going in. |
| `fall world species seed born sapling x,y,z;...` | Where a fall's logs lie. Saplings sprout once they're all gone. Forgotten after 60 days. |
| `sapling world x,y,z material expires` | A sapling PaulBunyan planted. `expires` 0 means it stays, as the one at the base does. |
| `grown world x,y,z x,y,z` | The box around a tree that grew from a stump or a sapling, for Rewild to keep. |

Growth is recorded in CoreProtect as `#paulbunyan` and in Prism as `PaulBunyan`, not as a player.

Limits: time only counts while the world is loaded. Falls that landed before 0.4.0, or that a crash replayed, get no sprouts. A grown tree stays on the Rewild list even if someone later chops it down. Rewild before 0.3.0 only understands whole chunks, so it keeps nothing from this list.

## If the server stops mid-fall

Each fall writes a small journal in `plugins/PaulBunyan/falls/` before it touches a block. If the server stops normally, every fall in the air lands at once before the plugin shuts down. After a crash or `kill -9`, the journal is replayed on the next start. Each log is checked against both its old spot and its landing spot, so nothing lands twice. A journal is kept for ten minutes after the fall, longer than the default five-minute autosave, then deleted.

What can still go wrong after a crash, rarely:

- In items mode, and for logs that went to the player, the plugin can't see whether the items survived the crash, so it doesn't redo them. Those can be lost if the crash came within a few minutes of the fall.
- Leaf drops aren't journaled. A crash mid-fall can lose them.

## Works with

**Requires**

Requires nothing else.

**Works with**

None of these are needed for PaulBunyan to work.

- **GriefPrevention**: is checked for claims.
- **CoreProtect**: records the fells.
- **Prism**: records the fells. Written for 4.4 and up, seen working on 4.5.
- **GSit**: players can sit only on logs lying on their side.
- **Rewild**: keeps the saplings PaulBunyan plants and the trees that grow from stumps.

**Required by**

Nothing requires it.

## Install

1. Put `PaulBunyan-<version>.jar` in `plugins/`.
2. Start the server. Settings are in `plugins/PaulBunyan/config.yml`.
3. For the special axes' pictures, serve `plugins/PaulBunyan/pack/PaulBunyan-pack.zip` with Packmule (see [The resource pack](#the-resource-pack)).

GriefPrevention, CoreProtect and Prism (4.4 or newer) are used if they're installed. None is needed. With GSit, players can sit only on logs lying on their side, never upright logs or stairs (`gsit-sideways-logs-only`; also list `#logs` in GSit's SitMaterials). Felled logs are recorded in CoreProtect and Prism under the player who chopped.

## Settings

| Setting | Default | What it does |
| --- | --- | --- |
| `land-as` | `blocks` | `blocks` to land logs as blocks, `items` to drop them. |
| `terrain` | `true` | Uphill the tree lands short; over a drop it tips past flat. `false` tips every tree to flat. |
| `tools.special-axes` | `true` | Special axes can be crafted. Read at startup. |
| `tools.resource-pack` | `true` | Draw special axes with the pack. `false` shows them as plain iron axes. |
| `fallen-log-speed` | `50` | How fast fallen logs break, as a percent of normal, from 5 to 100. `100` breaks them like any other log. |
| `one-piece` | `true` | The tree comes down in one piece and breaks only past what it rests on. `false` lands each log on its own. |
| `long-drop.items-after` | `4` | A log that drops further than this many blocks lands as a log item. |
| `long-drop.sticks-after` | `12` | Further than this, it splinters into two sticks. |
| `max-logs` | `250` | Bigger trees break like vanilla. |
| `max-leaves` | `3000` | Same, for leaves. |
| `replant` | `true` | Plant a sapling where the tree stood. |
| `nether-fungi` | `true` | Fell huge crimson and warped fungi too. |
| `creative-fells` | `false` | Let creative players fell trees. |
| `fall-ticks` | `24` | How long the fall takes, in ticks. `0` lands at once with no animation. |
| `max-animated-blocks` | `600` | Above this many logs and leaves, the leaves vanish instead of falling with the tree. |
| `disabled-worlds` | `[]` | Worlds where trees never fall, by folder name. |
| `regrowth.stumps` | `true` | A stump left by a high cut grows into a wild tree. |
| `regrowth.stump-days` | `3` | In-game days until it grows, give or take half again. |
| `regrowth.saplings` | `true` | Saplings sprout along a fall once its logs are cleared. |
| `regrowth.sapling-max` | `3` | The most places that sprout per tree. |
| `regrowth.sapling-days` | `30` | A sprout that hasn't grown by then is removed. |
| `regrowth.disabled-worlds` | `[]` | Worlds where nothing regrows, by folder name. |
| `regrowth.rewild-link` | `true` | Tell Rewild which saplings and grown trees to keep. |

## Commands

| Command | What it does |
| --- | --- |
| `/paulbunyan check <x y z> [world]` | Says whether the log there would fall, and if not, why, naming the block that stopped it. Works from the console. |
| `/paulbunyan reload` | Reloads the settings. The `tools` settings are read only at startup. |
| `/paulbunyan give <player> <handle> <head>` | Gives a special axe, such as `give Alex birch gold`. Tab lists the woods and heads. |
| `/paulbunyan give <player> tool <tool>` | Gives a `small_wedge`, `large_wedge`, `crosscut_saw` or `peavey`. |
| `/paulbunyan pack` | Shows where the resource pack is and its SHA-1. |

`/pb` is short for `/paulbunyan`.

## Permissions

| Permission | Default | Allows |
| --- | --- | --- |
| `paulbunyan.fell` | everyone | Felling trees. Without it, logs break like vanilla. |
| `paulbunyan.admin` | ops | `/paulbunyan check`, `reload`, `give` and `pack`. |

## Building

```sh
./gradlew build
```

The jar is `build/libs/PaulBunyan-<version>.jar`. Pushing a `v*` tag builds it and attaches it to a GitHub Release.

## Testing

`./gradlew build` runs the unit tests: the tree scanner, the fall plan and the landing rules, the wild tree generator (same seed, same tree, nothing on the stump, in bounds), every rule that stops a stump growing (a block in the way, a claim, a build, someone standing there, not loaded, a replay after a crash), the regrowth list's save and load and the settings, against a made-up world.

`test/suite.mjs` builds a throwaway Paper server on a flat world on 127.0.0.1:25612, grows trees with `/place feature` (the way world generation does), and drives it with [mineflayer](https://github.com/PrismarineJS/mineflayer) bots. It checks:

- every species, including 2x2 spruce, pine and jungle, branching acacia, dark and pale oak, cherry and azalea, plus mangroves in mud and water, and both huge fungi
- that every log ends up somewhere: as blocks, as items or in a bot's inventory, adding up to the tree's log count
- log cabins, log fences, placed logs with placed leaves, and a house around a real tree (none of them fall)
- a torch on a trunk, two trees sharing leaves, and a stray placed log
- the wedge sending a tree away from it and coming back, the saw cutting a section alone and felling a standing tree, two bots sawing a whole trunk in rhythm, the peavey rolling a section, a small wedge crafted, and two special axes refused as a vanilla repair while two plain ones repair
- special axes: one crafted at a crafting table with clicks, its uses, speed, model and underwater speed, bucking 3 and 5 on its own wood, redstone sending bucked logs to the inventory, lapis experience, glowstone's glow appearing and going after 30 seconds, and amethyst's dust showing only while it's held
- fallen logs: one takes about twice as long to break as a loose log with the same axe, the slowdown goes once the bot stops, and chopping one fells nothing else
- landings on torches, slabs, signs, flowers, crops, chests (contents checked), water, lava, a cliff and the void, in both modes
- regrowth: a stump grows back into a tree after its time, a block in the trunk's way or a build touching it makes it wait and nothing is replaced, a world on `regrowth.disabled-worlds` and `regrowth.stumps: false` grow nothing, saplings sprout along a fall once its logs are cleared and the unwanted ones are removed after their days (an in-game day is shortened to 5 seconds for these)
- GriefPrevention claims, a bot under the fall, a bot on top of the tree, and a boat
- replanting on dirt, grass, mud, moss and stone, a blocked spot, and 2x2 trees with one bad corner
- a chunk unloading mid-fall, a normal restart, and `kill -9` before and after a save
- felling from the cut: a chop above the base leaves a stump and plants nothing, a ground chop replants, trees lean toward their heavy side, the fall starts after the warning, and fall-danger off, max, per world and in creative
- Prism lookups of a fall (26.3 only, with Prism 4.5 and NBT-API 2.16.1, which Prism needs to start)
- the size cap, ten bots felling at once (average tick under 50 ms), CoreProtect lookups, creative mode, sneaking and axe wear

```sh
./gradlew clean build
cd test && npm install && cd ..
node test/fetch-jars.mjs /tmp/pb-jars
PB_TEST_WORK=/tmp/pb-work PB_TEST_JARS=/tmp/pb-jars PB_TEST_JAVA=<path to Java 25> node test/suite.mjs 26.3
```

`fetch-jars.mjs` downloads Paper, ViaVersion, ViaBackwards, GriefPrevention, CoreProtect, Prism and NBT-API and checks each against the hash its publisher lists. The suite writes `eula=true` into the server it creates, which accepts Mojang's EULA for it, so only run it if you accept that. It deletes the server when it's done.

What the bots can't show:

- The bots speak 1.21.11 through ViaVersion and ViaBackwards. They dig, place, pick up and take damage like players, but they draw nothing.
- On 26.3 a 1.21.11 bot is kicked if it sends movement, so there the bots hover where `/tp` puts them. The checks that need a bot to fall or place blocks (a bot on top of the tree, placed logs with placed leaves, and a stray placed log) run on 26.1.2 and 26.2 only.
- CoreProtect 24.1 refuses to start on 26.3, so block logging was tested on 26.1.2 and 26.2 only.
- "Player-placed leaves" are set from the console with `persistent=true`, which is exactly what the game stores when a player places leaves.

## Credits

A big thanks goes to LegoShepherd for brainstorming this idea out with me.

## License

GPL 3.0 only (GPL-3.0-only). Copyright (C) 2026 EXTANT APE. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Releases before this change were MIT and stay MIT.

### What this means for you

A plain summary, not the license itself. The LICENSE file is what counts.

- **Players and server owners:** use it for anything, free, including on a public or paid server. Running it for other people doesn't mean you have to share anything.
- **If you change it for yourself:** go ahead. Changes you keep to yourself stay yours.
- **If you share or sell a copy, changed or not:** give everyone who gets it the full source code under GPL 3.0, and keep the copyright and license notices.
- **If you build it into your own plugin and share that:** your whole plugin has to be GPL 3.0 too.
- **Businesses:** you can use it freely, but you can't ship a closed version.
