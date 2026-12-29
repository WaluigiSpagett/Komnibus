import Foundation

public struct CuratedGuide: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let publisher: String
    public let badgeText: String
    public let category: String
    public let vibeCategory: String
    public let yearRange: String
    public let issueCount: Int
    public let subtitle: String
    public let whyReadIt: String
    public let accentHex: UInt32
    public let steps: [String]
}

public enum ReadingGuidesCatalog {
    public static let vibes: [String] = [
        "All Runs", "Movies & TV", "Modern Entry", "Street-Level Noir", "Cosmic & Sci-Fi", "Classic"
    ]

    public static let all: [CuratedGuide] = [
        CuratedGuide(
            id: "doomsday-hickman",
            title: "Before Avengers: Doomsday — Hickman's Time Runs Out & Doom",
            publisher: "MARVEL",
            badgeText: "BEFORE DOOMSDAY",
            category: "Movies & TV",
            vibeCategory: "Movies & TV",
            yearRange: "1989–2015",
            issueCount: 18,
            subtitle: "Doctor Doom's defining rise, the Illuminati's Incursion crisis, and Jonathan Hickman's relentless countdown to Secret Wars.",
            whyReadIt: "The single most recommended comic prep before Avengers: Doomsday—pairing Victor von Doom's essential origin and magic classics with Hickman's taut Avengers / New Avengers Incursion saga leading straight into Battleworld.",
            accentHex: 0x166534,
            steps: [
                "Fantastic Four by Jonathan Hickman (2009–2012)",
                "Avengers & New Avengers by Jonathan Hickman (2012–2015)",
                "Infinity (2013)",
                "Avengers: Time Runs Out (2014–2015)",
                "Secret Wars (2015) #1–9",
                "Infamous Iron Man (2016) #1–12",
            ]
        ),
        CuratedGuide(
            id: "secret-wars-2027",
            title: "Before Avengers: Secret Wars — Battleworld & The 1984 Classic",
            publisher: "MARVEL",
            badgeText: "UPCOMING • 2027",
            category: "Movies & TV",
            vibeCategory: "Movies & TV",
            yearRange: "1984–2016",
            issueCount: 12,
            subtitle: "Understand both pillars inspiring Avengers: Secret Wars—the nostalgic 1984 showcase and the operatic 2015 God Emperor Doom saga.",
            whyReadIt: "Understand both pillars inspiring Avengers: Secret Wars—the nostalgic 1984 action showcase and the operatic 2015 God Emperor Doom saga widely hailed as Marvel's greatest event.",
            accentHex: 0x7E22CE,
            steps: [
                "Marvel Super Heroes Secret Wars (1984) #1–12",
                "Avengers: Time Runs Out (Complete Collection)",
                "Secret Wars (2015) #1–9",
            ]
        ),
        CuratedGuide(
            id: "superman-2025",
            title: "Before Man of Tomorrow — Superman & Lex vs. Brainiac",
            publisher: "DC",
            badgeText: "UPCOMING • 2027",
            category: "Movies & TV",
            vibeCategory: "Movies & TV",
            yearRange: "2005–2012",
            issueCount: 14,
            subtitle: "Core inspiration behind James Gunn's DCU Superman & classic Lex/Brainiac showdowns.",
            whyReadIt: "Spotlights the hopeful humanity of Superman alongside his sharpest clashes with Lex Luthor and Brainiac so every psychological escalation hits harder.",
            accentHex: 0x0369A1,
            steps: [
                "All-Star Superman #1–12",
                "Superman: For All Seasons #1–4",
                "Superman: Birthright #1–12",
                "Whatever Happened to the Man of Tomorrow?",
            ]
        ),
        CuratedGuide(
            id: "fantastic-four-first-steps",
            title: "Before Fantastic Four: First Steps — Galactus & Silver Surfer",
            publisher: "MARVEL",
            badgeText: "CLASSIC SCI-FI",
            category: "Movies & TV",
            vibeCategory: "Cosmic & Sci-Fi",
            yearRange: "1966–2024",
            issueCount: 12,
            subtitle: "Silver Age & modern Galactus / Silver Surfer classics for Marvel's First Family.",
            whyReadIt: "Essential cosmic world-building from Lee & Kirby's Galactus Trilogy through Mark Russell's Life Story and Ryan North's acclaimed current run.",
            accentHex: 0x1D4ED8,
            steps: [
                "Fantastic Four (1961) #48–50 (The Galactus Trilogy)",
                "Fantastic Four: Life Story #1–6",
                "Fantastic Four by Ryan North (2022–Present)",
            ]
        ),
        CuratedGuide(
            id: "batman-noir",
            title: "Before The Batman Part II — Gotham's Frozen & Noir Classics",
            publisher: "DC",
            badgeText: "UPCOMING • 2028",
            category: "Movies & TV",
            vibeCategory: "Street-Level Noir",
            yearRange: "1987–2022",
            issueCount: 16,
            subtitle: "Detective-first noir stories steeped in Gotham fog, corruption, and winter mystery.",
            whyReadIt: "Captures the grounded detective atmosphere behind Matt Reeves' Gotham—perfect for late-night reading.",
            accentHex: 0x1E293B,
            steps: [
                "Batman: Year One",
                "Batman: The Long Halloween",
                "Batman: Dark Victory",
                "Batman: Heart of Ice",
            ]
        ),
    ]
}

public struct WeeklyPullItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let publisher: String
    public let releaseDate: String
}

public enum PullListCatalog {
    public static let defaultMainstream: [WeeklyPullItem] = [
        WeeklyPullItem(id: "asm", title: "Amazing Spider-Man", publisher: "Marvel", releaseDate: "2026-12-30"),
        WeeklyPullItem(id: "batman", title: "Batman", publisher: "DC", releaseDate: "2026-12-30"),
        WeeklyPullItem(id: "ult-sm", title: "Ultimate Spider-Man", publisher: "Marvel", releaseDate: "2026-12-30"),
        WeeklyPullItem(id: "abs-bat", title: "Absolute Batman", publisher: "DC", releaseDate: "2026-12-30"),
        WeeklyPullItem(id: "xmen", title: "Uncanny X-Men", publisher: "Marvel", releaseDate: "2026-12-30"),
    ]
}
