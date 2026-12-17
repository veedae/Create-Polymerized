# Create Polymerized for Minecraft 26.2

A server-side Fabric adapter for Create Fly 6.0.9-3. Install it alongside the
matching Create Fly, Fabric API and Polymer Bundled 0.17.5 for 26.2.
The adapter includes SGui. See [addon patch compatibility](COMPATIBILITY.md)
for the public API and an example server-side addon patch.

## Build from source

Install a **JDK 25** and point `JAVA_HOME` at it. From the repository root,
run the included Gradle wrapper. The first build needs internet access.

| Platform | Command |
| --- | --- |
| Windows PowerShell | `.\gradlew.bat build` |
| Linux or macOS | `./gradlew build` |

The server adapter is `build/libs/createpoly-0.1.3-compat.1+26.2.jar`.
The sources, devtools and compatibility test jars are for development only.
The test probe shuts down its server after running.

## Dependencies

The build downloads the pinned Create Fly jar and source, Polymer Bundled
and SGui into the project's ignored `.gradle/` directory. It checks the
jar hashes and the normalized source tree against
[`build-config/extraction.json`](build-config/extraction.json).
Gradle and Fabric Loom resolve the remaining build dependencies.

- To populate just the adapter dependency cache, run `./gradlew fetchCreateBaseline`.
- After a successful online build, use `./gradlew --offline build` to reuse cached dependencies.
- If a checksum fails, check the named file against the manifest. Move only the
  affected cached file or source directory aside and run the online build again.
  Never change the expected hash to accept an unexpected download.

## Working on the adapter

Edit `main/java` and `main/resources` for adapter changes. The build applies
the tracked diffs in `patches/create` to the pinned source and compiles the
result in `patches/java`. To edit one of those generated files, run
`./gradlew syncCreatePatches` first, make the edit, then run
`./gradlew makeCreatePatches` and review the updated diffs.
Commit the diffs and leave the generated Java copies out of Git.

Run `./gradlew build` before submitting changes. The build checks formatting,
adapter packaging, registration order and native tag handling. To check that
the tracked diffs round-trip, run `./gradlew verifyCreatePatchDiffs`.
On Windows substitute `.\gradlew.bat` for `./gradlew`.
