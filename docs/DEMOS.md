# Demos: Was FlowBlocks kann

Sieben Demos, jede zeigt andere Stärken, **alle auf derselben Engine**. Die Demos 1–6 kommen ganz ohne neuen
Java-Code aus, Demo 7 zeigt die Erweiterung durch ein fremdes Team.

| # | Demo (in **Open…**) | Fachlich | Zeigt technisch |
|---|---|---|---|
| 1 | Demo 1: Expense approval | Reisekostenabrechnung | Regeln mit Variable, Aufteilen, Gruppieren, `decide`, Undo-Schritt, **Ereignis → zweiter Workflow startet selbst** |
| 2 | Demo 2: Course registration | Kursanmeldung | **My Block** wiederverwendet, Regeln „all matches“, Sortieren, Zählen, Kapazitätsprüfung |
| 3 | Demo 3: Stock reorder | Lager-Nachbestellung | Formeln, Dringlichkeitsregeln, Bestellung pro Lieferant, **läuft alle 2 Minuten von selbst** |
| 4 | Demo 4: Grade evaluation | Notenauswertung | Prozent-Formel, österreichische Notenskala als Regeln, Notenverteilung, Nachprüfungsliste |
| 5 | Demo 5: Resilience | Bericht mit unzuverlässigen Diensten | RETRY, SKIP, **Timeout**, **Kompensation (Saga)**, Ausfall-Schalter |
| 6 | Demo 6: Data formats | Datenaustausch | CSV ↔ JSON ↔ Server-Speicher, Excel-taugliche CSV, Übergabe an einen zweiten Workflow |
| 7 | Demo 7: Plugin from another team | Datenschutz-Bericht | **Neues Plugin**: neue Blöcke, neues Datenformat, Interceptor, Observer – Engine unverändert |

Dazu die bestehenden Beispiele: *Clean registrations* (Grundlagen), *Error policies demo*, *Dunning run (Mahnlauf)*
mit *Collection hand-over*.

---

## Vor der Präsentation

1. Server im Projektordner starten (IntelliJ-Run-Configuration `serve` oder `java -jar target/flowblocks.jar serve`).
2. **Reset:** `demo-reset.ps1` (Windows) bzw. `./demo-reset.sh` ausführen. Das löscht `out/` und stellt alle
   Beispiel-Workflows und den My Block wieder her. Danach Server neu starten.
3. Jede Demo einmal ausführen (der erste Lauf ist wegen Java-Aufwärmen langsamer), dann noch einmal Reset.
4. Browser-Zoom auf ~125 % für den Beamer.
5. Für Demo 7 den Server **mit** Plugin starten (siehe dort).

**Ergebnisse ansehen:** Run-Tab → **Output files** (neueste zuerst, „new“ = aus dem letzten Lauf). Klick öffnet
die Datei: JSON formatiert, CSV als Tabelle, mit Download-Button. Kein Wechsel zu IntelliJ nötig.

---

## Demo 1: Reisekostenabrechnung (≈ 3 Min.)

**Daten:** `examples/expenses.csv`, 7 Belege.

**Ablauf:** Limit setzen (500 €) → einlesen → Pflichtfelder prüfen → **Regeln**: kein Beleg → abgelehnt,
Alkohol → nicht erstattbar, über Limit → Freigabe nötig, sonst genehmigt → genehmigte abtrennen → pro Mitarbeiter
summieren → `decide`: nichts auszuzahlen / auszahlen → **`emit expenses.approved`** → Prüfliste schreiben.

**Zeigen:**
1. **Run** drücken. Run-Tab → *Recent runs*: **„Demo 1b: Payout“ wurde von selbst gestartet** (*started by event
   expenses.approved*). Der erste Workflow kennt den zweiten nicht → Choreografie.
2. *Output files* → `expenses/needs-review.csv` (R2 über Limit, R3 ohne Beleg, R7 Alkohol) und
   `expenses/payment-orders.json` (vom Payout-Workflow).
3. Block *apply rules* anklicken → Datenvorschau mit `status` und `reason` pro Beleg.

**Live ändern:** Block `set approvalLimit` von 500 auf **700** → erneut Run → R2 (Hotel 640 €) wird jetzt
ausgezahlt. *Eine Zahl geändert, Ergebnis geändert, kein Code.*

