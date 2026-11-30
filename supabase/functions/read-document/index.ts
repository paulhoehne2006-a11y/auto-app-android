// Liest ABE, Gutachten oder Rechnung mit Claude aus und gibt die Felder als JSON zurück.
// Der Claude-Schlüssel liegt nur hier auf dem Server (Supabase-Secret ANTHROPIC_API_KEY), nie in der App.
// Nur angemeldete Nutzer der App dürfen die Funktion aufrufen (Supabase prüft das Anmelde-Token).
//
// Einrichtung: siehe docs/ki-auslesen.md

import Anthropic from "npm:@anthropic-ai/sdk";

type Kind = "part" | "invoice";
type InFile = { mediaType: string; data: string };

const PART_CATEGORIES = ["RAEDER", "REIFEN", "FAHRWERK", "BREMSEN", "ABGAS", "BELEUCHTUNG", "KAROSSERIE", "INNENRAUM", "MOTOR", "ELEKTRIK", "SONSTIGES"];
const APPROVALS = ["ABE", "ABG", "TEILEGUTACHTEN", "EG", "EINZEL", "KEINE"];
const INVOICE_CATEGORIES = ["WERKSTATT", "TEILE", "REIFEN", "TANKEN", "PRUEFUNG", "VERSICHERUNG", "STEUER", "PFLEGE", "PARKEN", "SONSTIGES"];

const str = { type: ["string", "null"] };
const num = { type: ["number", "null"] };
const int = { type: ["integer", "null"] };
const bool = { type: ["boolean", "null"] };
const oneOf = (values: string[]) => ({ type: ["string", "null"], enum: [...values, null] });

function schema(props: Record<string, unknown>) {
  return { type: "object", properties: props, required: Object.keys(props), additionalProperties: false };
}

const PART_SCHEMA = schema({
  name: str,
  category: oneOf(PART_CATEGORIES),
  manufacturer: str,
  partNumber: str,
  approval: oneOf(APPROVALS),
  approvalNumber: str,
  conditions: str,
  inspectionRequired: bool,
  inspectedOn: str,
  inspector: str,
  boughtOn: str,
  price: num,
  seller: str,
});

const INVOICE_SCHEMA = schema({
  title: str,
  date: str,
  category: oneOf(INVOICE_CATEGORIES),
  amount: num,
  vendor: str,
  invoiceNumber: str,
  odometerKm: int,
});

const PART_PROMPT = `Du liest Papiere zu einem Auto-Anbauteil aus: ABE (Allgemeine Betriebserlaubnis), ABG, Teilegutachten,
EG-/ECE-Genehmigung, Abnahmebescheinigung (§ 19/21 StVZO) oder Kaufbeleg. Fülle die Felder auf Deutsch:
- name: kurze, verständliche Bezeichnung, z. B. "Sportauspuff Endschalldämpfer" oder "Alufelgen 8x18 ET45".
- category: passende Kategorie. approval: Art der Genehmigung (ABE, ABG, TEILEGUTACHTEN, EG = E-Prüfzeichen, EINZEL = Einzelabnahme).
- approvalNumber: KBA-Nummer (z. B. "KBA 47110"), E-Prüfzeichen (z. B. "E1 12345") oder Gutachten-Nummer.
- conditions: die wichtigsten Auflagen und Hinweise kurz in Stichpunkten (zulässige Fahrzeuge/Typen, Reifengrößen,
  Einpresstiefe, Eintragungs- oder Mitführpflicht). Höchstens etwa 8 Zeilen, jede mit "• " beginnen.
- inspectionRequired: true, wenn eine Abnahme beim Prüfer (TÜV, DEKRA, GTÜ …) nötig ist.
- inspectedOn, inspector: nur bei einer Abnahmebescheinigung. boughtOn, price, seller: nur bei einem Kaufbeleg.
Datumsangaben als JJJJ-MM-TT, Beträge als Zahl in Euro (brutto).`;

const INVOICE_PROMPT = `Du liest eine Rechnung oder einen Beleg rund ums Auto aus. Fülle die Felder auf Deutsch:
- title: kurzer Titel, was gemacht oder gekauft wurde, z. B. "Inspektion 120.000 km" oder "Winterreifen".
- date: Rechnungsdatum als JJJJ-MM-TT. amount: Gesamtbetrag brutto in Euro als Zahl.
- vendor: Werkstatt, Händler oder Shop. invoiceNumber: Rechnungsnummer.
- odometerKm: Kilometerstand, falls angegeben. category: passende Kategorie.`;

const RULES = `Nimm nur, was wirklich im Dokument steht. Was fehlt oder unleserlich ist, setze auf null – nichts erfinden.`;

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return reply(405, { error: "Nur POST." });
  if (!Deno.env.get("ANTHROPIC_API_KEY")) {
    return reply(500, { error: "Auf dem Server fehlt der Claude-Schlüssel (Supabase-Secret ANTHROPIC_API_KEY)." });
  }

  let kind: Kind;
  let files: InFile[];
  try {
    const body = await req.json();
    kind = body.kind === "invoice" ? "invoice" : "part";
    files = (body.files ?? []).slice(0, 8);
  } catch {
    return reply(400, { error: "Ungültige Anfrage." });
  }
  if (files.length === 0) return reply(400, { error: "Keine Datei mitgeschickt." });

  const content: Anthropic.Beta.BetaContentBlockParam[] = files.map((f) =>
    f.mediaType === "application/pdf"
      ? { type: "document", source: { type: "base64", media_type: "application/pdf", data: f.data } }
      : { type: "image", source: { type: "base64", media_type: f.mediaType as "image/jpeg" | "image/png", data: f.data } }
  );
  content.push({ type: "text", text: "Lies diese Seiten aus." });

  const client = new Anthropic();
  try {
    const response = await client.beta.messages.create({
      model: "claude-opus-5-5",
      max_tokens: 16000,
      betas: ["server-side-fallback-2026-07-01"],
      fallbacks: "default",
      system: `${kind === "invoice" ? INVOICE_PROMPT : PART_PROMPT}\n${RULES}`,
      output_config: {
        effort: "medium",
        format: { type: "json_schema", schema: kind === "invoice" ? INVOICE_SCHEMA : PART_SCHEMA },
      },
      messages: [{ role: "user", content }],
    });
    if (response.stop_reason === "refusal") return reply(422, { error: "Die KI konnte dieses Dokument nicht auslesen." });
    const text = response.content.find((b) => b.type === "text");
    if (!text || text.type !== "text") return reply(502, { error: "Die KI hat keine Daten geliefert." });
    return reply(200, JSON.parse(text.text));
  } catch (e) {
    if (e instanceof Anthropic.RateLimitError) return reply(429, { error: "Zu viele Anfragen. Bitte gleich nochmal." });
    if (e instanceof Anthropic.AuthenticationError) return reply(500, { error: "Der Claude-Schlüssel auf dem Server ist ungültig." });
    if (e instanceof Anthropic.APIError) return reply(502, { error: `Fehler bei der KI (${e.status ?? "?"}).` });
    return reply(500, { error: "Auslesen fehlgeschlagen." });
  }
});
