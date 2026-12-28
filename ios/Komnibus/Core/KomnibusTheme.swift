import SwiftUI

public enum ThemeColorMode: String, Codable, CaseIterable, Sendable {
    case dark = "DARK"
    case light = "LIGHT"
    case system = "SYSTEM"

    public var displayName: String {
        switch self {
        case .dark: return "Dark"
        case .light: return "Light"
        case .system: return "System"
        }
    }
}

public enum AppVisualStyle: String, Codable, CaseIterable, Sendable {
    case comicHero = "COMIC_HERO"
    case cleanMaterial = "CLEAN_MATERIAL"

    public var displayName: String {
        switch self {
        case .comicHero: return "Comic Hero"
        case .cleanMaterial: return "Clean Minimal"
        }
    }
}

public struct KomnibusPaletteSpec: Identifiable, Equatable, Sendable {
    public let id: String
    public let displayName: String
    public let subtitle: String
    public let issueTag: String
    public let background: Color
    public let surface: Color
    public let elevated: Color
    public let primary: Color
    public let onPrimary: Color
    public let secondary: Color
    public let onSecondary: Color
    public let onBackground: Color
    public let onSurfaceVariant: Color
    public let outline: Color
    public let isDark: Bool
}

public enum KomnibusPalettes {
    public static let lightPalettes: [KomnibusPaletteSpec] = [
        KomnibusPaletteSpec(
            id: "FOUR_COLOR_CLASSIC",
            displayName: "Four-Color Classic",
            subtitle: "Friendly Neighborhood Pulp • Hero Crimson, Action Yellow & Newsprint",
            issueTag: "ISSUE #01",
            background: Color(hex: 0xF8F7F2),
            surface: Color(hex: 0xFFFFFF),
            elevated: Color(hex: 0xEFECE2),
            primary: Color(hex: 0xE62429),
            onPrimary: .white,
            secondary: Color(hex: 0xFFCC00),
            onSecondary: Color(hex: 0x101218),
            onBackground: Color(hex: 0x101218),
            onSurfaceVariant: Color(hex: 0x4B5563),
            outline: Color(hex: 0x101218),
            isDark: false
        ),
        KomnibusPaletteSpec(
            id: "UP_UP_AND_AWAY",
            displayName: "Up, Up & Away!",
            subtitle: "Big Blue Boy Scout • Sky Cobalt, Sunburst Gold & Cloud Paper",
            issueTag: "CAPE #01",
            background: Color(hex: 0xF4F8FD),
            surface: .white,
            elevated: Color(hex: 0xE4EEF9),
            primary: Color(hex: 0x1565C0),
            onPrimary: .white,
            secondary: Color(hex: 0xFBC02D),
            onSecondary: Color(hex: 0x101218),
            onBackground: Color(hex: 0x0F172A),
            onSurfaceVariant: Color(hex: 0x475569),
            outline: Color(hex: 0x101218),
            isDark: false
        ),
        KomnibusPaletteSpec(
            id: "POWER_RING_DAYLIGHT",
            displayName: "In Brightest Day!",
            subtitle: "Cosmic Space Cop • Hero Emerald, Starlight Lime & Mint Paper",
            issueTag: "RING #01",
            background: Color(hex: 0xF2FAF5),
            surface: .white,
            elevated: Color(hex: 0xDCF2E4),
            primary: Color(hex: 0x0F8A43),
            onPrimary: .white,
            secondary: Color(hex: 0xA3E635),
            onSecondary: Color(hex: 0x101218),
            onBackground: Color(hex: 0x0B1F14),
            onSurfaceVariant: Color(hex: 0x3F5A4A),
            outline: Color(hex: 0x101218),
            isDark: false
        ),
        KomnibusPaletteSpec(
            id: "SORCERER_SUPREME_ISH",
            displayName: "Mystic Cape & Mustache",
            subtitle: "Astral Sanctum • Royal Amethyst, Enchanted Gold & Parchment",
            issueTag: "SPELL #01",
            background: Color(hex: 0xF8F5FC),
            surface: .white,
            elevated: Color(hex: 0xEDE5F7),
            primary: Color(hex: 0x7C3AED),
            onPrimary: .white,
            secondary: Color(hex: 0xF59E0B),
            onSecondary: Color(hex: 0x101218),
            onBackground: Color(hex: 0x170F24),
            onSurfaceVariant: Color(hex: 0x554769),
            outline: Color(hex: 0x101218),
            isDark: false
        ),
        KomnibusPaletteSpec(
            id: "FLAME_ON_SQUAD",
            displayName: "Atomic Orange!",
            subtitle: "Super-Science Family • Flame Tangerine, Rocket Teal & Silver Paper",
            issueTag: "BLAST #01",
            background: Color(hex: 0xFFF8F3),
            surface: .white,
            elevated: Color(hex: 0xFDECE0),
            primary: Color(hex: 0xEA580C),
            onPrimary: .white,
            secondary: Color(hex: 0x06B6D4),
            onSecondary: Color(hex: 0x101218),
            onBackground: Color(hex: 0x1C120B),
            onSurfaceVariant: Color(hex: 0x5E4B3E),
            outline: Color(hex: 0x101218),
            isDark: false
        ),
        KomnibusPaletteSpec(
            id: "BUBBLEGUM_BRAWLER",
            displayName: "Pow! Zap! Magenta!",
            subtitle: "Pop-Art Rebel • Shocking Pink, Electric Cyan & Bright Paper",
            issueTag: "POW #01",
            background: Color(hex: 0xFFF5FA),
            surface: .white,
            elevated: Color(hex: 0xFCE4F0),
            primary: Color(hex: 0xDB2777),
            onPrimary: .white,
            secondary: Color(hex: 0x22D3EE),
            onSecondary: Color(hex: 0x101218),
            onBackground: Color(hex: 0x1E0E17),
            onSurfaceVariant: Color(hex: 0x624455),
            outline: Color(hex: 0x101218),
            isDark: false
        ),
    ]

