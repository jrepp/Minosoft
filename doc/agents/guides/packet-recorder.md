<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Recording packets

`recordPackets` sits between a client and a server, passes every byte on unchanged and writes down what
both sides send. Use it to see what a Minecraft version or a mod loader really does before you port it.

```sh
./gradlew recordPackets --args='25700 127.0.0.1:25565 /absolute/output'
```

Connect the client to `127.0.0.1:25700`. The recorder listens on this computer only. Stop it with Ctrl-C.

Each connection gets its own folder:

- `packets.jsonl` has one line per packet: time, direction, state, ID, name, and the channel for plugin messages.
- `packets.bin` has the uncompressed contents. `offset` and `size` in each line say where.

Names come from `mapping/versions.json`. For a version that Minosoft does not have yet, pass Minecraft's own list
as a fourth argument. Its data generator writes `reports/packets.json` since 1.21:

```sh
java -DbundlerMainClass=net.minecraft.data.Main -jar server.jar --reports
```

The recorder can't read an encrypted connection and only passes it on, so the server needs `online-mode=false`.
Packet contents are not decoded into fields. Recordings contain player names, chat and world data: keep them out of the
repository.

## 1.20.4 to 1.21.1

Both lists keep the same order, and nothing was removed. 1.21.1 (protocol 767) adds:

| State | To the client | To the server |
| --- | --- | --- |
| Configuration | `cookie_request`, `reset_chat`, `store_cookie`, `transfer`, `select_known_packs`, `custom_report_details`, `server_links` | `cookie_response`, `select_known_packs` |
| Play | `cookie_request`, `debug_sample`, `store_cookie`, `transfer`, `projectile_power`, `custom_report_details`, `server_links` | `chat_command_signed`, `cookie_response`, `debug_sample_subscription` |

This compares names only. Many packets that kept their name have different contents, above all those with items.