**Ergebnis:** Auszahlung Anna Huber 89,90 €, Ben Gruber 42,00 €, Clara Wagner 59,00 €; R5 ungültig (Kategorie fehlt).

---

## Demo 2: Kursanmeldung (≈ 2 Min.)

**Daten:** `examples/course-registrations.csv`, 11 Anmeldungen mit Tippfehlern und einer Dublette.

**Ablauf:** einlesen → **My Block `clean emails`** (normalisieren, prüfen, Dubletten entfernen – selbst gebauter
Baustein aus 3 Blöcken) → Regeln **„all matches“**: Gruppe nach Semester *und* Zulassung nach Voraussetzung →
Warteliste abtrennen → nach Name sortieren → zählen → `decide`: Kapazität (6) überschritten?

**Zeigen:**
1. Den Block *clean emails* anklicken: ein eigener Baustein. In der Palette unter **my blocks** → ✎ öffnet seine
   3 inneren Schritte. Im Log stehen sie als `clean/normalize`, `clean/dedupe` – nachvollziehbar.
2. Graph-Ansicht: Zweig **overbooked** ist grün (7 zugelassen, 6 Plätze).
3. *Output files* → `courses/participants.json`, `courses/waitlist.csv`, `courses/groups.json`.

**Live ändern:** `set capacity` auf **8** → Run → jetzt läuft der Zweig *fits*.

---

## Demo 3: Lager-Nachbestellung (≈ 2 Min.)

**Daten:** `examples/stock.csv`, 8 Artikel, 3 Lieferanten.

**Ablauf:** einlesen → `fehlmenge = minStock - stock` → nur Artikel unter Mindestbestand → Bestellmenge
`max(missing, reorderQty)` → Bestellwert `round(orderQty * unitPrice, 2)` → **Regeln** Dringlichkeit
(ausverkauft / knapp / normal) → dringendste zuerst → **pro Lieferant gruppieren** mit Summe → schreiben.

**Zeigen:**
1. **Settings** → Trigger **every 2m**: dieser Workflow startet alle 2 Minuten von selbst, solange der Server läuft.
   Nach ein paar Minuten steht im Run-Tab *started by schedule every 2m*.
2. *Output files* → `stock/purchase-orders.json` (3 Bestellungen) und `stock/reorder-items.csv` (Excel-tauglich mit `;`).
3. Block *compute* anklicken → Datenvorschau mit `missing`, `orderQty`, `orderValue`.

**Ergebnis:** CoffeeCo 201,60 € (12 kg Kaffee), Office Plus und TechWorld mit je mehreren Positionen.

---

## Demo 4: Notenauswertung (≈ 2 Min.)

**Daten:** `examples/grades.csv`, 10 Studierende.

**Ablauf:** Prozent berechnen → **Regeln** österreichische Notenskala (≥ 90 Sehr gut, ≥ 80 Gut, ≥ 65 Befriedigend,
≥ 50 Genügend, sonst Nicht genügend) → nach Prozent sortieren → Notenverteilung (gruppieren) → Nicht bestanden
abtrennen → `if` Nachprüfung nötig → Listen schreiben.

**Zeigen:** Regeltabelle im Block – genau so würde eine Lehrveranstaltungsleitung die Skala selbst pflegen.
*Output files* → `grades/distribution.json`, `grades/retake.csv`.

**Live ändern:** Regel *Genügend* von `percent >= 50` auf `percent >= 48` → Run → nur noch 1 Nachprüfung (Hannes mit 49,5 % besteht jetzt).

---

## Demo 5: Resilienz (≈ 3 Min.)

**Ablauf:** Wechselkurs-Dienst fällt 2× aus (**RETRY** 3×, klappt beim 3. Versuch) → Statistik-Dienst fällt aus
(**SKIP**, Warnung) → langsamer Bericht (wartet 3 s, **Timeout 500 ms**, SKIP) → Bericht schreiben (**mit
Undo-Schritt**) → `decide`: Mail-Server ausgefallen?

**Zeigen:**
1. Run → im Log `STEP_RETRY` (gelb), 2 übersprungene Fehler, Status **SUCCEEDED** – der Ablauf ist robust.
2. Block `set simulateOutage` auf **yes** → Run → Status **FAILED** am Ende, im Log `COMPENSATION_STARTED` …
   `report.json` ist **wieder gelöscht** (*Output files*). Saga: kein halbfertiger Zustand.
