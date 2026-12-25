import AppIntents
import SwiftUI
import WidgetKit

// MARK: - Qur'an player

struct QuranPlayerWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "QuranPlayer", provider: DauraProvider()) { entry in
            QuranPlayerView(entry: entry)
                .widgetURL(DauraLink.quran.url)
        }
        .configurationDisplayName("Qur'an")
        .description("Carry on reading, or listen from where you stopped.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct QuranPlayerView: View {
    var entry: DauraEntry
    @Environment(\.widgetFamily) private var family

    private var quran: WidgetSnapshot.Quran? { entry.snapshot?.quran }
    private var isOn: Bool { quran.map { $0.state != .idle } ?? false }

    var body: some View {
        Group {
            if let quran {
                if family == .systemSmall { small(quran) } else { medium(quran) }
            } else {
                OpenAppPrompt(symbol: "book.closed.fill")
            }
        }
        .widgetCard()
    }

    private func small(_ quran: WidgetSnapshot.Quran) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Image(systemName: isOn ? "waveform" : "book.closed.fill")
                    .font(.title3)
                    .foregroundStyle(WidgetPalette.green)
                Spacer()
                playButton(quran, size: 40)
            }
            Spacer(minLength: 0)
            Text(label(quran)).font(.caption.weight(.semibold)).foregroundStyle(WidgetPalette.green)
            Text(quran.playing ?? quran.place).font(.subheadline.weight(.semibold)).lineLimit(2)
            Text(quran.reciter).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
        }
    }

    private func medium(_ quran: WidgetSnapshot.Quran) -> some View {
        HStack(spacing: 14) {
            Image(systemName: isOn ? "waveform" : "book.closed.fill")
                .font(.system(size: 26, weight: .semibold))
                .foregroundStyle(WidgetPalette.green)
                .frame(width: 60, height: 60)
                .background(WidgetPalette.green.opacity(0.12), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            VStack(alignment: .leading, spacing: 3) {
                Text(label(quran)).font(.caption.weight(.semibold)).foregroundStyle(WidgetPalette.green)
                Text(quran.playing ?? quran.place).font(.headline).lineLimit(2)
                Label(quran.reciter, systemImage: "person.wave.2").font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 0)
            playButton(quran, size: 50)
        }
    }

    private func label(_ quran: WidgetSnapshot.Quran) -> String {
        switch quran.state {
        case .playing, .loading: "Now Playing"
        case .paused: "Paused"
        case .idle: quran.reader
        }
    }

    /// Plays from where reading stopped, or pauses. iOS runs it in the app, which plays in the background.
    private func playButton(_ quran: WidgetSnapshot.Quran, size: CGFloat) -> some View {
        Button(intent: PlayQuranIntent()) {
            Image(systemName: quran.state == .playing || quran.state == .loading ? "pause.fill" : "play.fill")
                .font(.system(size: size * 0.38, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: size, height: size)
                .background(Circle().fill(WidgetPalette.green))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(quran.state == .playing ? "Pause" : "Play")
    }
}

// MARK: - Learning

struct LearningWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "Learning", provider: DauraProvider()) { entry in
            LearningView(entry: entry)
                .widgetURL(DauraLink.learn.url)
        }
        .configurationDisplayName("Learning")
        .description("Your progress in the Noorani Qaida, Nazra and Hifz.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct LearningView: View {
    var entry: DauraEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        Group {
            if let learning = entry.snapshot?.learning {
                if family == .systemSmall { small(learning) } else { medium(learning) }
            } else {
                OpenAppPrompt(symbol: "graduationcap.fill")
            }
        }
        .widgetCard()
    }

    private func qaidaText(_ learning: WidgetSnapshot.Learning) -> String {
        learning.qaidaPage > 0 ? "Page \(learning.qaidaPage) of \(learning.qaidaPages)" : "Start with the letters"
    }

    private func small(_ learning: WidgetSnapshot.Learning) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Image(systemName: "character.book.closed.fill").font(.title2).foregroundStyle(WidgetPalette.gold)
            Spacer(minLength: 0)
            Text("Noorani Qaida").font(.headline)
            Text(qaidaText(learning)).font(.caption).foregroundStyle(.secondary)
            ProgressView(value: Double(learning.qaidaPage), total: Double(learning.qaidaPages)).tint(WidgetPalette.gold)
        }
    }

    private func medium(_ learning: WidgetSnapshot.Learning) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Learning").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
            HStack(alignment: .top, spacing: 10) {
                Link(destination: DauraLink.qaida.url) {
                    tile(symbol: "character.book.closed.fill", tint: WidgetPalette.gold, title: "Qaida",
                         detail: qaidaText(learning),
                         progress: Double(learning.qaidaPage) / Double(max(1, learning.qaidaPages)))
                }
                Link(destination: DauraLink.nazra.url) {
                    tile(symbol: "mic.fill", tint: .red, title: "Nazra",
                         detail: learning.surah ?? "Recite with a reciter", progress: nil)
                }
                Link(destination: DauraLink.hifz.url) {
                    tile(symbol: "brain.head.profile.fill", tint: .purple, title: "Hifz",
                         detail: learning.memorised > 0 ? "\(learning.memorised) ayat memorised" : "Recite from memory",
                         progress: nil)
                }
            }
        }
    }

    private func tile(symbol: String, tint: Color, title: String, detail: String, progress: Double?) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Image(systemName: symbol).font(.title3).foregroundStyle(tint)
            Text(title).font(.subheadline.weight(.semibold))
            Text(detail).font(.caption2).foregroundStyle(.secondary).lineLimit(2)
            if let progress { ProgressView(value: progress).tint(tint) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - Verse of the day

struct VerseWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "VerseOfTheDay", provider: DauraProvider()) { entry in
            VerseView(entry: entry)
                .widgetURL(DauraLink.today.url)
        }
        .configurationDisplayName("Verse of the Day")
        .description("A new ayah each day, with its meaning.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .accessoryRectangular])
    }
}

