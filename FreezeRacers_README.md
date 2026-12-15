# Freeze Racers X — NFS Most Wanted (2005)

Toggle with **X**: freeze AI race opponents; press X again to release them.
The code filters for the Racer driver class, excluding the player's Human vehicle,
traffic, and police. The game itself is not paused.

## Build
GitHub Actions builds a 32-bit Windows ASI using the public
[nfsmw-2005-sdk](https://github.com/s-b-repo/nfsmw-2005-sdk).
After a successful run, download the **FreezeRacers-ASI-x86** artifact.

## Install
Copy `FreezeRacers.asi` into the game's `scripts` folder (with an ASI loader).
Test in single-player first and keep a backup of the game folder.

This is source/build automation; the resulting binary must still be tested in-game.