    public static let darkPalettes: [KomnibusPaletteSpec] = [
        KomnibusPaletteSpec(
            id: "CAPED_NOIR",
            displayName: "Brooding on Gargoyles",
            subtitle: "Billionaire Night Owl • Shadow Cobalt, Signal Ice & Pitch Black",
            issueTag: "NOIR #01",
            background: Color(hex: 0x05070C),
            surface: Color(hex: 0x0E131E),
            elevated: Color(hex: 0x161F30),
            primary: Color(hex: 0x0476F2),
            onPrimary: .white,
            secondary: Color(hex: 0x38BDF8),
            onSecondary: Color(hex: 0x05070C),
            onBackground: Color(hex: 0xF1F5F9),
            onSurfaceVariant: Color(hex: 0x94A3B8),
            outline: Color(hex: 0x1E293B),
            isDark: true
        ),
        KomnibusPaletteSpec(
            id: "HELLS_ALLEY",
            displayName: "Blind Justice Alley",
            subtitle: "Rooftop Lawyer by Night • Devil Crimson, Streetlamp Amber & Alley Shadow",
            issueTag: "ALLEY #01",
            background: Color(hex: 0x0F0708),
            surface: Color(hex: 0x1A0D0F),
            elevated: Color(hex: 0x261417),
            primary: Color(hex: 0xDC2626),
            onPrimary: .white,
            secondary: Color(hex: 0xF59E0B),
            onSecondary: Color(hex: 0x0F0708),
            onBackground: Color(hex: 0xF8ECEE),
            onSurfaceVariant: Color(hex: 0xB89BA0),
            outline: Color(hex: 0x3D1E23),
            isDark: true
        ),
        KomnibusPaletteSpec(
            id: "SYMBIOTE_MIDNIGHT",
            displayName: "We Are... Gooey",
            subtitle: "Midnight Anti-Hero • Neon Crimson, Bio-Teal & Obsidian",
            issueTag: "OOZE #01",
            background: Color(hex: 0x08060D),
            surface: Color(hex: 0x120E1C),
            elevated: Color(hex: 0x1D172B),
            primary: Color(hex: 0xFF244C),
            onPrimary: .white,
            secondary: Color(hex: 0x00E5FF),
            onSecondary: Color(hex: 0x08060D),
            onBackground: Color(hex: 0xF4F0FA),
            onSurfaceVariant: Color(hex: 0xA89EBD),
            outline: Color(hex: 0x2F2547),
            isDark: true
        ),
        KomnibusPaletteSpec(
            id: "DONT_MAKE_ME_ANGRY",
            displayName: "Lab Accident Glow",
            subtitle: "Purple Pants Required • Radioactive Green & Shredded Violet",
            issueTag: "SMASH #01",
            background: Color(hex: 0x060B07),
            surface: Color(hex: 0x0D1710),
            elevated: Color(hex: 0x15251A),
            primary: Color(hex: 0x22C55E),
            onPrimary: Color(hex: 0x041108),
            secondary: Color(hex: 0xC084FC),
            onSecondary: Color(hex: 0x060B07),
            onBackground: Color(hex: 0xECFDF2),
            onSurfaceVariant: Color(hex: 0x8FB89D),
            outline: Color(hex: 0x1E3A26),
            isDark: true
        ),
        KomnibusPaletteSpec(
            id: "ROYAL_CLAW",
            displayName: "Cat-Suit Royalty",
            subtitle: "Stealth Monarch • Kinetic Violet, Sovereign Gold & Indigo",
            issueTag: "CLAW #01",
            background: Color(hex: 0x0A0614),
            surface: Color(hex: 0x130C24),
            elevated: Color(hex: 0x1E1438),
            primary: Color(hex: 0xA855F7),
            onPrimary: .white,
            secondary: Color(hex: 0xFACC15),
            onSecondary: Color(hex: 0x0A0614),
            onBackground: Color(hex: 0xF5F0FF),
            onSurfaceVariant: Color(hex: 0xA899C8),
            outline: Color(hex: 0x312156),
            isDark: true
        ),
        KomnibusPaletteSpec(
            id: "BILLIONAIRE_TIN_CAN",
            displayName: "Cave-Built Tin Can",
            subtitle: "Powered-Armor HUD • Arc Cyan, Hot-Rod Gold & Carbon Black",
            issueTag: "MK-42",
            background: Color(hex: 0x070A10),
            surface: Color(hex: 0x101622),
            elevated: Color(hex: 0x192335),
            primary: Color(hex: 0x06B6D4),
            onPrimary: Color(hex: 0x041216),
            secondary: Color(hex: 0xF59E0B),
            onSecondary: Color(hex: 0x070A10),
            onBackground: Color(hex: 0xEDF8FC),
            onSurfaceVariant: Color(hex: 0x8FA7B8),
            outline: Color(hex: 0x1F3247),
            isDark: true
        ),
        KomnibusPaletteSpec(
            id: "SILVER_SPECTER",
            displayName: "Fist of the Full Moon",
            subtitle: "All-White Cape at Night • Lunar Silver, Steel Mist & Pure Black",
            issueTag: "MOON #01",
            background: Color(hex: 0x050608),
            surface: Color(hex: 0x0E1014),
            elevated: Color(hex: 0x181B22),
            primary: Color(hex: 0xE2E8F0),
            onPrimary: Color(hex: 0x050608),
            secondary: Color(hex: 0x94A3B8),
            onSecondary: Color(hex: 0x050608),
            onBackground: Color(hex: 0xF8FAFC),
            onSurfaceVariant: Color(hex: 0x94A3B8),
            outline: Color(hex: 0x2C323D),
            isDark: true
        ),
    ]

