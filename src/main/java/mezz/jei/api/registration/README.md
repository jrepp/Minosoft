# JEI mod information API

Minosoft uses this single portable upstream interface for the original
registerModInfo callback, including the default varargs overload.
The client ships its MIT notice in META-INF/licenses/JEI-MIT.txt.

Source revision [mezz/JustEnoughItems 37242f85](https://github.com/mezz/JustEnoughItems/blob/37242f8539878daa745b858e0ac1f9deee579015/CommonApi/src/main/java/mezz/jei/api/registration/IModInfoRegistration.java)
targets Minecraft 1.20.4. The unmodified Java source has SHA-256
9431d361531ebf38e0991c28a59d101923aa085de5196b35f7fc53836d611a81.

To update, compare both overloads against the target JEI artifact,
copy the upstream file, preserve the project notice and prepend LICENSE.txt as a block comment, refresh
the packaged notice and hashes, and run the plugin contract test.
0c54f36f73222259a7320be60b189df6579d1982d07c6bedce11a6c0b2dccda5  src/main/java/mezz/jei/api/registration/IModInfoRegistration.java
108c93a97f3011c196b8226f5019a9c09ade318fe3a802be2f7f5ddb2c3a0d04  src/main/resources/META-INF/licenses/JEI-MIT.txt
