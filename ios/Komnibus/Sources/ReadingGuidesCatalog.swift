import Foundation

public struct CuratedGuide: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let category: String
    public let subtitle: String
    public let steps: [String]
}

public enum ReadingGuidesCatalog {
    public static let all: [CuratedGuide] = [
        CuratedGuide(
            id: "doomsday-hickman",
            title: "Road to Avengers: Doomsday",
            category: "Movie Reading Order",
            subtitle: "Jonathan Hickman's Time Runs Out, Secret Wars & Doctor Doom essentials",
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
            id: "superman-2025",
            title: "Superman (DCU) Essentials",
            category: "Movie Reading Order",
            subtitle: "Core inspiration behind James Gunn's DCU Superman",
            steps: [
                "All-Star Superman #1–12",
                "Superman: For All Seasons #1–4",
                "Superman: Birthright #1–12",
                "Whatever Happened to the Man of Tomorrow?",
            ]
        ),
        CuratedGuide(
            id: "fantastic-four-first-steps",
            title: "Fantastic Four: First Steps",
            category: "Movie Reading Order",
            subtitle: "Silver Age & modern Galactus / Silver Surfer classics",
            steps: [
                "Fantastic Four (1961) #48–50 (The Galactus Trilogy)",
                "Fantastic Four: Life Story #1–6",
                "Fantastic Four by Ryan North (2022–Present)",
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
        WeeklyPullItem(id: "asm", title: "Amazing Spider-Man", publisher: "Marvel", releaseDate: "This Week"),
        WeeklyPullItem(id: "batman", title: "Batman", publisher: "DC", releaseDate: "This Week"),
        WeeklyPullItem(id: "ult-sm", title: "Ultimate Spider-Man", publisher: "Marvel", releaseDate: "This Week"),
        WeeklyPullItem(id: "abs-bat", title: "Absolute Batman", publisher: "DC", releaseDate: "This Week"),
        WeeklyPullItem(id: "xmen", title: "Uncanny X-Men", publisher: "Marvel", releaseDate: "This Week"),
    ]
}
