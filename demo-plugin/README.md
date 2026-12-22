# FlowBlocks demo plugin ("another team")

This small project shows how a team extends FlowBlocks **without changing a single line of the engine**.
It depends only on the FlowBlocks API and is loaded automatically via `java.util.ServiceLoader`.

| What it adds | Class | Extension point | Pattern |
|---|---|---|---|
| block `privacy.anonymize` (pseudonymise name/e-mail) | `AnonymizeBlock` | `@FlowBlock` annotations | Adapter |
| block `report.markdown` (Markdown table report) | `MarkdownReportBlock` | `@FlowBlock` annotations | Adapter |
| data format `sample:people`, `sample:orders` (test data) | `SampleDataSource` | `DataSource` | Strategy |
| warning for slow steps in *every* workflow | `SlowStepInterceptor` | `StepInterceptor` | Decorator |
| one console line per finished run | `ConsoleSummaryObserver` | `RunObserver` | Observer |
| all of the above, registered | `DemoPlugin` + `META-INF/services/at.fhcampus.flowblocks.core.FlowPlugin` | `FlowPlugin` | Plugin |

## Build and run

```bash
# 1. make the FlowBlocks API available to Maven (in the flowblocks folder)
cd flowblocks
mvn install

# 2. build the plugin
cd demo-plugin
mvn package                       # -> target/flowblocks-demo-plugin.jar

# 3. start FlowBlocks WITH the plugin (from the flowblocks folder)
cd ..
java -cp "target/flowblocks.jar;demo-plugin/target/flowblocks-demo-plugin.jar" at.fhcampus.flowblocks.cli.Main serve    # Windows
java -cp "target/flowblocks.jar:demo-plugin/target/flowblocks-demo-plugin.jar" at.fhcampus.flowblocks.cli.Main serve    # macOS/Linux
```

The console now says `plugins: core, data, rules, dunning, io, demo-plugin`.

In IntelliJ: Maven tool window → *flowblocks → Lifecycle → install*; then right-click `demo-plugin/pom.xml` →
*Add as Maven Project* → *flowblocks-demo-plugin → Lifecycle → package*. Start the server from the terminal as above.

## Try it

1. Copy `demo-plugin/workflows/demo-7-plugin.json` into `workflows/` (or paste it in the editor's JSON tab → Apply).
2. Open **Demo 7: Plugin from another team** and press **Run**.
3. In the palette there is a new category **privacy** with the two blocks; the assistant finds them
   (try "anonymize" or "markdown report").
4. Results: `out/plugin/participants.md` and `out/plugin/cities.md`.
5. Start the server again **without** the plugin jar: the workflow is reported as invalid
   (`unknown block type 'privacy.anonymize'`), everything else keeps working.

## Proof for the presentation

`git status` in the flowblocks folder shows no change in `src/main/java/at/fhcampus/flowblocks/engine` or `core`:
the whole extension lives in this folder.