    public static func resolve(
        isDark: Bool,
        lightId: String,
        darkId: String,
        eInkMode: Bool
    ) -> KomnibusPaletteSpec {
        if eInkMode {
            return KomnibusPaletteSpec(
                id: "E_INK",
                displayName: "E-Ink",
                subtitle: "Pure high-contrast monochrome paper",
                issueTag: "INK #01",
                background: .white,
                surface: .white,
                elevated: Color(hex: 0xF1F1F1),
                primary: .black,
                onPrimary: .white,
                secondary: .black,
                onSecondary: .white,
                onBackground: .black,
                onSurfaceVariant: Color(hex: 0x333333),
                outline: .black,
                isDark: false
            )
        }
        if isDark {
            return darkPalettes.first(where: { $0.id == darkId }) ?? darkPalettes[0]
        } else {
            return lightPalettes.first(where: { $0.id == lightId }) ?? lightPalettes[0]
        }
    }
}

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

/// Halftone dot backdrop matching Android `ComicPaperBackdrop`.
public struct ComicPaperBackdrop: View {
    public let palette: KomnibusPaletteSpec
    public let style: AppVisualStyle
    public let eInkMode: Bool

    public init(palette: KomnibusPaletteSpec, style: AppVisualStyle, eInkMode: Bool) {
        self.palette = palette
        self.style = style
        self.eInkMode = eInkMode
    }

