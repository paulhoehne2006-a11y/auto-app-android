import SwiftUI
import WidgetKit

// Liest widget.json, das die App in den gemeinsamen Ordner (App-Gruppe) schreibt.
struct Snapshot: Decodable {
    var name: String?
    var fuelPct: Int?
    var fuelL: Double?
    var rangeKm: Int?
    var avgL100: Double?
    var lowRange: Bool?
    var parkedSince: String?
    var parkAddress: String?
    var lat: Double?
    var lon: Double?
    var drivingSince: String?
    var warning: String?

    static func load() -> Snapshot? {
        let group = Bundle.main.object(forInfoDictionaryKey: "AppGroup") as? String ?? ""
        guard let dir = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group),
              let data = try? Data(contentsOf: dir.appendingPathComponent("widget.json")) else { return nil }
        return try? JSONDecoder().decode(Snapshot.self, from: data)
    }

    static let sample = Snapshot(name: "Mein Golf", fuelPct: 62, fuelL: 31, rangeKm: 540, avgL100: 5.7,
                                 lowRange: false, parkedSince: nil, parkAddress: "Hauptstraße 12")

    /** Lokale Zeit aus der App (ISO ohne Zone). */
    static func date(_ s: String?) -> Date? {
        guard let s else { return nil }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = .current
        for p in ["yyyy-MM-dd'T'HH:mm:ss.SSSSSSSSS", "yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm"] {
            f.dateFormat = p
            if let d = f.date(from: s) { return d }
        }
        return nil
    }

    var parked: Date? { Snapshot.date(parkedSince) }
    var driving: Date? { Snapshot.date(drivingSince) }
    var low: Bool { lowRange ?? false }
}

struct Entry: TimelineEntry {
    let date: Date
    let snap: Snapshot?
}

struct Provider: TimelineProvider {
    func placeholder(in context: Context) -> Entry { Entry(date: Date(), snap: .sample) }
    func getSnapshot(in context: Context, completion: @escaping (Entry) -> Void) {
        completion(Entry(date: Date(), snap: context.isPreview ? (Snapshot.load() ?? .sample) : Snapshot.load()))
    }
    func getTimeline(in context: Context, completion: @escaping (Timeline<Entry>) -> Void) {
        // Neu zeichnen lässt die App, sobald sich etwas ändert; „seit …“ zählt das System selbst hoch.
        let next = Calendar.current.date(byAdding: .hour, value: 2, to: Date()) ?? Date()
        completion(Timeline(entries: [Entry(date: Date(), snap: Snapshot.load())], policy: .after(next)))
    }
}

// MARK: - Farben

extension Snapshot {
    var fuelColor: Color {
        if low { return .orange }
        if let p = fuelPct, p < 15 { return .orange }
        return .green
    }
}

private func time(_ d: Date) -> String {
    let f = DateFormatter()
    f.locale = Locale(identifier: "de_DE")
    f.dateFormat = Calendar.current.isDateInToday(d) ? "HH:mm" : "E HH:mm"
    return f.string(from: d)
}

// MARK: - Ansichten

struct FuelBar: View {
    let pct: Int?
    let color: Color
    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Color.primary.opacity(0.12))
                Capsule().fill(color).frame(width: g.size.width * CGFloat(min(max(pct ?? 0, 0), 100)) / 100)
            }
        }
        .frame(height: 6)
    }
}

struct RangeBlock: View {
    let s: Snapshot
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline, spacing: 3) {
                Text(s.rangeKm.map { "\($0)" } ?? "–")
                    .font(.system(size: 34, weight: .bold, design: .rounded))
                    .foregroundColor(s.low ? .orange : .primary)
                    .minimumScaleFactor(0.6).lineLimit(1)
                Text("km").font(.subheadline.weight(.semibold)).foregroundColor(.secondary)
            }
            FuelBar(pct: s.fuelPct, color: s.fuelColor)
            Text(fuelLine).font(.caption).foregroundColor(.secondary).lineLimit(1).minimumScaleFactor(0.8)
        }
    }
    var fuelLine: String {
        var parts: [String] = []
        if let p = s.fuelPct { parts.append("\(p) %") }
        if let l = s.fuelL { parts.append(String(format: "%.0f l", l)) }
        if let a = s.avgL100 { parts.append(String(format: "%.1f l/100", a).replacingOccurrences(of: ".", with: ",")) }
        return parts.isEmpty ? "Tank unbekannt" : parts.joined(separator: " · ")
    }
}

struct WhereBlock: View {
    let s: Snapshot
    var body: some View {
        if let d = s.driving {
            Label { Text("Unterwegs seit \(time(d))") } icon: { Image(systemName: "car.fill") }
                .font(.caption.weight(.semibold)).foregroundColor(.green).lineLimit(1)
        } else if let p = s.parked {
            VStack(alignment: .leading, spacing: 2) {
                Label { Text("Geparkt \(time(p))") } icon: { Image(systemName: "parkingsign.circle.fill") }
                    .font(.caption.weight(.semibold)).foregroundColor(.blue).lineLimit(1)
                if let a = s.parkAddress, !a.isEmpty {
                    Text(a).font(.caption2).foregroundColor(.secondary).lineLimit(2)
                }
            }
        }
    }
}

