# RECXMC Rank Roulette

Paper 1.21.11 / Java 21 source project.

## Commands
- `/rankedsmp reroll` — reroll every online player.
- `/rankedsmp reroll all` — reroll every online player.
- `/rankedsmp reroll <player>` — reroll one online player.
- `/rankedsmp rank [player]`
- `/rankedsmp reload`

Permission: `recxmc.rankedsmp.admin` (default OP).

## Behavior
- Every online player is assigned a distinct rank during an all-player reroll.
- Offline players keep their saved ranks; those ranks remain reserved.
- Rank prefixes are yellow and are applied through Bukkit scoreboard teams for TAB and nametags.
- The rolling number and final number are yellow. No extra title or chat text is sent during the animation.
- Ranks are stored in `plugins/RECXMCRankRoulette/ranks.yml`.

## Build on GitHub
Upload the contents of this project to a GitHub repository, preserving `.github/workflows/build.yml`, then open Actions and run **Build RECXMC Rank Roulette**. Download the `RECXMC-RankRoulette` artifact.

If the number of online players plus offline players with reserved ranks exceeds the configured range, increase `ranks.maximum` in `config.yml`.
