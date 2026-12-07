# Material Dark Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give the JavaFX app a dark, Material-style look ("blu tecnico") and a three-column layout (sidebar · messages · connection panel) arranged by how often each control is used.

**Architecture:** AtlantaFX `PrimerDark` is set as the user-agent stylesheet; `app.css` overrides its color variables and radii with the spec's palette and shapes. `ConnectionTab` keeps all connection logic but builds its configuration widgets into a separate `ConnectionPanel` node, which `MainView` shows in a right column for the selected tab. Small pure classes (`ConnectionState`, `OpenConnections`) carry the new logic so it can be unit-tested like `ConnectionForm` and `DetailState` today.

**Tech Stack:** Java 17, JavaFX 21.0.13 (`javafx.controls`), Gradle (version catalog `gradle/libs.versions.toml`), AtlantaFX 2.0.1, Ikonli 12.3.1 (`ikonli-javafx`, `ikonli-material2-pack`), JUnit + AssertJ.

**Spec:** `docs/superpowers/specs/2026-12-07-material-dark-redesign-design.md`

## Global Constraints

- Dark mode only; no light theme, no theme switcher.
- Only the `app` module and the two READMEs change. No change to `core`, decoders, protocol, demo publisher, `manual-test` code.
- JDK 17: **AtlantaFX must be `2.0.1`**. 2.1.0 is compiled for Java 21 and 3.0.0 for Java 25 (checked: class-file major 65 / 69); they will not load on 17.
- Icons: Ikonli `material2` pack (Google Material Icons, Apache-2.0). Never `materialdesign2`. Icon constants named in this plan were checked against 12.3.1 (`Material2AL`: `ADD`, `CLOSE`, `CHEVRON_LEFT`, `CHEVRON_RIGHT`, `LINK`, `LINK_OFF`, `DELETE_SWEEP`; `Material2MZ`: `PAUSE`, `SAVE`, `SEARCH`).
- Palette (exact): background `#111418`, surface 1 `#1b2026`, surface 2 `#262c35`, on-surface `#e1e2e8`, muted `#8d929c`, accent `#9ecaff`, on-accent `#003258`, selection `#2b3e56`, error `#f2b8b5`, connected `#7fd99a`, idle `#5a5f70`.
- Shapes: column surfaces radius 16–18 px with ~10 px gaps and no borders; buttons, text fields, combo boxes and the filter field fully rounded (pill); list items, selected rows, binding cards radius 12–14 px; section titles small uppercase muted.
- UI text stays in English. System font, no bundled font.
- Native pieces stay native: `FileChooser`, window title bar.
- Behavior kept as is: locking protocol/endpoint/bindings while connected, filter `.invalid` state and tooltip, selection restore in `replaceItems`, the type menu's `loading...` / `(by templateId)` / `(schema error)` prompts. The only intended behavior change: a single click on a saved connection opens it or brings its open tab to the front.
- Existing tests in `app/src/test` keep passing.

## Review Focus

1. **Long names in the 300 px panel** (a topic like `md.quote.eurusd.level2.snapshot.`, a type like `manualtest.very.long.package.OrderSnapshotV2`): the card must not grow wider than the panel or push the ✕ off screen; combos shrink and ellipsize. → manual check in Task 3, step 6.
2. **Saving a tab under the name of another open tab** (two tabs, both saved as `feed`): clicking `feed` in the sidebar must bring exactly one tab forward, the one saved last, and the dot must follow it. → `OpenConnectionsTest.renameOntoTakenNameMovesTheName` in Task 2.
3. **Connecting fails** (schema error, bad port): the dot must go back to idle grey, not stay accent "connecting". → `ConnectionStateTest` covers the mapping; manual check in Task 3, step 6.
4. **Closing the last tab while connected**: the connection closes, the right column hides, the placeholder shows, the sidebar dot turns grey. → `OpenConnectionsTest.removedTabIsNoLongerFound` in Task 2; manual check in Task 4, step 7.
5. **Many topic rows** (8+ bindings): the panel scrolls; `Connect`/`Save` stay pinned at the bottom and visible. → manual check in Task 3, step 6.

---

## File Structure