3. **dry run** ankreuzen → Run → alles wird berechnet, nichts geschrieben (`dry run: skipped …`).
4. ⚙ an einem Block: STOP / SKIP / RETRY, timeout ms, „+ add undo steps“ – alles pro Schritt einstellbar.

---

## Demo 6: Datenformate (≈ 2 Min.)

**Ablauf:** CSV lesen → als **JSON**, als **Excel-CSV** (`?delimiter=;`) und in den **Server-Speicher**
(`memory:open-items`) schreiben → JSON wieder einlesen und zählen → `emit formats.ready` →
**Demo 6b** startet von selbst, liest `memory:open-items` und bildet Summen pro Partner.

**Zeigen:** In einem Block nur das Präfix von `json:` auf `csv:` ändern – derselbe Ablauf, anderes Format
(Strategy-Muster, *orthogonale Ebene Ein-/Ausgabe*). *Output files* → `formats/items-excel.csv` öffnet sauber
als Tabelle, `formats/totals-per-partner.json` kommt vom zweiten Workflow.

---

## Demo 7: Plugin von einem anderen Team (≈ 3 Min.)

Ordner `demo-plugin/` – ein eigenes Maven-Projekt, das nur die FlowBlocks-API kennt.

| Neu durch das Plugin | Erweiterungspunkt |
|---|---|
| Block **anonymize** (Name/E-Mail pseudonymisieren, DSGVO) | `@FlowBlock`-Annotation |
| Block **Markdown report** | `@FlowBlock`-Annotation |
| Datenformat **`sample:people`**, **`sample:orders`** (Testdaten) | `DataSource` |
| Warnung bei langsamen Schritten in *jedem* Workflow | `StepInterceptor` |
| Konsolenzeile pro fertigem Lauf | `RunObserver` |

**Vorbereitung** (einmalig, siehe `demo-plugin/README.md`):
```powershell
mvn install                                   # im flowblocks-Ordner
cd demo-plugin; mvn package; cd ..            # baut demo-plugin/target/flowblocks-demo-plugin.jar
copy demo-plugin\workflows\demo-7-plugin.json workflows\
java -cp "target/flowblocks.jar;demo-plugin/target/flowblocks-demo-plugin.jar" at.fhcampus.flowblocks.cli.Main serve
```

**Zeigen:**
1. Konsole: `plugins: core, data, rules, dunning, io, demo-plugin`.
2. Palette: neue Kategorie **privacy**. Assistent: „anonymize“ eintippen → findet den neuen Block samt Erklärung.
3. Demo 7 → Run → *Output files* → `plugin/participants.md` (anonymisiert), `plugin/cities.md`.
   In der Server-Konsole: `[demo-plugin] demo-7-plugin -> RUN_SUCCEEDED` (Observer).
4. **Beweis:** `git status` → keine Änderung in `engine/` oder `core/`. Ohne Plugin-JAR gestartet meldet die
   Validierung sauber `unknown block type 'privacy.anonymize'`, alles andere läuft weiter.

---

## Vorschlag für eine 15-Minuten-Präsentation

| Min. | Inhalt | Demo |
|---|---|---|
| 0–1 | Idee: fachneutrale Engine + Bausteine | – |
| 1–4 | Bauen, Ausführen, Assistent, Datenvorschau, Output files | Demo 1 |
| 4–6 | Challenge 2: Verzweigung + Graph, Kapazität live ändern | Demo 2 |
| 6–8 | Ausführungsrichtlinien: Retry, Timeout, Saga, Dry Run | Demo 5 |
| 8–11 | Challenge 3: Erweiterbarkeit auf 4 Ebenen (Regel → My Block → Annotation → Plugin) | Demo 4 + 2 + 7 |
| 11–13 | Koordination: Ereignis + Trigger, Zeitplan, Datenformate | Demo 1b, 3, 6 |
| 13–15 | Tests (`mvn test`), Muster-Tabelle (README Abschnitt 14/15), Grenzen | – |

Alle Demos werden automatisch getestet (`DemosTest`): Wenn `mvn test` grün ist, funktionieren sie.
