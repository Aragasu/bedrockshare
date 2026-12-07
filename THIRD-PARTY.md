# Third-party components

BedrockShare itself is MIT licensed (see `LICENSE`). It depends on the projects below.
None of their code or binaries are bundled in the released jar: the two child programs are
downloaded at runtime, from their own official release channels, into the player's game
directory.

## Geyser Standalone

- Role: translates Java Edition to Bedrock Edition.
- License: **MIT** (© 2019-2026 GeyserMC, https://geysermc.org).
- Distribution: not bundled. Downloaded at runtime from `download.geysermc.org` and verified
  against a pinned SHA-256 before use.
- MIT is compatible with this project's MIT license. Its copyright notice stays with its own
  distribution, which we do not redistribute.

## MCXboxBroadcast

- Role: publishes the world as a joinable Xbox Live session.
- License: **GPL-3.0** (https://github.com/MCXboxBroadcast/Broadcaster).
- Distribution: not bundled, not linked, not modified. It runs as a **separate process**,
  launched via `java -jar`, and is downloaded at runtime from its own GitHub releases with a
  pinned SHA-256.
- Because it is neither distributed nor combined with this work, the GPL does not extend to
  BedrockShare. Launching a GPL program as a separate process is not the kind of derivative
  work the GPL restricts. Do not copy its source into this repository or merge its jar into
  our artifact; that would change this analysis.

## Fabric Loader / Fabric API

- License: **Apache-2.0**.
- Distribution: build and runtime dependency only, provided by the player's Fabric
  installation. Not bundled.

## Minecraft

- © Mojang Studios / Microsoft. Not redistributed in any form. BedrockShare is an unofficial
  mod and is not approved by or associated with Mojang or Microsoft.

## Microsoft / Xbox accounts

- Sign-in uses the public MSA device-code flow with Minecraft's own Android application id
  (`0000000048183522`), the same registration third-party Bedrock tooling uses. No credentials
  are sent anywhere except Microsoft's own endpoints; only a refresh token is stored, locally.
- Games that emulate a Minecraft client to stay listed on Xbox Live may be considered against
  Microsoft's terms of service. MCXboxBroadcast's own documentation suggests using a spare
  account for that reason. Use at your own risk.
