# CTL-Software

## TF-Anleitungen fortlaufend pflegen

- Bei jeder Änderung, die TF bei der Bedienung sehen, die betroffenen Hilfethemen in `backend/lokzeitleiste/static/tf-help-content.js` mit aktualisieren. Das gilt auch für Fehlerbehebungen, neue Beschriftungen, Regeln und Speicherabläufe.
- Neue TF-Module mit ihrem Pfad, kurzen Erklärungstext und gegliederten Schritten im zentralen Hilfekatalog ergänzen. `test_tf_help.cjs` prüft, dass jede Modulkachel eine Hilfe hat. Keine noch nicht vorhandenen Funktionen als nutzbar beschreiben.
- In sämtlichen Hilfetexten ausschließlich die persönliche Du-Anrede verwenden (Du, Dich, Dir, Dein). Keine Sie-Anrede. Einfaches Deutsch verwenden: kurze Sätze, genaue Schaltflächenbezeichnungen, Begriffe erklären und Schritte in ihrer Reihenfolge nennen. Zwischen Zwischenspeichern und endgültigem Synchronisieren unterscheiden.
- `TfHelpRevision` auf den Bearbeitungstag setzen. Bei geänderten Hilfe-Dateien auch die Versionskennung des Hilfe-Laders in `auth-session.js` anpassen. Die bestehenden Dateien sind die gemeinsame Quelle für Modulhilfen, Hilfekatalog und Druckausgabe.
- Hilfefenster behalten X oben links, Drucker rechts, Fokus-Rückgabe und eine Druckansicht ausschließlich des Hilfetextes. Keine persönlichen Formularwerte in die Druckansicht übernehmen.
- Die Android-Assets und `PortalPolicy` bei neuen Hilfedateien oder Routen mit ergänzen. Relevante JavaScript-, Browser-/Druck- und Android-Prüfungen ausführen.

## Modulsprachen fortlaufend pflegen

- Neue Schlüssel müssen das von Backend und Browser unterstützte Format `text_<12 kleine Hex-Zeichen>` verwenden. Frei benannte Schlüssel wie `search_label` werden als HTML-Platzhalter nicht aufgelöst; der Übersetzungscompiler weist sie deshalb zurück.
- Neue und geänderte Bedien-, Hilfe- und Systemtexte über stabile Sprachschlüssel in `backend/lokzeitleiste/locales/modules/<modul>/{de,pl,en}.json` pflegen. In allen drei Sprachen vollständige Einträge bereitstellen; keine neuen deutschen Texte direkt in die Oberfläche schreiben.
- Gespeicherte Fachwerte, DS100-Kürzel, technische Protokolle und persönliche Texte unverändert lassen. Übersetzung erst bei der Darstellung vornehmen. Serverseitige Anpassungen gemeinsam genutzter HTML-Seiten müssen die Platzhalter vor textabhängigen Anpassungen auflösen.
- Nach Katalogänderungen `python tools/build-translations.py` ausführen und die erzeugten Browser-, Backend- und Android-Dateien mit übernehmen. `--check` sowie die relevanten Sprach- und Browserprüfungen müssen erfolgreich sein.

## Version bei jeder Änderung erhöhen

- Ab jetzt bei jeder abgeschlossenen Änderung, die ins Repository beziehungsweise in den Testbranch übernommen wird, die Patchversion erhöhen: `0.26.1`, `0.26.2`, `0.26.3` und so weiter. Das gilt auch für kleine Anpassungen und Fehlerbehebungen. Seit der ausdrücklichen Nutzervorgabe vom 20.11.2026 die Versionsfamilie `0.28` verwenden, beginnend mit Web `0.28.0` und Android `0.28.0.1`. Android zeigt vier Stellen: Webversion plus fortlaufende Testnummer. Die vierte Stelle zählt innerhalb dieser neuen Reihe ab 1 weiter.
- `backend/lokzeitleiste/version.py` ist die gemeinsame Quelle für die sichtbare Softwareversion. Backend, Fußzeile, Dokumente, Android-Version und Android-Update-Metadaten müssen denselben Versionsstand verwenden. Android liest die Versionsbezeichnung automatisch aus dieser Datei; beim Versionssprung auch den Standard-`versionCode` in `app/build.gradle.kts` um eins erhöhen.
- Pro zusammengehöriger Änderung genau einen Versionssprung vornehmen; mehrere bearbeitete Dateien und Korrekturen während derselben noch nicht übernommenen Aufgabe gehören zum selben Stand. Eine reine Versionsanpassung nicht rekursiv erneut erhöhen.
- Den aktuellen Versionstitel in `README.md` mit aktualisieren. Historische Versionsdokumente und Testbeispiele nicht pauschal umnummerieren. Android-Test-APKs verwenden die vierte Versionsstelle als fortlaufende Testnummer; keinen `-test.`-Zusatz verwenden. Die GitHub-Release-Tags `android-test-<Workflowlauf>` bleiben für den bestehenden Updatekanal erhalten. `ANDROID_TEST_RUN_BASE` in der gemeinsamen Versionsdatei legt den Startlauf der Testnummer fest; für die ausdrücklich angeforderte neue Reihe 0.28 ist der Wert 62 (Workflowlauf 63 ergibt Testnummer 1). Nicht bei gewöhnlichen Änderungen zurücksetzen. Der interne versionCode muss stets steigen.

- Bei jeder Version `backend/lokzeitleiste/release-history.json` und die zugehörigen DE/PL/EN-Historientexte ergänzen. Die aktuelle Version muss enthalten sein; die Historie wird mit den Sprachdaten für Web und Android erzeugt.

## GitHub und Update-Anleitung

- GitHub für autorisierte Projektänderungen ausdrücklich verwenden; die bereits erteilte Zustimmung nicht wiederholt erfragen. Änderungen nach erfolgreicher Prüfung in den Testbranch übernehmen.
- Nach jedem Upload ins Repository beziehungsweise in den Branch im Abschluss einen passenden Linux-Updatebefehl und eine Android-Updateanleitung angeben. Vorhandene Installation berücksichtigen; Android-Daten durch Installation über die bestehende App erhalten.

## Veröffentlichungskanäle

- Test-Releases automatisch, Vorabversion und Stabil nur über die manuelle Aktion `promote` des bestehenden Android-Workflows veröffentlichen. Keine Kanalstufen überspringen und keine geprüfte APK beim Weiterreichen neu bauen.
- Kanalmetadaten und Ursprungsnachweis gemäß `docs/RELEASE-CHANNELS.md` erhalten. Kein Downgrade und kein Ersetzen unveränderlicher Versions-Releases. Alte Test-Releases nicht löschen. Ohne ausdrückliche Freigabe keine stabile Version aus einem Teststand machen.

## Führender Streckenkenntnisbestand

- Bestätigte importierte Streckenkenntnis hat gemäß Nutzervorgabe Vorrang vor GPS-Auswertungen. GPS darf den Kenntnisbestand ergänzen und pflegen, aber bestätigte importierte Kenntnisse nicht zurückstufen oder überschreiben. Importvorschau bleibt bis zur ausdrücklichen Bestätigung vorläufig.
- Ortskenntnisse und Baureihen sind getrennte, TF-bezogene Bestände. Originale CSV-Werte und führende Nullen erhalten; persönliche Dateien niemals ins öffentliche Repository oder in die APK aufnehmen.
