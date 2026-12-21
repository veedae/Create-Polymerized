# Writing a server-side Polymer patch for Create Fly

This preview targets Minecraft 26.2, Create Fly 6.0.9-3 and Polymer 0.17.5.
Compile against the preview adapter jar and install it alongside your patch on the server.
Declare a Fabric dependency on `createpoly` if your code directly calls its API.

## Check the recipient

```java
import dev.veeda.createpoly.api.CreatePolymerApi;

// During play, pass the ServerPlayer.
boolean nativeCreate = CreatePolymerApi.isNativeClient(player);

// During encoding, pass the recipient's Fabric PacketContext.
boolean nativeRecipient = CreatePolymerApi.isNativeClient(context);
```

These queries report negotiation of the pinned **base Create Fly** version.
Use your own handshake for addon features. A missing profile returns false.
Keep the decision scoped to the recipient.

## Project addon content

See [GearPatch.java](compatTest/java/example/GearPatch.java)
and its [Fabric metadata](compatTest/patch/fabric.mod.json).
The example adds overlays to a separate mod's existing item and block.
The item appears as an iron nugget to vanilla players and a Create cogwheel to
Create players. Both see an iron block. Neither needs to install the addon.
Use the target addon's registry keys and ensure it initializes before your patch.
No registration with Create Polymerized is required.

Register representations for your items and blocks with Polymer. Ensure Polymer's
`PolymerSyncedObject.canSyncRawToClient` returns false for entries the recipient
must not receive directly. This includes native Create players using your projected
addon content. Handle your own models, packets, menus and interactions.

Native tag sync preserves mapped Create and vanilla IDs. For an entry outside the
snapshot, it consults Polymer for that recipient. A projected member is omitted
from the tag. Other members retain their order, and empty tags are retained.
An unrecognized raw entry in a translated registry still fails with its registry,
tag, entry name and server ID. Never assume server and client numeric IDs match.

This preview does not negotiate raw addon IDs. An unpatched addon can still
prevent login even when installed on both sides.

## Sharing leaf states

By default Create uses at most half the states still available when it first
requests each Polymer leaf pool. The limit applies separately to plain and
biome-colored leaves, both dry and waterlogged. Other mods can still use the
remaining states, so handle a null result from `requestBlock`.

To give addons all leaf states, put `-Dcreatepoly.leafSharePercent=0` before
`-jar` in the server launch command. The default is `50`. Setting `100`
restores unrestricted allocation. Restart the server and regenerate the
Polymer pack after changing this value. Lower limits can increase the number
of display entities vanilla clients render.

## Verify your patch

On a test server, put one projected addon item and one Create item in the same tag.
Join with a vanilla client and a matching Create-only client. Check login, tag
contents, inventory display and placed blocks on both. Reconnect with the same
account after changing clients to check that the previous detection is cleared.

## Test sources

The example addon, its Polymer patch and the test probe are separate Fabric mods.
Their entrypoints and metadata live under [compatTest](compatTest).
Only the probe uses internal adapter hooks to simulate packet recipients.
Keep the probe off live servers because it stops the server after its checks.
The standalone NativeTagIdsTest checks ID translation and filtering.
