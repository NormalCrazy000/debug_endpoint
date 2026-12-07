# Material dark redesign — design

Date: 2026-12-07

## Intent

The current UI is the stock JavaFX Modena look with almost no styling (`app.css` has two rules). The owner finds it too bare and not intuitive. The goal is a modern, softer look in **dark mode only**, in a Material Design style, and a **rearrangement of the controls by how often they are used**: configuring a connection happens now and then, while watching messages (filter, pause, clear, select a row, read the tree and hex) happens all the time.

## Goals

- A dark theme with Material-like forms: layered surfaces instead of borders, generous corner radii, pill-shaped buttons and inputs, real icons.
- A three-column window (layout "C", chosen by the owner):
  - **left**: saved connections and the schema library;
  - **center**: the open connections as tabs, and for the selected tab only what is used while monitoring;
  - **right**: a collapsible panel holding everything that defines the connection.
- Every "create" action sits next to the thing it creates.
- The same look everywhere, popups and dialogs included.

## Non-goals

- No light theme, no theme switcher.
- No change to capture, decoding, filtering, storage or any `core`/decoder/protocol module.
- No new features beyond the layout and look described here. The only behavior change is how a saved connection opens (see Left column).

## Anti-goals

- Leftover Modena pieces: a white dialog, a light scrollbar or a grey bevelled button inside the dark UI.
- Configuration crowding the message table. The center column belongs to the messages.
- Behavior the existing tests and the manual test rely on changing silently: locking while connected, the filter's invalid state, the selection restore, the `loading...` type menu. The agreed single-click open is the only intended change.

## Constraints

- JavaFX 21 (`javafx.controls`), JDK 17, Gradle, `app` module only.
- Project license is MIT; new dependencies must be compatible: AtlantaFX (MIT), Ikonli (Apache-2.0), Ikonli `material2` pack, Google Material Icons (Apache-2.0). Do not use the `materialdesign2` (Pictogrammers) pack.
- Existing tests in `app/src/test` keep passing; `ConnectionForm`, `DetailState`, `MessageTypeCache`, `SchemaNaming` and `CaptureController` keep their logic.

## Approaches

1. **Hand-written theme over Modena.** Zero dependencies and full control, but every control (table, tree, combo popups, scrollbars, context menus, tooltips, dialogs) must be restyled by hand, and Modena details tend to leak through.
2. **AtlantaFX + our palette on top, Ikonli for icons.** All controls, popups and dialogs are already flat and consistent; colors are CSS variables we override; radii are raised by us. Costs two dependencies, and AtlantaFX's own look is "GitHub Primer", so the Material character comes from our overrides. Releases have slowed but it supports JavaFX 21.
3. **MaterialFX.** Rejected: it replaces standard controls with its own classes, its dark mode is weak and its JavaFX compatibility has been uneven.

**Chosen: 2** (owner's pick, on Claude's recommendation), because it gives a polished result in every corner with the least CSS.

## Decided by the owner

- Layout C (three columns, right panel collapsible).
- The detailed placement shown in the mockup (below), accepted as is.
- Palette "blu tecnico".
- AtlantaFX as the base.

### Palette "blu tecnico"

| Token | Value | Use |
|---|---|---|
| background | `#111418` | window |
| surface 1 | `#1b2026` | columns, table, tree, hex, right panel |
| surface 2 | `#262c35` | inputs, binding cards, secondary buttons, list items on hover |
| on-surface | `#e1e2e8` | text |
| muted | `#8d929c` | labels, prompts, status line, column headers |
| accent | `#9ecaff` | primary button, focus, the active tab, links |
| on-accent | `#003258` | text on the primary button |
| selection | `#2b3e56` | selected row / list item |
| error | `#f2b8b5` | rows that failed to decode, invalid filter |
| connected | `#7fd99a` | the "connected" dot |
| idle | `#5a5f70` | the "not connected" dot |

### Shape

- Column surfaces: radius 16–18 px, separated by ~10 px gaps on the background, no borders.
- Buttons, text fields, combo boxes, the filter field: fully rounded (pill).
- List items, table rows' selection, binding cards: radius 12–14 px.
- Section titles ("CONNECTIONS", "SCHEMAS", "TOPIC → SCHEMA"): small uppercase muted labels.

## Layout

```
┌ CONNECTIONS   ＋ ┐┌ [● prices-feed ✕] [○ trades ✕]   ┐┌ CONNECTION         ⇥ ┐
│ ● prices-feed    ││ 🔍 filter……………… ⏸ Pause 🗑 Clear ││ [ZeroMQ SUB ▾]       │
│ ○ trades         ││ Time  Topic  Type  Size          ││ tcp:// host : port   │
│                  ││ … message rows …                 ││ TOPIC → SCHEMA   ＋  │
│ SCHEMAS       ＋ ││ ⚠ failed row (error color)       ││ ┌ prices.        ✕ ┐ │
│ quote.xml  SBE   ││┌ decoded tree ──────┐┌ hex ────┐ ││ │ sbe · quote.xml  │ │
│ order.proto PB   │││                    ││         │ ││ │ (by templateId)  │ │
└──────────────────┘│└────────────────────┘└─────────┘ ││ └──────────────────┘ │
                    │● receiving · 1,020 msg/s · dropped 0 · RCVHWM 1000      ││ [ ■ Disconnect ]     │
                    └──────────────────────────────────┘│ [ Save ]             │
                                                        └──────────────────────┘
```

