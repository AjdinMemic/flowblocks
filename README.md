# FlowBlocks

**FlowBlocks is a workflow engine with a Scratch-like block editor, written in Java.**
You build a workflow from ready-made blocks (read a file, apply rules, decide, loop, write, send …),
run it, and see step by step what happened. The engine knows nothing about the blocks: other teams can add
their own blocks, data formats, observers and interceptors as plugins, without touching the engine.

Project for *Advanced Software Development* (SDE, Hochschule Campus Wien), challenge "Go with the Flow".

![Block editor](docs/editor.png)

> **Demos:** seven ready-made demos (expense approval, course registration, stock reorder, grades, resilience,
> data formats, plugin from another team) with a presenter guide in German: **[docs/DEMOS.md](docs/DEMOS.md)**.
> Reset the demo state with `demo-reset.ps1` (Windows) or `./demo-reset.sh`.

---

## Contents

1. [Quick start](#1-quick-start)
2. [The editor](#2-the-editor)
3. [Concepts](#3-concepts)
4. [Block reference](#4-block-reference)
5. [Expressions and rules](#5-expressions-and-rules)
6. [Control flow: branches and loops](#6-control-flow-branches-and-loops)
7. [Errors, timeouts, dry run and undo](#7-errors-timeouts-dry-run-and-undo)
8. [Data in and out](#8-data-in-and-out)
9. [Events and triggers](#9-events-and-triggers)
10. [My Blocks](#10-my-blocks)
11. [Observability](#11-observability)
12. [Examples](#12-examples)
13. [Extending FlowBlocks (developer guide)](#13-extending-flowblocks-developer-guide)
14. [Architecture and design patterns](#14-architecture-and-design-patterns)
15. [How the course challenges are covered](#15-how-the-course-challenges-are-covered)
16. [REST API](#16-rest-api)
17. [Command line](#17-command-line)
18. [Tests](#18-tests)
19. [Troubleshooting](#19-troubleshooting)
20. [Project structure](#20-project-structure)

---

## 1. Quick start

**Requirements:** JDK 21 and Maven 3.9 (IntelliJ IDEA includes Maven).

### In IntelliJ IDEA
1. **File → Open** and choose the `flowblocks` folder (the one with `pom.xml`). Trust the project.
2. **File → Project Structure → SDK:** choose JDK 21 (*Add SDK → Download JDK* if none is listed).
3. Maven tool window (the "m" on the right) → **flowblocks → Lifecycle → package**. Wait for `BUILD SUCCESS`.
4. Open `src/main/java/at/fhcampus/flowblocks/cli/Main.java`, click the green ▶ next to `main`,
   choose *Modify Run Configuration*, set **Program arguments** to `serve`, run it.
5. Open **http://localhost:8080**.

### In a terminal
```bash
cd flowblocks                       # the folder with pom.xml
mvn package                         # compiles, runs all tests, builds target/flowblocks.jar
java -jar target/flowblocks.jar serve
```
Start the server from the project folder: file paths in the examples (`examples/…`, `out/…`) are relative
to the folder the server was started in. Results appear in `out/`.

**First things to try:** open *Dunning run (Mahnlauf)* from **Open…**, press **Run**, look at the outlines,
the **Run** tab and the **Graph** view, then open `out/letters/`.

---

## 2. The editor

| Area | What you do there |
|---|---|
| **Palette** (left) | All blocks by category. Drag a block into the script or double-click it. Drop a block back here to delete it. The filter box searches labels and tags. |
| **Script** (middle) | The workflow, top to bottom. White fields are the parameters. `⋮⋮` moves a block, `✕` deletes it, **⚙** opens options. C-shaped blocks (`repeat`, `decide`, …) hold other blocks. |
| **Blocks / Graph** | Switch the middle area between the block view and a flow graph. After a run the path that was taken is highlighted. |
| **Assistant** tab | *Find a block*: describe a goal ("remove duplicate emails"). *Selected block*: explanation, parameters and, after a run, a table of the data after this step. *Checks*: problems found while you edit, with one-click fixes. *Usually comes next*: suggestions. |
| **Run** tab | Status, failure with a plain explanation, variables, the event log, **output files** (view JSON/CSV/text in the browser, download), **recent runs** (also those started by events and schedules) and **recent events**. |
| **JSON** tab | The same workflow as JSON. Edit and *Apply*, *Copy* or *Download*. |

**Header:** `id` (file name, letters/digits/`-`/`_`), `name`, **Settings** (description, default error
policy, triggers), **Open…**, **New**, undo/redo, **Save as block**, **Save**, **dry run**, **Run**, **Stop**, **?** (help).

**Block options (⚙):** step id, enabled, error policy (STOP / SKIP / RETRY), timeout, undo steps, and
parameters that are not shown in the block's sentence.

**Outlines after a run:** green = ok, red = failed, dashed amber = error skipped, dashed dark = running.

### Keyboard
| Keys | Action |
|---|---|
| `Ctrl+Enter` | save and run |
| `Ctrl+S` | save |
| `Ctrl+Z` / `Ctrl+Y` | undo / redo |
| `Ctrl+D` | duplicate the selected block |
| `Delete` | delete the selected block |
| `Esc` | deselect |

### Colours
Surfaces are neutral; colour always carries meaning.

| Meaning | Colour |
|---|---|
| Category: control / variables / data / rules / dunning / my blocks / debug | violet / teal / blue / magenta / indigo / charcoal / grey |
| Status: ok · failed or error · warning or skipped | green · red · amber |

Category colours never use green, red or amber, so a block type is never mistaken for a status.

---

## 3. Concepts

| Term | Meaning |
|---|---|
| **Workflow** | A named list of steps, saved as JSON in `workflows/<id>.json`. |
| **Step** | One use of a block in a workflow, with an id (unique in the workflow) and parameter values. |
| **Block** | A reusable operation, e.g. `csv.read`. Implemented in Java (or as a My Block). |
| **Run** | One execution of a workflow, with status, events, variables and data previews. |
| **Variables** | The shared memory of a run. Steps pass data through variables: `csv.read` writes `records`, `records.dedupe` reads and replaces it, `json.write` reads it. Lists of records are the usual data. |
| **Placeholders** | In any text parameter: `${var:name}` (a list becomes its size), `${secret:NAME}` (an environment variable, never logged), `${param:name}` (inside My Blocks). |
| **Event** | A named message with data (payload). Emitted by a workflow, received by workflows with a matching trigger. |

A minimal workflow as JSON:
```json
{
  "id": "demo",
  "name": "Demo",
  "defaultOnError": { "action": "STOP" },
  "steps": [
    { "id": "read",  "type": "csv.read",  "params": { "file": "examples/registrations.csv" } },
    { "id": "dedupe","type": "records.dedupe", "params": { "by": "email" } },
    { "id": "save",  "type": "json.write", "params": { "file": "out/unique.json" } }
  ]
}
```

Optional fields of a step: `enabled` (false = skipped), `onError`, `timeoutMs`, `compensate` (undo steps),
`children` (for C-shaped blocks). Optional field of a workflow: `triggers`.

---

## 4. Block reference

Every block explains itself in the editor (select it, Assistant tab). `java -jar target/flowblocks.jar blocks`
lists all blocks with their parameters.

**Control**
| Block | Sentence | Purpose |
|---|---|---|
| `decide` | decide, if no branch matches: {noMatch} | several paths; holds `when` branches and an optional `otherwise` |
| `decide.when` | when {condition} | a branch of `decide` |
| `decide.otherwise` | otherwise | fallback branch, must be last |
| `if` | if {variable} {operator} {value} then | one optional path |
| `repeat` | repeat {times} times, counter {counter} | fixed number of rounds |
| `repeat.until` | repeat until {condition}, at most {max} times, then {onLimit} | loop with guaranteed end |
| `wait` | wait {ms} ms | pause (cancellable) |
| `emit` | emit event {name} with {payload} | publish an event for other workflows |

**Variables:** `var.set` (set {name} to {value}), `var.change` (change {name} by {by}), `log` (log {message}).

**Data**
| Block | Purpose |
|---|---|
| `data.read` / `data.write` | read/write any format by prefix: `csv:`, `json:`, `memory:` (see [8](#8-data-in-and-out)) |
| `csv.read` / `json.write` | the simple file versions |
| `records.validate` | required fields, e-mail format; invalid records go to `rejected` with a reason |
| `records.normalize` | trim, lowercase, uppercase, collapse-spaces, capitalize a field |
| `records.dedupe` | remove duplicates by key field(s) |
| `records.filter` | keep records by a simple comparison |
| `records.group` | one record per key with `count`, `<field>_sum`, `<field>_max`, `items` |
| `records.sort` | sort by a field, ascending/descending |
| `records.count` | number of records into a variable |
| `file.delete` | delete a file or folder in the working directory (typical undo step) |

**Rules:** `rules.apply` (if-then rule table), `records.compute` (compute a field), `records.where`
(split a list by a condition). See [5](#5-expressions-and-rules).

**Dunning (showcase):** `dunning.letters` (one letter per business partner), `dunning.send` (simulated sending).

**Debug:** `fail` (fails on purpose, e.g. on the first 2 attempts, to try out RETRY).

---

## 5. Expressions and rules

Conditions and calculations use a small, safe expression language:

```text
conditions   amount >= 10 and not (block == 'X')
text         email endsWith '@fhcampus.at'   name contains 'huber'   name startsWith 'A'   (ignore case)
arithmetic   amount * 1.2 + fee                     exact decimals: 0.1 + 0.2 = 0.3
functions    daysSince(d)  daysBetween(a, b)  today()  lower(x)  upper(x)  trim(x)  len(x)
             round(x, 2)  min(a, b)  max(a, b)  abs(x)  empty(x)  if(cond, a, b)
assignments  level = 2; fee = 5; total = amount_sum + fee   (later ones see earlier results)
variables    '${var:runDate}'                              (filled in before evaluation)
```

- In `rules.apply`, `records.compute` and `records.where`, names refer to **fields of the current record**.
- In `decide.when` and `repeat.until`, names refer to **run variables** (a list counts as its size).
- Unknown names are errors that list the available names, never a silent `null`.
- Syntax is checked **when you save**, with the position of the error.
- **Safe by design:** the language cannot call Java methods. Libraries like MVEL or SpEL can, which would let
  anyone who can edit a rule run code on the server.

### Rules (inspired by [Easy Rules](https://github.com/j-easy/easy-rules))
`rules.apply` holds a table of rules; each rule has a name, a **when** (condition) and a **then** (assignments).
- **first match:** checked top to bottom, the first rule that applies wins (a decision table). Order rules from specific to general.
- **all matches:** every rule that applies is used, top to bottom.

The log shows how often each rule applied (`rule 'Stufe 2' applied to 3 record(s)`).

---

## 6. Control flow: branches and loops

![Graph view](docs/graph.png)

1. **How is a path chosen?** `decide` checks its `when` conditions top to bottom; the **first true** branch runs.
   The log shows `branch 'needs_review' chosen`; steps inside keep their path (`route/needs_review/…`).
2. **What if no path matches?** The `otherwise` branch runs. Without one, `noMatch` decides: `continue`
   (logged) or `fail` (a traceable error). The assistant points this case out while you edit.
3. **Cycles?** Only as structured loops with a guaranteed end: `repeat` and `repeat until` with a required
   maximum (1–10 000). Deliberately no goto: every workflow terminates and can be validated completely
   before it runs. State machines are written as `repeat until` + `decide` on a state variable.

Structural rules (`when` only directly inside `decide`, `otherwise` last and once, bounded `max`) are declared by
the blocks themselves through `Block.validateStep(...)`.

---

## 7. Errors, timeouts, dry run and undo

| Mechanism | Where | Effect |
|---|---|---|
| **STOP** (default) | ⚙ or workflow Settings | the run fails at this step |
| **SKIP** | ⚙ or Settings | error recorded as warning, run continues |
| **RETRY** | ⚙ | repeat up to *n* times with a wait, then STOP or SKIP |
| **Timeout** | ⚙ → timeout ms (`timeoutMs`) | the step fails if it runs longer; the error policy applies (e.g. RETRY) |
| **Dry run** | checkbox next to Run, `?dryRun=true`, `--dry-run` | everything is computed, but blocks with side effects (write files, send, emit) are skipped |
| **Undo steps** | ⚙ → + add undo steps (`compensate`) | if a **later** step makes the run fail, the undo steps of all completed steps run in reverse order (saga) |

Every failure names the step path, block, exception and attempts; the Run tab adds a plain explanation.

Example of undo steps (from the dunning run):
```json
{ "id": "letters", "type": "dunning.letters", "params": { "list": "dunnings", "folder": "out/letters" },
  "compensate": [ { "id": "undo_letters", "type": "file.delete", "params": { "path": "out/letters" } } ] }
```
If sending fails for good, the letters and the history are deleted again, so no half-finished state is left.

---

## 8. Data in and out

`data.read` and `data.write` take a **location**; its prefix chooses the format:

| Location | Meaning |
|---|---|
| `csv:examples/open-items.csv` | CSV with header row. Option: `?delimiter=;` |
| `json:out/result.json` | JSON array of objects |
| `memory:dunnings` | kept in the server process (shared by all runs until restart), e.g. to pass data between workflows |
| `out/result.json` | no prefix: the file extension decides |

Another team can add `http:`, `db:`, `excel:` … by contributing a `DataSource`/`DataSink`; no block changes
(see [13.6](#136-data-sources-and-sinks)).

---

## 9. Events and triggers

Workflows can react to each other without knowing each other (choreography):

1. The sender uses the block **emit**: `emit event dunning.finished with dunnings, runDate`.
2. The receiver has a **trigger** (Settings → *+ on event* → `dunning.finished`, then Save).
3. When the event is emitted, every saved workflow with a matching trigger starts. The payload variables
   (`dunnings`, `runDate`) are available as run variables, plus `event` and `eventSource`.

```json
{ "id": "collection-handover", "triggers": [ { "on": "dunning.finished" } ], "steps": [ … ] }
```

- `"on": "dunning.*"` matches every event starting with `dunning.`.
- `"every": "5m"` starts the workflow on a schedule (`30s`, `5m`, `1h`, `2d`; at least 5s). A new run only
  starts when the previous one finished.
- External systems publish events with `POST /events/{name}` and a JSON body as payload.
- **Cycle protection:** an event chain stops after 5 hops (workflow A triggers B triggers A …); the event log
  shows why.
- The Run tab lists recent events and which runs they started.

---

## 10. My Blocks

Any workflow can become a new block, without Java:

1. Build the steps. Where a value should be configurable, type `${param:name}` (e.g. `${param:file}`).
2. **Save as block**: id `my.something`, label with `{name}` for each parameter, defaults.
3. The block appears under **my blocks** in the palette. ✎ opens it for editing (save with the same id
   to update), ✕ deletes it (refused while a workflow uses it).

Stored in `blocks/<id>.json` (example: `examples/blocks/my.clean-emails.json`). My Blocks are validated like
workflows, may use other My Blocks, but never themselves. Inner steps keep their path in the log (`clean/dedupe`).

---

## 11. Observability

| What | Where |
|---|---|
| Event log, variables, failure explanation | Run tab |
| **Data after each step** (first 10 rows) | select a block after a run → Assistant tab |
| Path taken | Graph view |
| Recent runs and events | Run tab, `GET /runs`, `GET /events` |
| **Audit log** (JSON lines, one event per line) | `serve --audit out/audit.jsonl [--audit-events RUN_FAILED,STEP_FAILED]` |
| **Metrics** (runs by outcome; steps, failures, retries, average time per block type) | `GET /metrics` |

Observers only watch: a failing observer never changes a run.

---

## 12. Examples

See **[docs/DEMOS.md](docs/DEMOS.md)** for the full demo guide.

| Workflow | Shows |
|---|---|
| `demo-1-expenses` + `demo-1b-payout` | expense approval with rules; payout workflow starts by itself on `expenses.approved` |
| `demo-2-courses` | course registration: My Block reuse, rules "all matches", capacity check |
| `demo-3-stock` | stock reorder per supplier, runs every 2 minutes |
| `demo-4-grades` | grading scale as rules, grade distribution, retake list |
| `demo-5-resilience` | retry, skip, timeout, compensation, outage switch |
| `demo-6-formats` + `demo-6b-totals` | CSV/JSON/memory, Excel CSV, hand-over through memory and an event |
| `demo-plugin/` → `demo-7-plugin` | a separate plugin project: new blocks, data source, interceptor, observer |
| `clean-registrations` | the basic pipeline: read CSV → normalize → validate → dedupe → write JSON |
| `retry-demo` | `repeat until`, RETRY (succeeds on the 3rd attempt), SKIP |
| `dunning-run` | rules, grouping, `decide`, letters, retry, undo steps, `emit` |
| `collection-handover` | starts by itself on `dunning.finished` and hands level-3 partners to collection |

### Showcase: dunning run (Mahnlauf)
Structured like the two-stage dunning run in SAP FI-CA: a **dunning proposal run** (transaction FPVA)
determines and groups the items, a **dunning activity run** (FPVB) carries out the activities.

| Step | What it does | FI-CA counterpart (simplified) |
|---|---|---|
| `run_date`, `review_limit` | run date 2026-12-20 (fixed for reproducible results), review limit 10 | issue date of the run |
| `read_items` | 10 open items from `examples/open-items.csv` | open items of the business partners |
| `days_overdue` | days overdue per item | days in arrears |
| `dunning_level` | **rules**: dunning block → none, < 10 EUR → none, > 60 days → level 3, > 30 → 2, > 14 → 1 | dunning procedure: levels, dunning lock, minimum amount |
| `select_items` | items with level > 0; the rest → `notDunned` | items not in the proposal |
| `group_by_partner` | one dunning per business partner | dunning grouping → header + items |
| `charges` | **rules**: level 3 → 15 EUR, level 2 → 5 EUR | dunning charges |
| `save_history` | `out/dunning-history.json` (undo: delete) | dunning history (FKKMAKO / FKKMAZE) |
| `route` | **decide**: nothing to dun / more than `reviewLimit` → review / otherwise activities | — |
| `letters`, `send` | letters in `out/letters/` (undo: delete); sending fails once → RETRY; no e-mail → print | dunning activity run |
| `announce` | **emit** `dunning.finished` | follow-up processes (e.g. collection) |

Things to try: set `reviewLimit` to 2 (review path); change rule *Stufe 2* to `daysOverdue > 20`; set
`failFirst` of `send` to 9 (sending fails for good → undo steps delete letters and history); tick **dry run**.

---

## 13. Extending FlowBlocks (developer guide)

### 13.1 Extension points

| You want to … | Implement | Pattern | Registered via |
|---|---|---|---|
| add a processing step | `@FlowBlock` class or `Block` | Command / Adapter | `FlowPlugin.blocks()` |
| add a data format or system | `DataSource` / `DataSink` | Strategy | `FlowPlugin.sources()` / `sinks()` |
| add behaviour around every step (audit, auth, caching …) | `StepInterceptor` | Decorator / chain | `FlowPlugin.interceptors()` |
| watch runs (logging, metrics, alerts) | `RunObserver` | Observer | `FlowPlugin.observers()` |
| teach the assistant domain knowledge | `AdviceRule` | — | `FlowPlugin.adviceRules()` |
| enforce structure of your block | override `Block.validateStep(...)` | — | (part of the block) |

All interfaces are in `at.fhcampus.flowblocks.core`. None of them requires changes to the engine.

### 13.2 A block with annotations (shortest way)
```java
package com.example.flow;

import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.core.annotation.Execute;
import at.fhcampus.flowblocks.core.annotation.FlowBlock;
import at.fhcampus.flowblocks.core.annotation.Param;

@FlowBlock(type = "records.top", label = "keep the top {n} of {list} by {by}", category = "data",
           summary = "Keeps the n records with the highest value in a field.",
           tags = {"top", "best", "highest", "limit"}, example = "top 3 by amount", next = {"json.write"})
public class TopBlock {

    @Param(help = "list", role = ParamRole.UPDATES)   String list = "records";   // initial value = default
    @Param(help = "field to rank by", required = true) String by;
    @Param(help = "how many")                          int n = 3;              // int -> NUMBER

    @Execute
    void run(StepContext ctx) {
        var sorted = new java.util.ArrayList<>(ctx.records(list));
        sorted.sort((a, b) -> new java.math.BigDecimal(String.valueOf(b.get(by)))
                .compareTo(new java.math.BigDecimal(String.valueOf(a.get(by)))));
        ctx.set(list, sorted.subList(0, Math.min(n, sorted.size())));
    }
}
```
Register it with `AnnotatedBlock.of(TopBlock.class)` (see 13.4).

| Annotation | On | Meaning |
|---|---|---|
| `@FlowBlock(type, label, category, summary, tags, example, next, sideEffects)` | class | the block's identity and documentation; `{name}` in the label puts a parameter into the sentence |
| `@Param(help, required, role, type + overrideType)` | field | a parameter; name = field name, default = initial value. `String` → text, `int`/`long`/`double`/`BigDecimal` → number, `boolean` → checkbox, `enum` → choice, `List<String>` → comma list |
| `@Execute` | method | the work; no parameter or one `StepContext`; may throw (the error policy applies) |

A fresh instance is created for every execution, so annotated blocks are stateless by construction.
Built-in examples: `blocks/data/CountRecordsBlock.java`, `blocks/data/SortRecordsBlock.java`.

### 13.3 A block with the interface (full control)
```java
public final class TopBlock implements Block {
    private static final BlockSpec SPEC = BlockSpec.of("records.top", "keep the top {n} of {list} by {by}", "data",
            "Keeps the n records with the highest value.",
            ParamSpec.text("list", false, "records", "list").as(ParamRole.UPDATES),
            ParamSpec.text("by", true, null, "field to rank by"),
            ParamSpec.number("n", false, 3, "how many"))
        .withDoc("Keeps the n records with the highest value in a field.",
                 List.of("top", "best", "highest"), "top 3 by amount", List.of("json.write"));

    @Override public BlockSpec spec() { return SPEC; }
    @Override public boolean hasSideEffects() { return false; }   // true if it writes/sends: skipped in dry runs
    @Override public void execute(StepContext ctx) throws Exception { /* ... */ }
}
```

**What `StepContext` offers:** `text/number/integer/bool/list(name)` (parameters, defaults applied, placeholders
resolved), `raw(name)`, `get/set(variable)`, `records(variable)`, `readData/writeData(location)`, `log(msg)`,
`checkCancelled()`, `sleep(ms)` (honours cancel and timeout), `today()`, `attempt()`, `dryRun()`,
`emit(name, payload)`, `runChildren()` / `children()` / `runSteps(...)` for container blocks.

**Parameter roles** (`ParamRole.READS / WRITES / UPDATES`) tell the assistant which variables a block reads or
creates, so it can warn "uses 'records', but no block above creates it" and show data previews.

### 13.4 Package it as a plugin
```java
public final class ExamplePlugin implements FlowPlugin {
    public String name() { return "example"; }
    public List<Block> blocks() { return List.of(AnnotatedBlock.of(TopBlock.class)); }
    public List<StepInterceptor> interceptors() { return List.of(new TimingInterceptor()); }
    public List<DataSource> sources() { return List.of(new HttpJsonSource()); }
}
```
Create `src/main/resources/META-INF/services/at.fhcampus.flowblocks.core.FlowPlugin` containing
`com.example.flow.ExamplePlugin`, build your jar, and start FlowBlocks with it on the classpath:
```bash
# Windows: use ; instead of :
java -cp "target/flowblocks.jar:example-plugin.jar" at.fhcampus.flowblocks.cli.Main serve
```
The server prints the loaded plugins; `GET /plugins` lists them with data schemes, interceptors and observers.
(`BlockPack` is a `FlowPlugin` that must provide blocks; the built-in packs use it.)

### 13.5 Interceptors (Decorator)
```java
public final class TimingInterceptor implements StepInterceptor {
    @Override
    public void around(StepInvocation call) throws Exception {
        long t0 = System.nanoTime();
        try {
            call.proceed();                      // next interceptor, finally the block
        } finally {
            call.context().log(call.block().type() + " took " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        }
    }
}
```
An interceptor can also *not* call `proceed()` (e.g. block a step by policy). The built-in dry run is an
interceptor that skips blocks with side effects.

### 13.6 Data sources and sinks
```java
public final class HttpJsonSource implements DataSource {
    public String scheme() { return "http"; }
    public List<Map<String, Object>> read(String location, Map<String, String> options, StepContext ctx) throws Exception {
        // location = everything after "http:", options = after "?"
        ...
    }
}
```
Then `read http://api.example.com/items into items` works in every workflow.

### 13.7 Observers
```java
registry.registerObserver((workflowId, runId, event) -> {
    if (event.type() == RunEvent.Type.RUN_FAILED) alertTeam(workflowId, event.message());
});
```
Built-in: `observe/AuditLogObserver` (JSON lines), `observe/MetricsObserver` (`GET /metrics`).

### 13.8 Assistant rules and structural checks
```java
public List<AdviceRule> adviceRules() {
    return List.of((definition, registry) -> /* inspect definition.steps() */ List.of(
            Hint.warning("stepId", "Explain the problem in one sentence.", "suggested.block.type")));
}
```
For hard rules about your block's structure, override `validateStep(step, parentType)` and return messages;
the validator reports them before any run (example: `blocks/core/DecideBlock.java`).

### 13.9 Test your block
```java
@Test void meetsTheContract() { BlockContract.assertValid(AnnotatedBlock.of(TopBlock.class)); }

@Test void keepsTheTopRecords() throws Exception {
    BlockRegistry registry = BlockRegistry.withDiscoveredPacks().register(AnnotatedBlock.of(TopBlock.class));
    try (WorkflowEngine engine = new WorkflowEngine(registry)) {
        Run run = engine.runAndWait(WorkflowDefinition.of("t", List.of(
                StepDefinition.of("read", "csv.read", Map.of("file", "items.csv")),
                StepDefinition.of("top", "records.top", Map.of("by", "amount", "n", 2)))));
        assertEquals(RunStatus.SUCCEEDED, run.status());
        assertEquals(2, ((List<?>) run.variables().get("records")).size());
    }
}
```
`BlockContract` (package `testkit`) checks the rules every block must meet: valid type id, every `{name}` in the
label is a parameter, choice defaults are valid, variable parameters are text, documentation with tags exists.
All built-in blocks are verified by `ExtensibilityTest.everyBuiltInBlockMeetsTheContract`.

---

## 14. Architecture and design patterns

```mermaid
flowchart TB
  UI[Block editor<br/>index.html] -->|REST| API[FlowServer]
  CLI[CLI Main] --> ENG
  API --> ENG[WorkflowEngine<br/>orchestrator]
  API --> TRG[TriggerService<br/>events + schedules]
  API --> AS[Assistant]
  API --> REPO[(workflows/*.json)]
  TRG --> BUS[EventBus]
  ENG --> BUS
  ENG --> VAL[DefinitionValidator]
  ENG --> REG[BlockRegistry]
  REG -->|ServiceLoader| PL[FlowPlugins: core, data, rules, dunning, io, yours]
  PL --> B[Blocks]
  PL --> IO[Sources / Sinks]
  PL --> IC[Interceptors]
  PL --> OB[Observers]
  REG --> MY[My Blocks<br/>blocks/*.json]
```

**What happens per step:** interceptor chain (incl. dry run) → block → timeout watchdog → error policy
(stop / skip / retry) → data preview; if the run fails later, the step's undo steps run (saga).

| Pattern | Where | Why |
|---|---|---|
| **Strategy** | `DataSource`/`DataSink`, `ErrorPolicy` | swap a format or failure behaviour without changing callers |
| **Decorator / chain of responsibility** | `StepInterceptor`, `StepInvocation.proceed()` | add behaviour around every step |
| **Observer** | `RunObserver`, `EventBus` | watch runs / react to events without coupling |
| **Composite** | container blocks, My Blocks (`CompositeBlock`) | groups and single steps share one interface |
| **Adapter** | `AnnotatedBlock` | annotated POJO → `Block` |
| **Plugin / dependency inversion** | `FlowPlugin` + `ServiceLoader` | the engine depends on interfaces, plugins on the engine API |
| **Publish/subscribe (choreography)** | `emit`, triggers | workflows coordinate through events |
| **Saga (orchestration)** | `compensate` | undo completed steps when a later one fails |
| **Template method (in spirit)** | `WorkflowEngine.runStep` | fixed sequence, the block's `execute` is the variable part |

| Package | Responsibility |
|---|---|
| `core` | extension API: `Block`, `BlockSpec`, `ParamSpec`, `StepContext`, `FlowPlugin`, `StepInterceptor`, `RunObserver`, `DataSource/Sink`, `AdviceRule`, `FlowEvent`, `BlockRegistry` |
| `core.annotation` | `@FlowBlock`, `@Param`, `@Execute`, `AnnotatedBlock` |
| `definition` | workflow model, JSON, validation |
| `engine` | execution, runs, events, timeouts, dry run, compensation, `EventBus` |
| `expr` | the safe expression language |
| `coordination` | `TriggerService` (events, schedules) |
| `io` | csv/json/memory sources and sinks, `data.read`, `data.write`, `file.delete` |
| `observe` | audit log and metrics observers |
| `assist` | block search, workflow checks, failure explanations |
| `blocks.*` | built-in blocks (`core`, `data`, `rules`, `dunning`, `custom`) |
| `store` | persistence of workflows |
| `testkit` | `BlockContract` |
| `api`, `cli` | REST server + UI hosting, command line |

---

## 15. How the course challenges are covered

**Challenge 1: configurable flow engine.** Steps and parameters come from the definition (UI, JSON or code);
new blocks via plugins; traceable errors with configurable behaviour; automated tests.

**Challenge 2: from sequence to graph.** `decide` / `when` / `otherwise`, `repeat until` with a mandatory
limit, no-match policy, graph view (see [6](#6-control-flow-branches-and-loops)).

**Challenge 3: extensibility, orthogonal planes, coordination.**

*Three distinct mechanisms:*
| Goal | Mechanism | Pattern |
|---|---|---|
| Extensibility (add/replace behaviour) | `StepInterceptor` chain; blocks via `FlowPlugin`, annotations, My Blocks | Decorator, Adapter, Composite |
| Orthogonal variation | `DataSource`/`DataSink` by scheme; `RunObserver`; error policy & timeout per step | Strategy, Observer |
| Coordination | events + triggers (choreography); compensation (saga) in the orchestrator | Publish/subscribe, Saga |

*The five planes, each varied independently:*
| Plane | Varied by | Without touching |
|---|---|---|
| Input and output | location prefix (`csv:`, `json:`, `memory:`, plugins) | blocks, control flow |
| Step behaviour | blocks, rules, My Blocks | I/O, engine |
| Control flow | `decide`, loops, `if` | blocks |
| Execution policy | `onError`, `timeoutMs`, dry run, `compensate` | blocks, control flow |
| Observability | observers, audit filter, previews, metrics | everything else |

*Component guarantees that hold when parts are replaced or recombined:* a step only sees its context; the
validator checks every definition before it runs; every loop and event chain is bounded; observers cannot change
a run; side-effect blocks are known (dry run); every block meets `BlockContract`.

---

## 16. REST API

| Method | Path | Purpose |
|---|---|---|
| GET | `/` | the editor |
| GET | `/blocks` | all block specs (palette) |
| GET / PUT / DELETE | `/workflows/{id}` | read / validate + save / delete |
| GET | `/workflows` | saved workflows |
| POST | `/workflows/{id}/runs[?dryRun=true]` | start a run (202 + snapshot) |
| GET | `/runs`, `/runs/{id}` | recent runs, one run (status, events, failure, variables, previews) |
| POST | `/runs/{id}/cancel` | cancel (409 if finished) |
| POST | `/validate` | validate without saving |
| GET / POST | `/events`, `/events/{name}` | recent events / publish an event (body = payload) |
| GET | `/files`, `/files/content?path=out/…[&download=1]` | result files below `out/` (nothing outside it) |
| GET | `/metrics`, `/plugins` | statistics / loaded plugins |
| GET / PUT / DELETE | `/custom-blocks[/{type}]` | My Blocks (409 on delete while used) |
| GET | `/assist/search?q=…` | find blocks for a goal |
| POST | `/assist/check`, `/assist/explain` | checks + next blocks / explain a failure |

Example: `curl -X POST localhost:8080/events/dunning.finished -d '{"dunnings":[]}'`

---

## 17. Command line

```text
java -jar target/flowblocks.jar serve    [--port 8080] [--store workflows] [--blocks blocks] [--workdir .]
                                          [--audit out/audit.jsonl] [--audit-events RUN_FAILED,STEP_FAILED]
java -jar target/flowblocks.jar run      <workflow.json> [--workdir dir] [--dry-run] [--audit file]
java -jar target/flowblocks.jar validate <workflow.json>
java -jar target/flowblocks.jar blocks
```
`run` exits with 0 on success, 1 on failure, 2 on an invalid definition.

---

## 18. Tests

`mvn test` (or Maven → Lifecycle → test; or right-click `src/test/java` → *Run All Tests*).

| Test class | Covers |
|---|---|
| `WorkflowEngineTest` | order, parameters, policies, retry, cancel, placeholders, listeners |
| `DefinitionValidatorTest` | validation messages |
| `ControlFlowTest` | `decide`, no-match, `repeat until`, structural rules |
| `ExpressionTest` | the expression language, safety, error positions |
| `RulesAndCustomBlocksTest` | rules, group, dunning example, My Blocks |
| `ExtensibilityTest` | annotations, contract kit, interceptors, dry run, timeout, I/O, observers, previews |
| `CoordinationTest` | events, triggers, cycle limit, compensation |
| `AssistantTest` | block search, checks, explanations |
| `DataBlocksTest` | CSV/JSON blocks |
| `FlowServerTest` | REST API |
| `DemosTest` | every demo runs with the documented results, no assistant warnings, file endpoints |

---

## 19. Troubleshooting

| Problem | Fix |
|---|---|
| `java` / `mvn` not recognised | use the IntelliJ run configuration (section 1) or install JDK 21 / Maven and add them to PATH |
| Port 8080 in use | `serve --port 9090`, or stop the other server |
| Browser shows an old UI | `Ctrl+F5` |
| `File not found` in a run | start the server in the project folder, or pass `--workdir` |
| A workflow is missing in *Open…* | it is not in `workflows/` of the folder you started from |
| Triggers do not fire | save the receiving workflow; triggers only apply to saved workflows of the running server |
| Umlauts look wrong in the terminal | only the console encoding; the files are UTF-8 |
| `Save` refuses | see *Checks* in the Assistant tab; problematic blocks have a `!` badge |

---

## 20. Project structure

```text
flowblocks/
├── pom.xml
├── workflows/          saved workflows (*.json)
├── blocks/             My Blocks (*.json)
├── examples/           example data, workflows and a My Block
├── docs/               screenshots, DEMOS.md (presenter guide)
├── demo-plugin/        separate plugin project ("another team")
├── demo-reset.ps1/.sh  reset the demo state
├── out/                results of runs (created when needed)
└── src/
    ├── main/java/at/fhcampus/flowblocks/   (packages: see section 14)
    ├── main/resources/ui/index.html        the editor (plain HTML/JS, no build step)
    ├── main/resources/META-INF/services/   plugin registration
    └── test/java/…                         JUnit 5 tests
```
