# FreezeRacers X — NFS Most Wanted (2005) 1.3

This branch is an isolated build area for the NFS plugin. It does not change the default ScreenMirror-RU branch.

## Build
GitHub Actions workflow: **Build FreezeRacers ASI**.
Run it manually from the Actions tab or push a change to this branch.
The successful run publishes the downloadable artifact **FreezeRacers-ASI** containing `FreezeRacers.asi`.

## Intended behavior
- X: freeze AI race opponents.
- X again: release opponents frozen by this plugin.
- Player, traffic and police are intended to be excluded.

## Verification caveat
A successful compile does not prove that the addresses, vtable slots, or racer driver-class value work on every executable/mod setup. Those game-specific offsets still require in-game verification. Test in single-player after backing up the game.