| File | Responsibility |
|---|---|
| `gradle/libs.versions.toml`, `app/build.gradle.kts` | new dependencies |
| `app/.../app/ui/Theme.java` (new) | installs the base theme, gives `app.css` to scenes and dialogs |
| `app/src/main/resources/.../app/app.css` | palette, radii, every style class below |
| `app/.../app/ui/ConnectionState.java` (new) | `IDLE/CONNECTING/CONNECTED/ERROR` + mapping from a snapshot |
| `app/.../app/ui/StatusDot.java` (new) | small circle whose style class follows a `ConnectionState` |
| `app/.../app/ui/OpenConnections.java` (new) | which open tab belongs to which saved connection name |
| `app/.../app/ui/ConnectionPanel.java` (new) | layout of the right panel (no logic) |
| `app/.../app/ui/ConnectionTab.java` | logic as today; center view; exposes state, name and panel |
| `app/.../app/ui/BindingsEditor.java` | rows become cards |
| `app/.../app/ui/MainView.java` | three columns, empty state, panel swap, open-or-focus |
| `app/.../app/ui/Sidebar.java` | section headers with ＋, dots, chips, single-click open |
| `README.md`, `manual-test/README.md` | new positions and gestures |

(`app/...` = `app/src/main/java/com/endpointdebugger`.)

---

### Task 1: Dark theme base

**Files:**
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts`
- Create: `app/src/main/java/com/endpointdebugger/app/ui/Theme.java`
- Modify: `app/src/main/resources/com/endpointdebugger/app/app.css`
- Modify: `app/src/main/java/com/endpointdebugger/app/EndpointDebuggerApp.java`, `Sidebar.java:109`, `ConnectionTab.java:417-441` (the three dialogs)
- Test: `app/src/test/java/com/endpointdebugger/app/ui/ThemeTest.java`

**Interfaces:**
- Produces: `final class Theme` (package `com.endpointdebugger.app.ui`, public) with
  - `public static void install()` — `Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet())`
  - `public static String stylesheet()` — external form of `/com/endpointdebugger/app/app.css`
  - `public static void apply(Scene scene)` — adds `stylesheet()` to the scene
  - `static <T extends Dialog<?>> T style(T dialog)` — adds `stylesheet()` to `dialog.getDialogPane().getStylesheets()`, returns the dialog
- Produces (CSS classes later tasks use): `surface` (surface-1 card, radius 18), `surface-2`, `section-title`, `muted`, `chip`, `primary` (accent button), `icon-button`, `status-line`, `dot`, `dot-idle`, `dot-connecting`, `dot-connected`, `dot-error`, `failed-row`, `binding-card`, `hex`, `invalid`.

- [ ] **Step 1: Write the failing test**

```java
class ThemeTest {
    @Test
    void stylesheetIsOnTheClasspath() {
        assertThat(Theme.stylesheet()).endsWith("com/endpointdebugger/app/app.css");
    }