struct SmallView: View {
    let s: Snapshot
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Image(systemName: "fuelpump.fill").foregroundColor(s.fuelColor)
                Text("Reichweite").font(.caption.weight(.semibold)).foregroundColor(.secondary)
                Spacer(minLength: 0)
                if s.warning != nil { Image(systemName: "exclamationmark.triangle.fill").foregroundColor(.orange) }
            }
            RangeBlock(s: s)
            Spacer(minLength: 0)
            WhereBlock(s: s)
        }
    }
}

struct MediumView: View {
    let s: Snapshot
    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Image(systemName: "fuelpump.fill").foregroundColor(s.fuelColor)
                    Text(s.name ?? "Reichweite").font(.caption.weight(.semibold)).foregroundColor(.secondary).lineLimit(1)
                }
                RangeBlock(s: s)
                Spacer(minLength: 0)
                if let w = s.warning {
                    Label(w, systemImage: "exclamationmark.triangle.fill").font(.caption2.weight(.semibold)).foregroundColor(.orange)
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                Text("Auto steht").font(.caption.weight(.semibold)).foregroundColor(.secondary)
                if s.driving == nil, let p = s.parked {
                    Text(p, style: .relative).font(.subheadline.weight(.semibold)).lineLimit(1)
                    Text(s.parkAddress?.isEmpty == false ? s.parkAddress! : "Ort unbekannt")
                        .font(.caption).foregroundColor(.secondary).lineLimit(3)
                    Spacer(minLength: 0)
                    Label("Geparkt \(time(p))", systemImage: "parkingsign.circle.fill").font(.caption2).foregroundColor(.blue)
                } else {
                    WhereBlock(s: s)
                    Spacer(minLength: 0)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

struct EmptyView2: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Image(systemName: "car.fill").foregroundColor(.secondary)
            Text("Auto App einmal öffnen").font(.caption.weight(.semibold))
            Text("Dann stehen hier Tank, Reichweite und Parkplatz.").font(.caption2).foregroundColor(.secondary)
        }
    }
}

// Sperrbildschirm
struct CircularView: View {
    let s: Snapshot
    var body: some View {
        if #available(iOSApplicationExtension 16.0, *) {
            Gauge(value: Double(s.fuelPct ?? 0), in: 0...100) {
                Image(systemName: "fuelpump.fill")
            } currentValueLabel: {
                Text(s.rangeKm.map { "\($0)" } ?? "–").font(.system(.body, design: .rounded).weight(.bold)).minimumScaleFactor(0.5)
            }
            .gaugeStyle(.accessoryCircular)
        }
    }
}

struct RectangularView: View {
    let s: Snapshot
    var body: some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack(spacing: 4) {
                Image(systemName: "fuelpump.fill")
                Text("\(s.rangeKm.map { "\($0)" } ?? "–") km").font(.headline)
                if let p = s.fuelPct { Text("· \(p) %").foregroundColor(.secondary) }
            }
            if let d = s.driving {
                Text("Unterwegs seit \(time(d))").font(.caption)
            } else if let p = s.parked {
                Text("P \(time(p))" + ((s.parkAddress?.isEmpty == false) ? " · \(s.parkAddress!)" : "")).font(.caption).lineLimit(2)
            }
        }
    }
}

struct AutoWidgetView: View {
    @Environment(\.widgetFamily) var family
    let entry: Entry
    var body: some View {
        content
    }
    @ViewBuilder var content: some View {
        if let s = entry.snap {
            switch family {
            case .systemMedium: MediumView(s: s)
            case .accessoryCircular: CircularView(s: s)
            case .accessoryRectangular: RectangularView(s: s)
            case .accessoryInline:
                Text("⛽ \(s.rangeKm.map { "\($0)" } ?? "–") km" + (s.fuelPct.map { " · \($0) %" } ?? ""))
            default: SmallView(s: s)
            }
        } else {
            switch family {
            case .accessoryCircular, .accessoryRectangular, .accessoryInline: Text("Auto App öffnen")
            default: EmptyView2()
            }
        }
    }
}

extension View {
    @ViewBuilder func widgetBackground() -> some View {
        if #available(iOSApplicationExtension 17.0, *) {
            containerBackground(.fill.tertiary, for: .widget)
        } else {
            padding()
        }
    }
}

@main
struct AutoWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "AutoWidget", provider: Provider()) { entry in
            AutoWidgetView(entry: entry).widgetBackground()
        }
        .configurationDisplayName("Auto")
        .description("Reichweite, Tank und wo das Auto steht.")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}
