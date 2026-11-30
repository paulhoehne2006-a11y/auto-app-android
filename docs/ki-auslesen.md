# KI-Auslesen einrichten (einmalig)

Wenn du eine ABE, ein Gutachten oder eine Rechnung hinzufügst, liest die App sie mit Claude aus und füllt die leeren Felder aus.
Der Claude-Schlüssel liegt nur bei Supabase, nicht in der App. Auslesen können nur angemeldete Nutzer.

## Was du brauchst

1. Einen Claude-API-Schlüssel von https://console.anthropic.com (Guthaben aufladen; pro Dokument kostet es etwa 1–3 Cent).
2. Die Supabase-Kommandozeile:

```bash
brew install supabase/tap/supabase
```

## Einrichten

Im Ordner der App:

```bash
supabase login
```

```bash
supabase link --project-ref DEIN-PROJEKT
```

`DEIN-PROJEKT` ist der Teil vor `.supabase.co` in `supabase.url` (Datei `supabase.properties`).

Den Schlüssel bei Supabase hinterlegen. Tippe ihn selbst ein; er landet nicht im Repo:

```bash
supabase secrets set ANTHROPIC_API_KEY=sk-ant-...
```

Die Funktion hochladen:

```bash
supabase functions deploy read-document
```

Fertig. In der App unter Einstellungen › Konto angemeldet sein, dann eine Datei bei ABE oder Rechnungen hinzufügen.

## Technik

- Funktion: `supabase/functions/read-document/index.ts`. Sie nutzt Claude Opus 5.5 mit festem JSON-Format.
- Bei einer Ablehnung durch Claude springt automatisch ein anderes Modell ein (`fallbacks: "default"`).
- App-Seite: `SyncManager.readDocument` → `DocumentAi` (Auswertung) → Formulare in `AbeScreen.kt` / `RechnungenScreen.kt`.
- Die KI füllt nur leere Felder. Was du schon eingetragen hast, bleibt.
