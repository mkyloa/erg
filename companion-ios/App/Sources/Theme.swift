import SwiftUI

/// Gruvbox dark palette (github.com/morhetz/gruvbox, MIT), the same values as Erg's colors_gruvbox.xml.
enum Gruvbox {
	static let bg0h = Color(hex: 0x1D2021)
	static let bg0 = Color(hex: 0x282828)
	static let bg1 = Color(hex: 0x3C3836)
	static let bg2 = Color(hex: 0x504945)
	static let bg3 = Color(hex: 0x665C54)
	static let bg4 = Color(hex: 0x7C6F64)
	static let gray = Color(hex: 0x928374)
	static let fg = Color(hex: 0xEBDBB2)
	static let fg3 = Color(hex: 0xBDAE93)
	static let fg4 = Color(hex: 0xA89984)
	static let red = Color(hex: 0xFB4934)
	static let green = Color(hex: 0xB8BB26)
	static let yellow = Color(hex: 0xFABD2F)
	static let blue = Color(hex: 0x83A598)
	static let aqua = Color(hex: 0x8EC07C)
	static let orange = Color(hex: 0xFE8019)
}

extension Color {
	init(hex: UInt32) {
		self.init(
			red: Double((hex >> 16) & 0xFF) / 255,
			green: Double((hex >> 8) & 0xFF) / 255,
			blue: Double(hex & 0xFF) / 255
		)
	}
}

extension View {
	/// Gruvbox background for scrolling screens and lists.
	func gruvboxBackground() -> some View {
		scrollContentBackground(.hidden).background(Gruvbox.bg0)
	}
}
