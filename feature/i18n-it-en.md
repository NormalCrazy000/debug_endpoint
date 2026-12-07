# Italian and English UI

The app's UI can be shown in Italian or English. The first time it starts it follows the OS language; after that the
user picks the language from a selector in the sidebar, and the choice is saved and applied at the next start.

## Decisions
- Initial language: Italian if the OS locale's language is `it`, otherwise English. A language saved in the settings wins.
- The selector is a ComboBox "Italiano / English" at the bottom of the sidebar, under SCHEMAS. Each name is written in its own language.
- A change takes effect at the next start: no live switching and no rebuilding of the window. Below the selector a small
  label "Riavvia l'app per applicare" / "Restart the app to apply" appears in the newly chosen language, and disappears if
  the user goes back to the current language.
- The choice is stored in `~/.endpoint-debugger/settings.json` by a new `SettingsStore` in `core/store`. It is written atomically like
  the other stores (`JsonFiles` gains single-object read/write). A missing, corrupt or unknown value falls back to the OS language.
- Texts live in ResourceBundles `messages.properties` (English, also the fallback) and `messages_it.properties` in the app
  module. A class `I18n` in `app.ui` loads them once at startup and exposes `I18n.t(key, args...)` (MessageFormat).
- At startup the JVM default Locale is set to the chosen language, so the JavaFX dialog buttons and the number format in
  the status line follow it.
- Only the app module's texts are translated: labels, tooltips, prompts, column headers, menus, dialog titles, the status
  line and the `CaptureController` status ("paused", "receiving", ...), which the UI maps to a key.
- Technical terms stay in English in Italian too: topic, schema, payload, msg/s, RCVHWM, SBE/PB, format names. The product
  name "Endpoint Debugger" is not translated.

## Out of scope
- Messages of exceptions coming from core, the decoders and zeromq (e.g. filter syntax errors, protoc errors): the dialog title
  is translated, but the detail stays in English.
- Switching the language without a restart.
- Languages other than Italian and English.

## Steps
- [x] 1. `Settings` record and `SettingsStore` in `core/store` (load/save of `settings.json`; `JsonFiles` gets read/write of one
  object) → verify: `SettingsStoreTest`: missing file gives no language, save then load round-trips, a corrupt file is set aside
  and gives no language.
- [x] 2. `Language` (EN/IT, `resolve(saved, osLocale)`) and `I18n` with the two bundles; `EndpointDebuggerApp` loads the
  setting, resolves the language, sets the default Locale and initialises `I18n` before building the UI → verify:
  `LanguageTest` (saved wins, unknown or null falls back to the OS, `it` → IT, anything else → EN) and `I18nTest` (both bundles have
  the same keys, `t` formats arguments, every key used is in the bundle).
- [x] 3. Replace the hard-coded texts in `MainView`, `Sidebar`, `ConnectionPanel`, `BindingsEditor` and `ConnectionTab` (status
  mapping included) with `I18n.t` → verify: a test that maps every `CaptureController` status to a key in both bundles; manual
  check: run the app with `settings.json` set to `it`, then `en`, and see no English text left in Italian (technical terms aside).
- [x] 4. Language selector at the bottom of the sidebar, which saves the choice and shows the restart label → verify: a test
  of the logic deciding whether the label appears (choice ≠ current language); manual check: change language, restart,
  see the new language.
- [x] 5. README: how to change language → verify: reread the section.

## Review
- [x] 6. `bothBundlesHaveTheSameKeys` compares the keys of the two `.properties` files read on their own (today
  `ResourceBundle.keySet()` includes the parent's keys, so a key missing in Italian goes unnoticed) → verify: remove a key from
  `messages_it.properties` and see the test fail, then put it back.
- [x] 7. `Settings` ignores unknown fields, so a valid `settings.json` with an extra field is not set aside as corrupt →
  verify: `SettingsStoreTest`, a file `{"language":"it","other":1}` loads with language `it`.
- [x] 8. Small fixes together: `I18n.t(connected ? ...)` becomes two calls with a literal key, so the used-keys test covers
  them; the rate is rounded with `Math.round` as the old `%,.0f` did (0.5 → 1, not 0); Italian wording
  "Connessione in corso..." and "(in base al templateId)"; "schema" stays invariable in Italian ("SCHEMA", "Schema (*.xml, ...)")
  as decided for technical terms → verify: existing tests green; manual dump of the texts.
