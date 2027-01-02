# Testing on a real server

The [Create-Polymer](https://github.com/veedae/Create-Polymer) repository has a setup that runs a Minecraft 26.3 server, the real Java game with
and without Create, and a Bedrock client on one Linux machine without a screen. Scripts place, click, ride and take
pictures, and compare the clients.

Start with `geyser-bridge-parity/tools/live-test/README.md` there. Ask the owner before you accept Minecraft's EULA, and never
commit anything from the work folder: it holds Mojang's files.

To look at a build of this repository instead:

1. Follow the setup up to and including `ship.sh`, which starts the server with the build of Create-Polymer.
2. `server.sh stop`, then take `createpoly-bedrock-bundle.jar` out of `server/mods` in the work folder and put the jar from here in.
3. `server.sh start`, then `/polymer generate-pack` if the models changed.

Nobody has tried these three steps yet. The scripts that go through the Bedrock pack (`looks.py`, `menus.py`) need the files of Create-Polymer.