    @Test
    void stylesheetCarriesThePalette() throws Exception {
        String css = new String(Theme.class.getResourceAsStream("/com/endpointdebugger/app/app.css").readAllBytes(),
                StandardCharsets.UTF_8).toLowerCase();
        assertThat(css).contains("#111418", "#1b2026", "#262c35", "#e1e2e8", "#8d929c", "#9ecaff", "#003258",
                "#2b3e56", "#f2b8b5", "#7fd99a", "#5a5f70");
        assertThat(css).contains(".dot-idle", ".dot-connecting", ".dot-connected", ".dot-error",
                ".invalid", ".hex", ".binding-card", ".failed-row");
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:test --tests '*ThemeTest'`
Expected: FAIL, `Theme` does not exist.

- [ ] **Step 3: Add the dependencies**

In `libs.versions.toml`: versions `atlantafx = "2.0.1"`, `ikonli = "12.3.1"`; libraries `atlantafx-base = { module = "io.github.mkpaz:atlantafx-base", version.ref = "atlantafx" }`, `ikonli-javafx = { module = "org.kordamp.ikonli:ikonli-javafx", version.ref = "ikonli" }`, `ikonli-material2 = { module = "org.kordamp.ikonli:ikonli-material2-pack", version.ref = "ikonli" }`. In `app/build.gradle.kts` add the three as `implementation`.

- [ ] **Step 4: Implement `Theme` and rewrite `app.css`**

`app.css`, in `.root`: map AtlantaFX variables to the palette — `-color-bg-default: #111418`, `-color-bg-subtle: #1b2026`, `-color-bg-overlay: #1b2026`, `-color-bg-inset: #111418`, `-color-fg-default: #e1e2e8`, `-color-fg-muted: #8d929c`, `-color-fg-subtle: #8d929c`, `-color-border-default: #262c35`, `-color-border-muted: #1b2026`, `-color-accent-fg: #9ecaff`, `-color-accent-emphasis: #9ecaff`, `-color-accent-muted: #2b3e56`, `-color-accent-subtle: #2b3e56`, `-color-danger-fg: #f2b8b5`, `-color-success-fg: #7fd99a`. Leave `-color-fg-emphasis` as is (AtlantaFX uses it for text on every emphasis background); `.primary` sets its own `-color-button-bg: #9ecaff; -color-button-fg: #003258`. Then radii: `.button, .toggle-button, .text-field, .combo-box, .menu-button` → `-fx-background-radius: 10em; -fx-border-radius: 10em;`; `.list-cell, .table-row-cell, .tree-cell` selected → radius 12; plus the classes in Interfaces. Read the AtlantaFX 2.0.1 `primer-dark.css` inside the jar for the exact selectors whose radius must be raised (it uses `4px`/`4px, 3px` almost everywhere). Keep `.text-field.invalid` (border `#f2b8b5`) and `.hex` (monospace).

- [ ] **Step 5: Wire it in**

`EndpointDebuggerApp.start`: `Theme.install()` before building the view; replace the stylesheet line with `Theme.apply(scene)`. Wrap the `Alert` in `Sidebar.addSchema`, the `TextInputDialog` in `ConnectionTab.save` and the `Alert` in `ConnectionTab.error` with `Theme.style(...)`.

- [ ] **Step 6: Run tests**

Run: `./gradlew :app:test`
Expected: PASS, all app tests.

- [ ] **Step 7: Look at it**

Run: `./gradlew :app:run`. Expected: dark window, old layout, rounded controls; open the schema-add error (pick a `.txt` by typing its name) and see a dark dialog.

- [ ] **Step 8: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src
git commit -m "feat(app): dark AtlantaFX theme with the blu tecnico palette"
```

---

### Task 2: Connection state and open-tab bookkeeping

**Files:**
- Create: `app/.../app/ui/ConnectionState.java`, `StatusDot.java`, `OpenConnections.java`
- Test: `app/src/test/java/com/endpointdebugger/app/ui/ConnectionStateTest.java`, `OpenConnectionsTest.java`

**Interfaces:**
- Consumes: `ViewSnapshot` (`com.endpointdebugger.app`), CSS classes `dot`, `dot-*` from Task 1.
- Produces:
  - `enum ConnectionState { IDLE, CONNECTING, CONNECTED, ERROR; static ConnectionState of(ViewSnapshot v); String styleClass(); }` — `of` returns `ERROR` when `v.sessionInfo()` has key `"error"`, else `CONNECTED`. `styleClass()` returns `"dot-idle"`, `"dot-connecting"`, `"dot-connected"`, `"dot-error"`.
  - `final class StatusDot extends Circle { StatusDot(); void setState(ConnectionState s); }` — radius 4, style class `dot` plus exactly one `dot-*` class.
  - `final class OpenConnections<T>`: `Optional<T> find(String name)`, `void rename(T tab, String newName)` (null-safe for a first save), `void remove(T tab)`, `Optional<String> nameOf(T tab)`. A name maps to at most one tab: renaming onto a taken name moves the name to the renamed tab.

- [ ] **Step 1: Write the failing tests**

```java
class ConnectionStateTest {
    private static ViewSnapshot snap(Map<String, String> info) {
        return new ViewSnapshot(List.of(), 0, 0, 0, "receiving", info);
    }

    @Test
    void liveControllerIsConnectedUnlessItReportsAnError() {
        assertThat(ConnectionState.of(snap(Map.of()))).isEqualTo(ConnectionState.CONNECTED);
        assertThat(ConnectionState.of(snap(Map.of("RCVHWM", "1000")))).isEqualTo(ConnectionState.CONNECTED);
        assertThat(ConnectionState.of(snap(Map.of("error", "boom")))).isEqualTo(ConnectionState.ERROR);
    }

    @Test
    void eachStateHasItsOwnStyleClass() {
        assertThat(Arrays.stream(ConnectionState.values()).map(ConnectionState::styleClass))
                .containsExactly("dot-idle", "dot-connecting", "dot-connected", "dot-error");
    }
}

class OpenConnectionsTest {
    @Test
    void unsavedTabIsNotFound() {
        OpenConnections<String> open = new OpenConnections<>();
        assertThat(open.find("feed")).isEmpty();
    }

    @Test
    void savedTabIsFoundByName() {
        OpenConnections<String> open = new OpenConnections<>();
        open.rename("tab1", "feed");
        assertThat(open.find("feed")).contains("tab1");
        assertThat(open.nameOf("tab1")).contains("feed");
    }

    @Test
    void renameMovesTheTabToItsNewName() {
        OpenConnections<String> open = new OpenConnections<>();
        open.rename("tab1", "feed");
        open.rename("tab1", "feed-2");
        assertThat(open.find("feed")).isEmpty();
        assertThat(open.find("feed-2")).contains("tab1");
    }

    @Test
    void renameOntoTakenNameMovesTheName() {
        OpenConnections<String> open = new OpenConnections<>();
        open.rename("tab1", "feed");
        open.rename("tab2", "feed");
        assertThat(open.find("feed")).contains("tab2");
        assertThat(open.nameOf("tab1")).isEmpty();
    }

    @Test
    void removedTabIsNoLongerFound() {
        OpenConnections<String> open = new OpenConnections<>();
        open.rename("tab1", "feed");
        open.remove("tab1");
        assertThat(open.find("feed")).isEmpty();
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:test --tests '*ConnectionStateTest' --tests '*OpenConnectionsTest'`
Expected: FAIL, classes missing.

- [ ] **Step 3: Implement the three classes** as specified in Interfaces. `OpenConnections` keeps a `LinkedHashMap<String, T>`; no JavaFX types in it.

- [ ] **Step 4: Run tests**

Run: `./gradlew :app:test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src
git commit -m "feat(app): connection state, status dot and open-tab bookkeeping"
```

---

### Task 3: Connection tab split into center view and right panel

**Files:**
- Create: `app/.../app/ui/ConnectionPanel.java`
- Modify: `app/.../app/ui/ConnectionTab.java`, `app/.../app/ui/BindingsEditor.java`

**Interfaces:**
- Consumes: `Theme.style`, `ConnectionState`, `StatusDot` (Tasks 1–2).
- Produces, on `ConnectionTab` (package-private):
  - `ReadOnlyObjectProperty<ConnectionState> stateProperty()` — `CONNECTING` in `doConnect` before `Background.run`; `IDLE` on failed connect and in `doDisconnect`; `ConnectionState.of(v)` on each `refresh()`.
  - `ConnectionPanel panel()` — the right panel for this tab.
  - `BooleanProperty panelCollapsedProperty()` — per-tab collapse state, default `false`.
  - `String connectionName()` — current `name`, null until saved.
  - constructor's `Consumer<ConnectionConfig> onSaved` unchanged; `MainView` calls `OpenConnections.rename` from it.
- Produces `final class ConnectionPanel extends VBox` with `ConnectionPanel(ComboBox<ProtocolPlugin> protocol, Label endpointPrefix, TextField host, TextField port, BindingsEditor bindings, ToggleButton connect, Button save, BooleanProperty collapsed)`; layout only.
- Produces on `BindingsEditor`: `Node addButton()` — the `＋` that today is `+ topic`, so the panel can put it in the section header. `rows()`, `setRows`, `setEditable` unchanged.

- [ ] **Step 1: Bindings as cards**

`BindingRow` becomes a `VBox` with style class `binding-card`: line 1 = `topic` (grows) + remove icon button (`Material2AL.CLOSE`, tooltip `Remove this topic`); line 2 = `format` + `schema`; line 3 = `type`. Combos get `setMaxWidth(Double.MAX_VALUE)`, `setMinWidth(0)`, grow in their line. Drop the `Topic` label (prompt text `topic prefix` stays). All listeners, `typeGeneration`, `pendingType`, `loadingType` logic untouched. The rows live in a `ScrollPane` (fit-to-width, no horizontal bar).

- [ ] **Step 2: `ConnectionPanel` layout**

Top to bottom: header row (`section-title` "CONNECTION", spacer, collapse icon button `Material2AL.CHEVRON_RIGHT`); `protocol` (max width); endpoint row (`endpointPrefix`, `host` grows, `:`, `port`); header row ("TOPIC → SCHEMA", spacer, `bindings.addButton()`); `bindings` (vgrow ALWAYS); `connect` (style class `primary`, full width, icon `Material2AL.LINK` / text `Connect`, `Disconnect` with `Material2AL.LINK_OFF` while connected); `save` (full width, icon `Material2MZ.SAVE`). Style class `surface`, pref width 300. When `collapsed` is true the panel shows only a 44 px strip with `Material2AL.CHEVRON_LEFT` that sets it back to false.

- [ ] **Step 3: Center view in `ConnectionTab.buildContent`**

Content = `VBox`: filter row (`filter` with a `Material2MZ.SEARCH` icon on its left, pill, grows; `pause` with `Material2MZ.PAUSE` + `Pause`; `clear` with `Material2AL.DELETE_SWEEP` + `Clear`; no `Filter:` label); the table in a `surface`; tree and hex side by side in a horizontal `SplitPane`, each in a `surface` with a `section-title` ("DECODED", "HEX"); a `status-line` HBox: `StatusDot` bound to `stateProperty()`, then `status`, `rate`, `dropped`, `hwm` separated by ` · `. Failed rows get style class `failed-row` via a `rowFactory` (keep the `⚠` text). The tab's graphic is another `StatusDot` bound to the state. **For this task only**, put `panel()` to the right of that VBox in an `HBox` so the app stays usable; Task 4 moves it.

- [ ] **Step 4: Run tests**

Run: `./gradlew :app:test`
Expected: PASS (no logic changed).

- [ ] **Step 5: Run the app with the demo publisher**

Run in two terminals: `./gradlew :demo-publisher:run --args="--port 5556 --rate 1000"` and `./gradlew :app:run`. Open a new connection, bind `prices.` → sbe → `market-data.xml` (register `samples/market-data.xml` first) and `trades.` → protobuf → `samples/proto/trade.proto` → `sample.Trade`, connect.
Expected: rows arrive, dot green, every 1000th row in the error color, tree and hex fill on selection, filter `symbol = EURUSD` works and `symbol =` turns the field red.

- [ ] **Step 6: Review Focus checks**

- Topic `md.quote.eurusd.level2.snapshot.` and a long type: the card stays within 300 px, ✕ visible.
- Add 8 topic rows: the list scrolls, `Connect` and `Save` stay visible.
- Set port `1` on a protobuf row with no type and press Connect: error dialog is dark, dot back to grey.

- [ ] **Step 7: Commit**

```bash
git add app/src
git commit -m "feat(app): connection panel and card bindings; monitoring view with status line"
```

---

### Task 4: Three-column window and sidebar

**Files:**
- Modify: `app/.../app/ui/MainView.java`, `app/.../app/ui/Sidebar.java`, `app/.../app/ui/ConnectionTab.java` (remove the temporary HBox from Task 3)

**Interfaces:**
- Consumes: `ConnectionTab.stateProperty()`, `panel()`, `panelCollapsedProperty()`, `connectionName()`; `OpenConnections<ConnectionTab>`; `StatusDot`, `ConnectionState`.
- Produces: `Sidebar(ConnectionStore store, SchemaLibrary schemaLibrary, Consumer<ConnectionConfig> onOpen, Runnable onNew, ObservableMap<String, ConnectionState> states)`; `Sidebar.reload()` and `schemas()` unchanged.

- [ ] **Step 1: `MainView` layout**

`HBox` (spacing 10, padding 10, style class on root for the background): `sidebar` (pref width 240) · center (`StackPane` of `tabs` and a placeholder `Label` "No connection open. Pick a saved one or press ＋.", placeholder visible only when `tabs` is empty; grows) · right column (holds the selected tab's `panel()`; `visible`/`managed` bound to "tabs not empty"). Remove the `+ New connection` bar; `onNew` passed to `Sidebar` opens the same default config it opens today.

- [ ] **Step 2: Open or focus**

`MainView.open(cfg)`: `cfg.name() != null` and `openConnections.find(cfg.name())` present → select that tab; otherwise create it, and if `cfg.name() != null` call `openConnections.rename(tab, cfg.name())`. On save (the `onSaved` callback) call `openConnections.rename(tab, saved.name())` then `sidebar.reload()`. On tab close: `openConnections.remove(tab)`.

- [ ] **Step 3: States map**

`MainView` keeps an `ObservableMap<String, ConnectionState>`: for each tab, a listener on `stateProperty()` writes `states.put(name, state)` when the tab has a name; rename moves the entry; close removes it. Names not in the map show `IDLE`.

- [ ] **Step 4: Sidebar**

Header rows: `section-title` "CONNECTIONS" + `＋` icon button (`Material2AL.ADD`, tooltip `New connection`, runs `onNew`); "SCHEMAS" + `＋` (tooltip `Add schema`, runs `addSchema`). Connection cells: `StatusDot` (state from `states`, `IDLE` if absent) + name; the list calls `refresh()` on map changes. Schema cells: name + `chip` with `SBE` for `sbe`, `PB` for `protobuf`. Opening: `setOnMouseClicked` with `PRIMARY` and `getClickCount() == 1` and an item under the mouse → `onOpen`. Context menus unchanged. Remove the bottom `+ Add` button. Style class `surface`.

- [ ] **Step 5: Panel swap**

On `tabs` selection change, put the selected tab's `panel()` into the right column. Remove the temporary HBox from Task 3 (tab content is the center VBox only).

- [ ] **Step 6: Run tests**

Run: `./gradlew :app:test`
Expected: PASS.

- [ ] **Step 7: Run the app and check the spec states**

Same setup as Task 3, step 5. Check:
- Start: placeholder in the center, no right column.
- `＋` next to CONNECTIONS opens a tab; the right column appears.
- Save as `demo`; click `demo` in the sidebar: the same tab comes forward, no duplicate.
- Two tabs saved as `feed`: one click brings the last-saved one forward (Review Focus 2).
- Connected tab: green dot in sidebar, tab title and status line.
- Collapse the panel on one tab, switch tabs, come back: each keeps its own state.
- Close the last tab while connected: placeholder back, right column gone, dot grey (Review Focus 4).
- Take screenshots of: empty, connected with rows, failed row selected, invalid filter, panel collapsed, an error dialog. If no screenshot tool is available, ask the user to take them.

- [ ] **Step 8: Commit**

```bash
git add app/src
git commit -m "feat(app): three-column window, sidebar headers with add buttons, single-click open"
```

---

### Task 5: Documentation

**Files:**
- Modify: `README.md` (section "Using the app"), `manual-test/README.md`

- [ ] **Step 1: `README.md`**

"Using the app": the window has three columns. Schemas: `＋` next to `Schemas` in the left column. New connection: `＋` next to `Connections`. Endpoint, topics (`＋` next to `Topic → schema`), `Connect` and `Save` are in the right panel, which `⇥` collapses. Saved connections open with a single click; an open one is brought to the front. Filter, `Pause`, `Clear` sit above the table; status at the bottom.

- [ ] **Step 2: `manual-test/README.md`**

Redraw the ASCII sketches (left column around line 62, tab around lines 89 and 101) to the three-column layout. Replace: `+ Add` "at the bottom of the left column" → `＋` next to `Schemas` (lines 58, 75, 76, 224, 225); `+ New connection` "at the top" → `＋` next to `Connections` (86); `+ topic` → `＋` next to `Topic → schema` (91, 96); "In the bar below the topic rows" → "in the status line at the bottom" (108); "double-click it to reopen" → "click it to open" (119, 180); `the Filter: field` → `the filter field above the table` (170). Expected values and checklist content stay the same.

- [ ] **Step 3: Check nothing stale is left**

Run: `grep -nE "\+ Add|\+ New connection|\+ topic|double-click|Filter:" README.md manual-test/README.md`
Expected: no output.

- [ ] **Step 4: Commit**

```bash
git add README.md manual-test/README.md
git commit -m "docs: describe the three-column layout and single-click open"
```
