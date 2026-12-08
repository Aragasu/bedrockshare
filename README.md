# BedrockShare

Share a singleplayer Java world with Bedrock Edition players from the pause menu.
(basically [Essential](https://modrinth.com/mod/essential) but with support for bedrock edition players)

Your world is opened to LAN, published to Xbox Live, and the players on your friends list join it
from their Friends tab. No server to host.

Status: 0.1.0-beta.3

## Requirements

- Minecraft Java Edition 26.3+, Fabric Loader 0.20.1+
- A bedrock edition account for the host, signed in once
- Guests must be Xbox friends with the host account
- Consoles need their console's online subscription, for example Nintendo Switch Online on
  Switch. That is a console requirement for all online play.

## Using it

1. Load a singleplayer world.
2. Open **Esc -> Bedrock Friends**, or type `/bedrockshare friends`.
3. Sign in. A code appears in chat; enter it at <https://www.microsoft.com/link>.
4. Press **Host world**.
5. Your friend opens **Friends** in Bedrock, clicks the 3 dots next to your gamertag and presses **Join Game**.

**Stop hosting** puts the world back the way it was. Closing the world stops everything too.

## Commands

| Command                     | Effect                                        |
| --------------------------- | --------------------------------------------- |
| `/bedrockshare`             | current state                                 |
| `/bedrockshare start [gui]` | host the world (`gui` shows Geyser's console) |
| `/bedrockshare stop`        | stop hosting                                  |
| `/bedrockshare friends`     | open the friends screen                       |
| `/bedrockshare login`       | sign in again                                 |
| `/bedrockshare status`      | ports, address and child process health       |

## Limits

- **No invites.** Xbox's invite API rejects clients without a title token, so joining happens from
  the Friends tab instead.
- **Cross-network joins depend on your NAT.** The session advertises the LAN address and, where
  STUN works, a public address too. With symmetric NAT only players on your network will get in.
- **Friends only.** The session is visible to friends of the signed-in account. There is no
  password, so use an account you are comfortable broadcasting from.
- While hosting, the world accepts players without Java authentication, because Bedrock players
  have no Java account. Stop hosting when you are finished.
- Other java players can't join. Use [Essential](https://modrinth.com/mod/essential) or similar mods like [e4mc](https://modrinth.com/mod/e4mc) alongside bedrockshare to let java players join as well.

## Licenses

BedrockShare is MIT licensed, see `LICENSE`. Geyser (MIT) and MCXboxBroadcast (GPL-3.0) are
downloaded at runtime and run as separate processes, never bundled or linked, so their licenses do not apply to this project. Details in `THIRD-PARTY.md`.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