### Left column (`Sidebar`)

- Section "CONNECTIONS" with a `＋` icon button in its header: opens a new, unsaved connection tab (replaces today's `+ New connection` above the tabs, which is removed).
- Each saved connection shows a status dot: `connected` color if a tab for it is open and connected, `idle` otherwise.
- Section "SCHEMAS" with a `＋` icon button in its header: adds a schema (replaces today's `+ Add` at the bottom). Each schema shows its name and a small format chip (`SBE` / `PB`).
- **A single click on a saved connection opens it; if a tab for it is already open, that tab is brought to the front instead of opening a duplicate** (owner's decision; replaces today's double-click, which opened a new tab every time). A tab is matched to a saved connection by name, and stays matched after `Save` (including a save under a new name).
- Context menus (Delete / Remove) stay.

### Center column (per tab)

- The `TabPane` of open connections. Each tab title has the status dot.
- Top row: the filter field (search icon, pill, prompt `filter, e.g. symbol = EURUSD`, same tooltip and invalid behavior as today), then `Pause` (toggle, icon + text) and `Clear` (icon + text). The `Filter:` label goes away; the search icon and prompt replace it.
- The message table (columns unchanged; failed rows in the error color with the ⚠ sign).
- Below, the decoded tree and the hex dump side by side (as today), in their own surfaces with small titles.
- Bottom status line, muted, one line: dot + status text + msg/s + dropped + RCVHWM (the existing `status`, `rate`, `dropped`, `hwm` values, now in one place).

### Right panel (per tab)

- Header "CONNECTION" with a collapse button (`⇥`). Collapsed, the panel shrinks to a thin strip with a reopen button (`⇤`); the state is per tab.
- Protocol combo, then the endpoint (`tcp://` prefix, host, `:`, port).
- "TOPIC → SCHEMA" with a `＋` in its header (replaces `+ topic` below the rows).
- Each binding is a card instead of a single row: topic field and a remove `✕` on the first line; format, schema and message type on the following line(s). The rows scroll if they exceed the panel height.
- At the bottom: the primary `Connect` / `Disconnect` toggle (accent, full width) and `Save` (secondary, full width).
- While connected, protocol, endpoint and bindings are disabled, exactly as today.

### Structure and states (Claude's calls)

- **The right panel lives outside the `TabPane`**, as its own full-height column, as in the accepted mockup: the tab strip spans only the center column. `MainView` shows the panel of the selected tab, each with its own collapse state. This means splitting today's `ConnectionTab` into a monitoring view (center) and a connection panel (right) that share one connection's state.
- **No tab open** (the app's start state): the center shows a placeholder ("No connection open. Pick a saved one or press ＋.") and the right column is hidden.
- **Status dot**, the same four states in the sidebar, the tab title and the status line: `idle` grey `#5a5f70` (not connected), accent `#9ecaff` (connecting, including the protoc wait), `connected` green `#7fd99a` (connected and receiving or waiting), error `#f2b8b5` (the controller reports `error: …`).
- **Native pieces are exempt** from the "no white dialog" anti-goal: the schema `FileChooser` and the window title bar belong to the operating system and stay as they are. No in-app file picker, no custom title bar.

## Theme wiring

- Set AtlantaFX's dark theme as the user-agent stylesheet at startup (`Application.setUserAgentStylesheet(...)`), so that every scene — dialogs included — gets the dark base.
- Override AtlantaFX's color variables and radii in `app.css` with the palette and shapes above. Dialogs (`Alert`, `TextInputDialog`) must also receive `app.css` so they use our palette, not AtlantaFX's defaults.
- Keep the existing `.invalid` and `.hex` rules, restyled to the palette (the invalid filter uses the error color; the hex stays monospaced).

## Docs

- `README.md`, section "Using the app": update the button names and positions (`＋` next to Connections and Schemas, the right panel, `＋` for topics).
- `manual-test/README.md`: update the ASCII sketches and every instruction that names a button position (`+ Add` "at the bottom of the left column", `+ New connection` "at the top", `+ topic`, the `Filter:` field), and "double-click to reopen" becomes "click to open".

## Left to the builder

- Exact AtlantaFX base theme to extend (PrimerDark, NordDark, …) and the variable names to override.
- Which Material icon goes on which button.
- Exact panel widths, split positions and spacing, within the shapes above.
- How the sidebar learns which connections are connected (e.g. a callback or observable from `MainView`).
- How a binding card lays out format / schema / type within the panel width.
- Visual check: run the app with the demo publisher and take screenshots of the main states (empty, connected with rows, failed row selected, invalid filter, panel collapsed, an error dialog).