    public var body: some View {
        ZStack {
            palette.background.ignoresSafeArea()
            if style == .comicHero && !eInkMode {
                Canvas { context, size in
                    let uniformSpacing: CGFloat = 16
                    let uniformColor = palette.primary.opacity(palette.isDark ? 0.085 : 0.055)
                    let cols = Int(size.width / uniformSpacing) + 1
                    let rows = Int(size.height / uniformSpacing) + 1
                    for r in 0...rows {
                        let y = CGFloat(r) * uniformSpacing
                        let offsetX: CGFloat = r.isMultiple(of: 2) ? 0 : uniformSpacing * 0.5
                        for c in 0...cols {
                            let x = CGFloat(c) * uniformSpacing + offsetX
                            let radius: CGFloat = 1.35
                            context.fill(
                                Path(ellipseIn: CGRect(x: x - radius, y: y - radius, width: radius * 2, height: radius * 2)),
                                with: .color(uniformColor)
                            )
                        }
                    }

                    // Top-to-bottom masthead halftone wash
                    let topSpacing: CGFloat = 12
                    let topHeight: CGFloat = 220
                    let topCols = Int(size.width / topSpacing) + 1
                    let topRows = Int(topHeight / topSpacing)
                    for r in 0...topRows {
                        let y = CGFloat(r) * topSpacing
                        let fade = max(0, 1.0 - (y / topHeight))
                        let radius = 2.1 * fade
                        guard radius > 0.3 else { continue }
                        let color = palette.primary.opacity((palette.isDark ? 0.25 : 0.16) * fade)
                        let offsetX: CGFloat = r.isMultiple(of: 2) ? 0 : topSpacing * 0.5
                        for c in 0...topCols {
                            let x = CGFloat(c) * topSpacing + offsetX
                            context.fill(
                                Path(ellipseIn: CGRect(x: x - radius, y: y - radius, width: radius * 2, height: radius * 2)),
                                with: .color(color)
                            )
                        }
                    }

                    // Bottom-to-top footer halftone wash
                    let botHeight: CGFloat = 112
                    let botRows = Int(botHeight / topSpacing)
                    for r in 0...botRows {
                        let dy = CGFloat(r) * topSpacing
                        let y = size.height - dy
                        let fade = max(0, 1.0 - (dy / botHeight))
                        let radius = 1.85 * fade
                        guard radius > 0.3 else { continue }
                        let color = palette.primary.opacity((palette.isDark ? 0.15 : 0.10) * fade)
                        let offsetX: CGFloat = r.isMultiple(of: 2) ? 0 : topSpacing * 0.5
                        for c in 0...topCols {
                            let x = CGFloat(c) * topSpacing + offsetX
                            context.fill(
                                Path(ellipseIn: CGRect(x: x - radius, y: y - radius, width: radius * 2, height: radius * 2)),
                                with: .color(color)
                            )
                        }
                    }
                }
                .ignoresSafeArea()
                .allowsHitTesting(false)
            }
        }
    }
}

/// Iconic comic masthead wordmark matching Android `KomnibusPageTitleBadge` / `KomnibusBrandWordmark`.
public struct KomnibusPageTitleBadge: View {
    public let title: String
    public let tag: String?
    public let palette: KomnibusPaletteSpec
    public let style: AppVisualStyle

