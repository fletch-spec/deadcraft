# The City

The main map: a night city of our own, 336 x 336 blocks, built from code (`match/City*.java` in `fabric-server`). Nothing in it is copied from Deadlock's map; only its typical measures were taken, so that Deadlock's movement has the room it was made for.

## What was measured

From the walkable ground of the installed game's `dl_midtown` (64 units = 1 block), numbers only. Shares are of the ground's area; p10 means that a tenth is narrower or lower.

| In blocks | p10 | p25 | middle | p75 | p90 |
|---|---|---|---|---|---|
| Free width of streets (squares are 20 to 30) | 3.0 | 4.5 | 7.4 | 11.5 | 16.6 |
| Free width of roofs and ledges | 1.7 | 3.0 | 4.5 | 7.4 | 9.5 |
| Free width of covered ways | | 3.1 | 5.0 | 7.4 | 10.5 |
| A roof above what's beside it (highest 34) | | 6.1 | 10.6 | 15.7 | 21 |
| Drops off an edge | | | 6.1 | 11.9 | 16.5 |
| Climbs up to an edge | | 2.0 | 4.2 | 6.0 | 7.7 |
| Gaps between surfaces of like height | | 2.0 | 3.0 | 6.5 | 10.5 |

About 41 % of the square can be walked on, 57 blocks from lowest to highest: open street 64 %, roofs and high places 17 %, under a roof or the ground 19 %.

A hero walks up half a block, climbs an edge of about 2, reaches about 4 with the second jump, and crosses about 10 with a dash. So: alleys of 3 to 5, streets of 7 to 12, squares of 24 to 48, ledges and fire escapes every 3 to 4 blocks up, roofs mostly 8 to 16 high.

## The plan

x goes east, z south, from -168 to 167; streets are at height 0. A canal crosses the middle from west to east and ends in the harbour.

| District | Where | What's there |
|---|---|---|
| Cathedral Hill | north, in the middle | the cathedral on ground 6 higher, its roof at 26 (the Wither's square), Bell Tower 38, Broken Tower 32, cloister, graves |
| Lantern Row | north-west | the theatre street, with the Palace of Hours |
| Candlebridge | the middle | the bridge over the canal, with a gatehouse to go through or over |
| Blackwater Harbour | north-east | quay, cranes, piers, a ship, the Customs House, a lighthouse |
| Hotel Corvane | south, in the middle | terraces at 12, 24 and 36, a market on the way to the bridge |
| Marrow Park | south-west | the field (the Dragon's square), pond, palm house, bandstand, the Watcher's Folly, a mausoleum |
| Ashline Yard | south-east | station, tracks, roundhouse, goods shed, containers, the turntable (the Captain's square) |
| The Undertow | below, 16 deep | one chamber (the Warden's square) and tunnels to the crypt, the hotel's baths, the theatre, the park, the harbour and the yard |

The soul urn's two drop-offs are the Drowned Steps, at the canal's west end, and Crane Quay. The lobby is a roof garden north of the border.

- **Water** is a barrier with water in it: it looks like water, everyone walks on it, it can't flow, and nobody drowns.
- **Light:** lamps and windows, and between them Minecraft's invisible light blocks (`CityLight`), dim, so nobody fights in the dark.
- **The edge** is an invisible wall, under the border's red one.
- Leaves are set not to wither, and nothing in the city falls, flows, burns, melts or grows by itself.

## Changing it

- Raise `City.VERSION`: worlds that have it build it again the next time they open.
- `CityWalkTest` says whether everything has room, whether anyone could be trapped, and walks bots from the starts to every place and every named roof.
- `tools/play-together.ps1 -World <folder> -Players 1 -Alone -Jvm '-Ddeadcraft.play=city'` builds it in a real client, takes pictures and counts frames with six heroes fighting before the cathedral.
- The map on screen (`MapPicture`, `SmallMap`) is drawn from the city's blocks: it needs no work of its own.
