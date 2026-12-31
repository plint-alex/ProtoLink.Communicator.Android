# Notes and Cloud sync

See the full design doc:

[notes-and-cloud-sync.md](../../ProtoLink.Communicator.Windows/docs/notes-and-cloud-sync.md)

Summary: Notes writes disk; Cloud syncs mapped folders via hash reconcile. **Map** runs an immediate full reconcile into the existing cloud folder. Local-only push never seeds empty metadata (upgrades to full reconcile). Force Upload / Force Download live under Settings → Mapped folders.

**Sibling files (decision E5 / E5a, Android):** Notes may show a local **Folder files** list under the open page — **direct-child files only** via SAF (`NotesSiblingFiles` + `SafTreeLister`; exclude `index.html`/`index.htm`; do **not** list directories already in the left Notes tree). VIEW-intent open; soft-empty if the folder URI is gone. Same mental model as Windows `NotesSiblingFiles` (no shared binary across repos). Still no sync chrome in that panel.

**E6 discoverability (Android):** Cloud hub **Add local folder to Cloud…** opens a SAF → create/pick Cloud folder → same `mapFolder` / MappingStore path (create happens *before* map). Open-folder **Map this Cloud folder…** remains (AT-C8). Notes shows a one-line nudge when the Notes root URI is not under any mapping. Settings may deep-link the wizard but is not the only entry. Spec: Agents `docs/features/entity-navigation/map-local-folder-ux`.

**Wizard open path (Android ≥1.0.132):** candidate pick-list uses **interactive-bounded** `GetEntities` only (`CloudInteractiveListing.MAX_PAGES` × page size) — never SameNamed cross-CloudRoot discovery before showing the dialog (that hang class was AT-NMR-7 / Notes nudge silent). Create-new same-name prefer is parent-local + interactive pages; cross-root duals stay on Sync heal. Failures surface Cloud status (Opening map wizard… / parent missing / open failed) — not a silent return. Fast-path `ensureWizardCloudRoot` when My Cloud is already known.

**Android Notes roots (E11):** ordered `AppSettings.notesRootUris` + `lastSelectedNotesRootUri` (legacy single `notesRootUri` migrates to a one-item list on load/save via `NotesRootSettings`). Notes chrome Add/Remove/Select; Remove drops the URI from the list only (SAF contents kept). Per-root muted **Not in Cloud yet** cue when outside any mapping (`LocalUriCoverage`); Map opens the existing E6 wizard. Spec: Agents `docs/features/entity-navigation/notes-multi-folder-roots`. Browse/edit stay offline for every root without login.

**SRC1 mapped Sync resume (Android):** persist a per-mapping pass cursor in sidecar `mapped-sync-resume-cursor.json` under `filesDir` (pipeline step + relative path + item + settled folders). Incomplete Sync continues from that cursor; `reconcileAll` must not always `walkRemote(mapping, "", …)` when that mapping’s cursor is unsettled. From-start only after that mapping’s previous pass completed and LastSync stamped. Same-folder overlapping `syncNow` / interval coalesces (`deferredFull`). Force preempt and BF1 Cancel persist the cursor; the next Sync resumes. Completing one mapping does not force an incomplete sibling from start. Do not stamp LastSync while that mapping’s cursor stays unsettled. NFR-SYNC-1 missing path still soft-fails. Spec: Agents `docs/features/entity-navigation/sync-resume-continue-src1`.