    public init(title: String, tag: String? = nil, palette: KomnibusPaletteSpec, style: AppVisualStyle) {
        self.title = title
        self.tag = tag
        self.palette = palette
        self.style = style
    }

    public var body: some View {
        if style == .comicHero {
            HStack(spacing: 8) {
                Text(title.uppercased())
                    .font(.system(size: 18, weight: .black))
                    .tracking(1.2)
                    .foregroundStyle(palette.onPrimary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(palette.primary)
                    .clipShape(RoundedRectangle(cornerRadius: 4))
                    .overlay(
                        RoundedRectangle(cornerRadius: 4)
                            .stroke(palette.isDark ? palette.secondary : Color(hex: 0x101218), lineWidth: 1.6)
                    )
                    .background(
                        RoundedRectangle(cornerRadius: 4)
                            .fill(palette.isDark ? Color.black.opacity(0.85) : Color(hex: 0x101218))
                            .offset(x: 3, y: 3)
                    )

                if let tag, !tag.isEmpty {
                    Text(tag.uppercased())
                        .font(.system(size: 10, weight: .black))
                        .tracking(0.8)
                        .foregroundStyle(palette.isDark ? palette.secondary : palette.onSecondary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 4)
                        .background(palette.isDark ? palette.elevated : palette.secondary)
                        .clipShape(RoundedRectangle(cornerRadius: 4))
                        .overlay(
                            RoundedRectangle(cornerRadius: 4)
                                .stroke(palette.isDark ? palette.primary : Color(hex: 0x101218), lineWidth: 1.2)
                        )
                }
            }
        } else {
            Text(title)
                .font(.title2.bold())
                .foregroundStyle(palette.onBackground)
        }
    }
}

/// Section header matching Android `SectionHeader` (vertical accent bar + uppercase black title).
public struct KomnibusSectionHeader: View {
    public let title: String
    public let palette: KomnibusPaletteSpec
    public let style: AppVisualStyle
    public var actionLabel: String? = nil
    public var onAction: (() -> Void)? = nil

    public var body: some View {
        HStack(spacing: 10) {
            if style == .comicHero {
                RoundedRectangle(cornerRadius: 2)
                    .fill(palette.primary)
                    .frame(width: 5, height: 18)
            }
            Text(style == .comicHero ? title.uppercased() : title)
                .font(.system(size: style == .comicHero ? 14 : 17, weight: style == .comicHero ? .black : .bold))
                .tracking(style == .comicHero ? 1.0 : 0)
                .foregroundStyle(palette.onBackground)
            Spacer()
            if let actionLabel, let onAction {
                Button(action: onAction) {
                    Text(style == .comicHero ? actionLabel.uppercased() : actionLabel)
                        .font(.system(size: 11, weight: .black))
                        .tracking(0.6)
                        .foregroundStyle(palette.secondary)
                }
            }
        }
        .padding(.vertical, 6)
    }
}

/// Comic panel card frame with optional hard offset shadow in Comic Hero mode.
public struct KomnibusCard<Content: View>: View {
    public let palette: KomnibusPaletteSpec
    public let style: AppVisualStyle
    public var cornerRadius: CGFloat = 12
    @ViewBuilder public let content: () -> Content

    public init(
        palette: KomnibusPaletteSpec,
        style: AppVisualStyle,
        cornerRadius: CGFloat = 12,
        @ViewBuilder content: @escaping () -> Content
    ) {
        self.palette = palette
        self.style = style
        self.cornerRadius = cornerRadius
        self.content = content
    }

    public var body: some View {
        content()
            .background(palette.surface)
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius))
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius)
                    .stroke(
                        style == .comicHero
                            ? (palette.isDark ? palette.primary.opacity(0.65) : Color(hex: 0x101218))
                            : palette.outline.opacity(0.4),
                        lineWidth: style == .comicHero ? 1.5 : 1.0
                    )
            )
            .background(
                Group {
                    if style == .comicHero {
                        RoundedRectangle(cornerRadius: cornerRadius)
                            .fill(palette.isDark ? Color.black.opacity(0.75) : Color(hex: 0x101218))
                            .offset(x: 3, y: 3)
                    }
                }
            )
    }
}