struct VerseView: View {
    var entry: DauraEntry
    @Environment(\.widgetFamily) private var family

    /// The translation and the reference are in the app's supporting language.
    private var isUrdu: Bool { entry.snapshot?.language == "ur" }
    private var side: Alignment { isUrdu ? .trailing : .leading }

    /// Nastaliq, which iOS otherwise uses only if Urdu is among the iPhone's languages, looks smaller than Latin letters
    /// of the same size, so it has its own.
    private func meaning(urdu: CGFloat, english: Font) -> some View {
        Text(isUrdu ? entry.verse.urdu : entry.verse.english)
            .font(isUrdu ? .system(size: urdu) : english)
            .typesettingLanguage(.init(languageCode: .urdu), isEnabled: isUrdu)
    }

    private var reference: some View {
        Text(isUrdu ? entry.verse.urduReference : entry.verse.reference)
            .typesettingLanguage(.init(languageCode: .urdu), isEnabled: isUrdu)
    }

    var body: some View {
        let verse = entry.verse
        Group {
            switch family {
            case .accessoryRectangular:
                VStack(alignment: side.horizontal, spacing: 1) {
                    meaning(urdu: 14, english: .caption).lineLimit(isUrdu ? 2 : 3)
                        .multilineTextAlignment(isUrdu ? .trailing : .leading)
                        .minimumScaleFactor(isUrdu ? 0.8 : 1)
                    reference.font(.caption2).foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: side)
            case .systemSmall:
                VStack(alignment: side.horizontal, spacing: 6) {
                    Image(systemName: "quote.opening").foregroundStyle(WidgetPalette.gold)
                    meaning(urdu: 18, english: .subheadline.weight(.medium))
                        .multilineTextAlignment(isUrdu ? .trailing : .leading)
                        .minimumScaleFactor(0.8)
                    Spacer(minLength: 0)
                    reference.font(.caption2.weight(.semibold)).foregroundStyle(WidgetPalette.green)
                }
                .frame(maxWidth: .infinity, alignment: side)
            default:
                VStack(spacing: family == .systemLarge ? 18 : isUrdu ? 5 : 8) {
                    Text("Verse of the day").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Spacer(minLength: 0)
                    Text(verse.arabic)
                        .font(.system(size: family == .systemLarge ? 34 : 24))
                        .environment(\.layoutDirection, .rightToLeft)
                        .multilineTextAlignment(.center)
                        .foregroundStyle(WidgetPalette.green)
                        .minimumScaleFactor(0.6)
                    meaning(urdu: family == .systemLarge ? 25 : 17, english: family == .systemLarge ? .title3 : .subheadline)
                        .multilineTextAlignment(.center)
                        .minimumScaleFactor(0.8)
                    reference.font(.caption.weight(.semibold)).foregroundStyle(WidgetPalette.gold)
                    Spacer(minLength: 0)
                }
            }
        }
        .widgetCard()
    }
}

// MARK: - Qibla

struct QiblaWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "Qibla", provider: DauraProvider()) { entry in
            QiblaAccessoryView(entry: entry)
                .widgetURL(DauraLink.qibla.url)
        }
        .configurationDisplayName("Qibla")
        .description("The direction of the Qibla from true north.")
        .supportedFamilies([.accessoryCircular, .accessoryInline])
    }
}

struct QiblaAccessoryView: View {
    var entry: DauraEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        Group {
            if let place = entry.place {
                let degrees = Qibla.bearing(latitude: place.latitude, longitude: place.longitude)
                if family == .accessoryInline {
                    Label("Qibla \(Int(degrees.rounded()))° \(Qibla.compass(degrees))", systemImage: "location.north.line")
                } else {
                    ZStack {
                        AccessoryWidgetBackground()
                        VStack(spacing: 0) {
                            Text("N").font(.system(size: 8, weight: .bold)).foregroundStyle(.secondary)
                            Image(systemName: "location.north.fill")
                                .font(.system(size: 18, weight: .semibold))
                                .rotationEffect(.degrees(degrees))
                                .widgetAccentable()
                            Text("\(Int(degrees.rounded()))°").font(.system(size: 11, weight: .bold))
                        }
                    }
                    .accessibilityLabel("Qibla \(Int(degrees.rounded())) degrees from north")
                }
            } else {
                Image(systemName: "location.north.line")
            }
        }
        .widgetCard()
    }
}
