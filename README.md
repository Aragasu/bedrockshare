# BedrockShare

Play your singleplayer Java world with Bedrock Edition players — including consoles that can't
add servers by address — straight from the pause menu, the way Bedrock's own friends list works.

BedrockShare opens your world to LAN, publishes it to Xbox Live and gives you your Xbox friends
list in-game: sign in once, press **Host world**, and a friend opens their Friends tab, picks your
gamertag and joins. No server to host, no port forwarding, no extra account per player.

**Status: 0.1.0-beta.1** — stable and functional in testing; quality-of-life work still to come.

## Requirements

| | |
|---|---|
| Game | Minecraft Java Edition **26.3**, Fabric Loader 0.20.1+, Java 25 |
| Host | A Microsoft account, signed in once with a device code |
| Guests | Must be Xbox friends with the host account |
| Nintendo Switch | **Nintendo Switch Online is required** — without it the Join button never appears |

## Using it

1. Load a singleplayer world.
2. **Esc → Bedrock Friends** (or `/bedrockshare friends`).
3. Sign in: a code appears in chat, enter it at <https://www.microsoft.com/link>.
4. Press **Host world**. The first run downloads two helper programs (one time, checksum pinned).
5. Your friend opens **Friends** in Bedrock, selects your gamertag and presses **Join**.

**Stop hosting** puts the world back exactly as it was. Closing the world stops everything too.

## Commands

| Command | Effect |
|---|---|
| `/bedrockshare` | current state |
| `/bedrockshare start [gui]` | host the world (`gui` shows Geyser's console window) |
| `/bedrockshare stop` | stop hosting |
| `/bedrockshare friends` | open the friends screen |
| `/bedrockshare login` | (re)sign in to Xbox |
| `/bedrockshare status` | ports, advertised address, child process health |

## Known limits

- **No invites.** Xbox's multiplayer activity API rejects requests from clients without a title
  token ("Missing title Id claim"), so the mod publishes a joinable session and you join from the
  Friends tab instead.
- **Cross-network depends on your NAT.** The session advertises the LAN address and, where STUN
  succeeds, a public one. With symmetric or carrier-grade NAT that public candidate can be
  unusable and only guests on the same network will get through.
- **Friends only.** The session is visible to the friends of the signed-in account; there is no
  password or whitelist beyond that. Consider a spare account for it, as Xbox Live's terms may
  not appreciate a client that stays listed as playing Minecraft.
- While hosting, the world is open **without Java authentication**, because Bedrock guests have no
  Java account. Stop hosting when you are done.

## How it works

Three moving parts, no game code patched beyond the pause menu and two ticks:

- The world is published to LAN on a stable journal port range.
- **Geyser Standalone** (MIT) runs as a child JVM bridging Bedrock to that port over NetherNet.
- **MCXboxBroadcast** (GPL-3.0) runs as a second child JVM and lists the world as a joinable Xbox
  Live session for your friends.

Both children are downloaded at runtime from their official release channels, verified against
pinned SHA-256 hashes, and capped at `-Xmx256m` with SerialGC so a misbehaving helper cannot take
the game — or the machine — down with it. Slow work always runs off the render thread.

## Building

```bash
JAVA_HOME=/path/to/jdk-25 ./gradlew --no-daemon --max-workers=2 build
```

`gradle.properties` is deliberately small (capped daemon heap, two workers, no parallel, serial
GC) so builds behave on low-memory machines.

## Licenses

BedrockShare is MIT licensed — see `LICENSE`. Geyser (MIT) and MCXboxBroadcast (GPL-3.0) are
downloaded at runtime and run as separate processes, never bundled or linked, so their licenses do
not extend to this project. Full details in `THIRD-PARTY.md`.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
