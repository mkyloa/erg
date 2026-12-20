import ErgRemoteKit
import JellyfinAPI
import SwiftUI

/// Loading state for a screen's data.
enum Loadable<Value> {
	case loading
	case loaded(Value)
	case failed(String)

	var value: Value? {
		if case let .loaded(value) = self { return value }
		return nil
	}
}

/// Shows a spinner, an error with Retry, or the loaded content.
struct LoadableView<Value, Content: View>: View {
	let state: Loadable<Value>
	let retry: () -> Void
	@ViewBuilder let content: (Value) -> Content

	var body: some View {
		switch state {
		case .loading:
			ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
		case let .failed(message):
			ErrorView(message: message, retry: retry)
		case let .loaded(value):
			content(value)
		}
	}
}

struct ErrorView: View {
	let message: String
	var retry: (() -> Void)?

	var body: some View {
		VStack(spacing: 16) {
			Text(message)
				.multilineTextAlignment(.center)
				.foregroundStyle(Gruvbox.fg4)
			if let retry {
				Button("Retry", action: retry).buttonStyle(.borderedProminent)
			}
		}
		.padding(32)
		.frame(maxWidth: .infinity, maxHeight: .infinity)
	}
}

/// Remote image on a flat Gruvbox placeholder.
struct RemoteImage: View {
	let url: URL?
	var contentMode: ContentMode = .fill

	var body: some View {
		ZStack {
			Gruvbox.bg1
			if let url {
				AsyncImage(url: url) { phase in
					if let image = phase.image {
						image.resizable().aspectRatio(contentMode: contentMode)
					}
				}
			}
		}
		.clipped()
	}
}

/// Poster tile with title and subtitle under it.
struct PosterCard: View {
	let title: String
	let subtitle: String?
	let imageURL: URL?
	var aspectRatio: CGFloat = 2.0 / 3.0
	var progress: Double?
	var badge: String?

	var body: some View {
		VStack(alignment: .leading, spacing: 4) {
			Color.clear
				.aspectRatio(aspectRatio, contentMode: .fit)
				.overlay { RemoteImage(url: imageURL) }
				.overlay(alignment: .bottom) {
					if let progress, progress > 0 {
						GeometryReader { geometry in
							ZStack(alignment: .leading) {
								Gruvbox.bg0h.opacity(0.7)
								Gruvbox.yellow.frame(width: geometry.size.width * min(progress, 1))
							}
						}
						.frame(height: 4)
					}
				}
				.overlay(alignment: .topTrailing) {
					if let badge {
						Text(badge)
							.font(.caption2.weight(.semibold))
							.foregroundStyle(Gruvbox.bg0)
							.padding(.horizontal, 5)
							.padding(.vertical, 2)
							.background(Gruvbox.aqua, in: RoundedRectangle(cornerRadius: 4))
							.padding(4)
					}
				}
				.clipShape(RoundedRectangle(cornerRadius: 8))
			Text(title)
				.font(.subheadline)
				.foregroundStyle(Gruvbox.fg)
				.lineLimit(1)
			if let subtitle, !subtitle.isEmpty {
				Text(subtitle)
					.font(.caption)
					.foregroundStyle(Gruvbox.fg4)
					.lineLimit(1)
			}
		}
	}
}

struct SectionHeader: View {
	let title: String

	var body: some View {
		Text(title)
			.font(.headline)
			.foregroundStyle(Gruvbox.yellow)
			.frame(maxWidth: .infinity, alignment: .leading)
			.padding(.horizontal)
			.padding(.top, 12)
	}
}

/// A row of library items that opens each one.
struct ItemRow: View {
	@Environment(AppModel.self) private var model
	let title: String
	let items: [BaseItemDto]
	var wide = false

	var body: some View {
		VStack(alignment: .leading, spacing: 8) {
			SectionHeader(title: title)
			ScrollView(.horizontal, showsIndicators: false) {
				LazyHStack(alignment: .top, spacing: 12) {
					ForEach(items, id: \.id) { item in
						NavigationLink(value: Route(item)) {
							PosterCard(
								title: item.title,
								subtitle: item.subtitle,
								imageURL: wide
									? model.library.imageURL(item, type: .thumb) ?? model.library.imageURL(item, type: .backdrop) ?? model.library.imageURL(item)
									: model.library.imageURL(item),
								aspectRatio: wide ? 16.0 / 9.0 : 2.0 / 3.0,
								progress: item.watchProgress
							)
							.frame(width: wide ? 220 : 120)
						}
						.buttonStyle(.plain)
					}
				}
				.padding(.horizontal)
			}
		}
	}
}

/// Toast at the bottom of the screen for command results and errors.
struct ToastView: View {
	@Environment(AppModel.self) private var model

	var body: some View {
		if let message = model.toast {
			Text(message)
				.font(.subheadline)
				.foregroundStyle(Gruvbox.fg)
				.padding(.horizontal, 16)
				.padding(.vertical, 10)
				.background(Gruvbox.bg2, in: Capsule())
				.padding(.bottom, 72)
				.padding(.horizontal)
				.transition(.move(edge: .bottom).combined(with: .opacity))
				.onTapGesture { model.toast = nil }
				.animation(.easeInOut, value: model.toast)
		}
	}
}
