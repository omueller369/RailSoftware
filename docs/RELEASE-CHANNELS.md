# Versionen freigeben: Test → Vorabversion → Stabil

Ab Web 0.28.33 / Android 0.28.33.40. Der bestehende Server und seine Konfiguration werden durch die Kanalverwaltung nicht geändert.

## Kanäle und Installation

| Kanal | Veröffentlichung | Metadaten |
|---|---|---|
| Test | Automatisch nach erfolgreichem Android-Build des Arbeitsbranches | `https://github.com/omueller369/RailSoftware/releases/download/updates-test/update.json` |
| Vorabversion | Manuell aus einer geprüften Testversion | `https://github.com/omueller369/RailSoftware/releases/download/updates-prerelease/update.json` |
| Stabil | Manuell aus einer geprüften Vorabversion | `https://github.com/omueller369/RailSoftware/releases/download/updates-stable/update.json` |

Die Kanaladressen entstehen mit der ersten Veröffentlichung in diesem Kanal. Bis dahin zeigt die App, dass dort noch keine Version veröffentlicht wurde. Es wird bei der Einrichtung keine Testversion automatisch als stabil freigegeben.

In Android: **Updates → Updatekanal → Kanal übernehmen**. Standard für neue und bisherige Installationen ohne gespeicherte Kanalwahl ist **Stabil**. Wer weiter testen möchte, wählt ausdrücklich **Test**. Die Wahl gilt für das Gerät und bleibt bei Abmeldung erhalten. Im Login verwendet die Updateprüfung dieselbe Wahl. Die Updates-Kachel bleibt als letzte Kachel sichtbar; im Web bleibt sie ausgeblendet.

**Auf Updates prüfen** prüft sofort. Automatisch wird höchstens alle sechs Stunden geprüft. Neuere Pakete werden heruntergeladen, aber Android verlangt weiterhin eine Installationsbestätigung. Während einer GPS-Aufzeichnung sind Kanalwechsel und Updateinstallation gesperrt. Vor der Installation Eingaben speichern und GPS beenden. Über die bestehende Installation installieren, nicht deinstallieren.

Kein Downgrade: Ist die installierte Testversion neuer als Stabil, bleibt sie beim Kanalwechsel installiert. Die App wartet auf einen höheren `versionCode`. Es bleiben Paketname `de.lokzeitleiste.app`, vorhandener Signierschlüssel und App-Daten erhalten. Die Signatur, Paketkennung und Prüfsumme werden vor der Installation geprüft.

Alte Apps bis 0.28.32.39 kennen nur den bisherigen Testkanal. Sie erhalten diesen Übergangsbuild darüber; danach gilt die Kanalwahl. Alte Test-Releases werden weder gelöscht noch umbenannt.

## Einen getesteten Stand weiterreichen

Der vorhandene Workflow **Android TF Portal APK** enthält zwei Aktionen. `build-test` baut wie bisher einen Teststand. `promote` lädt die bereits geprüfte APK herunter, verifiziert sie und veröffentlicht genau diese Datei. Die APK-Version, Signatur, Prüfsumme und der interne `versionCode` ändern sich bei der Freigabe nicht.

Weil der Defaultbranch derzeit `main` ist, den vorhandenen Workflow ausdrücklich mit dem Arbeitsbranch starten. Keine Zusammenführung nach `main` ist für diesen Einstieg nötig. Beispiel mit GitHub CLI (Tags immer an die tatsächlich geprüfte Version anpassen):

```bash
gh workflow run android.yml --repo omueller369/RailSoftware \
  --ref setup/debian-testumgebung \
  -f action=promote -f channel=prerelease \
  -f source_tag=android-test-102 -f release_tag=v0.28.33-rc.1 \
  -f confirmation=FREIGEBEN
```

Nach erfolgreicher Abnahme derselben APK:

```bash
gh workflow run android.yml --repo omueller369/RailSoftware \
  --ref setup/debian-testumgebung \
  -f action=promote -f channel=stable \
  -f source_tag=v0.28.33-rc.1 -f release_tag=v0.28.33 \
  -f confirmation=FREIGEBEN
```

Die Bestätigung ist die bewusste manuelle Freigabe durch einen berechtigten GitHub-Benutzer. Ein zusätzliches Vier-Augen-Verfahren über GitHub-Environments ist damit noch nicht eingerichtet. Ein normaler Push veröffentlicht ausschließlich Testversionen; Test → Stabil direkt ist gesperrt. Stabile Versions-Releases sind reguläre GitHub-Releases und werden als neueste stabile Veröffentlichung markiert. Vorab- und Testversionen tragen das GitHub-Prerelease-Kennzeichen.

Vor der Freigabe: erfolgreichen Android-Workflow prüfen und Anmeldung, Offline-Start/DS100, GPS, Karten, Synchronisierung, Arbeitsberichte sowie PDF/Drucken auf dem Tablet abnehmen. Bekannte Einschränkungen in den Versionshinweisen festhalten. Bei Fehlern einen neuen Testbuild und anschließend eine neue Vorabversion prüfen. Die technische Freigabe prüft den erfolgreichen Android-Ursprungsworkflow; sie ersetzt keine fachliche Abnahme und behauptet keinen Erfolg aller Linux-Prüfungen.

Ohne Veröffentlichung vorab prüfen (angemeldete GitHub CLI):

```bash
python tools/release_channels.py promote \
  --source-tag android-test-102 --channel prerelease \
  --release-tag v0.28.33-rc.1 --confirmation FREIGEBEN --dry-run
```

Ein unveränderliches Versions-Release wird nicht überschrieben. Ein Wiederholungsaufruf darf nach einem abgebrochenen Kanaltransport nur exakt dieselben Metadaten fertigstellen. Kanalzeiger dürfen nicht auf niedrigere Versionscodes oder andere APKs desselben Codes zeigen. Die Veröffentlichungen laufen serialisiert. Ein fehlgeschlagener Metadaten-Upload kann erneut gestartet werden; bis dahin bleibt der vorherige Kanalzeiger maßgeblich.

## Versionierung und Nachvollziehbarkeit

Web verwendet weiterhin drei Stellen, Android vier. Die gemeinsame Quelle ist `backend/lokzeitleiste/version.py`. Die vierte Stelle und der höhere interne Versionscode entstehen weiterhin aus dem fortlaufenden Android-Workflowzähler. Manuelle Freigabeläufe verbrauchen ebenfalls Workflowlaufnummern; Lücken sind beabsichtigt. Niemals den Zähler oder `ANDROID_TEST_RUN_BASE` zurücksetzen.

Jedes Paket erhält `update.json` mit Kanal, Ursprungs-Commit, Buildlauf, unveränderlichem Quell-Tag, Android-Version, Paketkennung, APK-Adresse, SHA-256 und DE/PL/EN-Hinweisen. Kanal-Releases enthalten nur einen Metadatenzeiger auf eine APK in einem unveränderlichen Versions-Release. Die Historie eines Kanals bewahrt bis zu 50 Veröffentlichungen. **Updates** unterscheidet die installierte Version, den veröffentlichten Stand des ausgewählten Kanals, die stabile Versionshistorie und die lokalen Änderungshinweise. Abgerufene stabile Hinweise bleiben offline verfügbar.

Diese Einrichtung verteilt Android-Pakete. Sie aktualisiert keinen Server. Die saubere Trennung von Test-/Abnahme-/Produktivserver samt Datenbanken und Sicherungs-/Wiederherstellungsablauf folgt als eigener Schritt. Für die vorhandene Testinstallation bleibt der bestätigte Updateweg:

```bash
cd /opt/ctlsoftware-test-source &&
git pull --ff-only origin setup/debian-testumgebung &&
sudo bash install-ctlsoftware-test.sh --update --source /opt/ctlsoftware-test-source
```
