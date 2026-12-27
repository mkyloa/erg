// Renders erg brand assets (icon, banner, logo).
// Usage: swift tools/brand/render.swift app/src/main/res assets   (or "preview" to write previews to .)
import AppKit
import CoreText

let out = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "."
// Icon colors: Gruvbox bg0 and fg, the default theme's background and text
let background = CGColor(red: 0x28 / 255.0, green: 0x28 / 255.0, blue: 0x28 / 255.0, alpha: 1)
let sand = CGColor(red: 0xEB / 255.0, green: 0xDB / 255.0, blue: 0xB2 / 255.0, alpha: 1)
let white = CGColor(red: 1, green: 1, blue: 1, alpha: 1)

// The mark: two dunes as 2px rounded lines on a 24 grid (y down), like the app's icons.
// Keep in sync with ic_erg.xml and app_icon_foreground.xml.
func duneBack() -> CGPath {
	let p = CGMutablePath()
	p.move(to: CGPoint(x: 11, y: 8.6))
	p.addCurve(to: CGPoint(x: 16, y: 7), control1: CGPoint(x: 12.6, y: 7.6), control2: CGPoint(x: 14.4, y: 7))
	p.addCurve(to: CGPoint(x: 22, y: 11), control1: CGPoint(x: 18.6, y: 7), control2: CGPoint(x: 20.4, y: 8.8))
	return p
}
func duneFront() -> CGPath {
	let p = CGMutablePath()
	p.move(to: CGPoint(x: 2, y: 17.5))
	p.addCurve(to: CGPoint(x: 11.5, y: 11.5), control1: CGPoint(x: 5.5, y: 13.8), control2: CGPoint(x: 8.6, y: 11.5))
	p.addCurve(to: CGPoint(x: 22, y: 17.5), control1: CGPoint(x: 15, y: 11.5), control2: CGPoint(x: 18.6, y: 14.2))
	return p
}

func makeContext(_ w: Int, _ h: Int) -> CGContext {
	let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0,
		space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
	// Flip to y-down so path coordinates match Android's
	ctx.translateBy(x: 0, y: CGFloat(h)); ctx.scaleBy(x: 1, y: -1)
	return ctx
}

func save(_ ctx: CGContext, _ name: String) {
	let img = ctx.makeImage()!
	let rep = NSBitmapImageRep(cgImage: img)
	let data = rep.representation(using: .png, properties: [:])!
	let url = URL(fileURLWithPath: out).appendingPathComponent(name)
	try! FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
	try! data.write(to: url)
	print("wrote \(name) \(ctx.width)x\(ctx.height)")
}

/// Square launcher icon: the mark on the theme background.
func icon(_ px: Int, _ name: String, rounded: Bool = true) {
	let ctx = makeContext(px, px)
	let s = CGFloat(px)
	if rounded {
		ctx.addPath(CGPath(roundedRect: CGRect(x: 0, y: 0, width: s, height: s), cornerWidth: s * 0.18, cornerHeight: s * 0.18, transform: nil))
		ctx.clip()
	}
	ctx.setFillColor(background); ctx.fill(CGRect(x: 0, y: 0, width: s, height: s))
	// The adaptive icon places the 24 grid at 2.6x in a 108 viewport (see app_icon_foreground.xml);
	// map that viewport onto the icon, zooming in on the 76dp a launcher shows
	let scale = s / 76.0
	ctx.translateBy(x: -16 * scale, y: -16 * scale)
	ctx.scaleBy(x: scale, y: scale)
	ctx.translateBy(x: 22.8, y: 22.15)
	ctx.scaleBy(x: 2.6, y: 2.6)
	ctx.setLineWidth(2); ctx.setLineCap(.round); ctx.setLineJoin(.round)
	ctx.setStrokeColor(sand.copy(alpha: 0.5)!); ctx.addPath(duneBack()); ctx.strokePath()
	ctx.setStrokeColor(sand); ctx.addPath(duneFront()); ctx.strokePath()
	save(ctx, name)
}

/// Draws "erg" (always lowercase), centered at (cx, cy), x-height ≈ xHeight. The g's descender
/// hangs below: the word is centered on its x-height band, nudged up by a third of the descender.
func wordmark(_ ctx: CGContext, cx: CGFloat, cy: CGFloat, xHeight: CGFloat, color: CGColor) {
	let fontPath = "/System/Library/Fonts/Supplemental/DIN Condensed Bold.ttf"
	let desc = CTFontManagerCreateFontDescriptorsFromURL(URL(fileURLWithPath: fontPath) as CFURL) as! [CTFontDescriptor]
	let probe = CTFontCreateWithFontDescriptor(desc[0], 100, nil)
	let size = 100 * xHeight / CTFontGetXHeight(probe)
	let font = CTFontCreateWithFontDescriptor(desc[0], size, nil)
	let tracking = size * 0.08
	let attrs: [NSAttributedString.Key: Any] = [
		NSAttributedString.Key(kCTFontAttributeName as String): font,
		NSAttributedString.Key(kCTForegroundColorAttributeName as String): color,
		NSAttributedString.Key(kCTKernAttributeName as String): tracking,
	]
	let line = CTLineCreateWithAttributedString(NSAttributedString(string: "erg", attributes: attrs))
	let bounds = CTLineGetImageBounds(line, ctx)
	ctx.saveGState()
	// Text draws y-up: undo the flip locally
	ctx.translateBy(x: 0, y: CGFloat(ctx.height)); ctx.scaleBy(x: 1, y: -1)
	let yUp = CGFloat(ctx.height) - cy
	let descender = -bounds.minY
	ctx.textPosition = CGPoint(x: cx - bounds.width / 2 - bounds.minX, y: yUp - xHeight / 2 + descender / 3)
	CTLineDraw(line, ctx)
	ctx.restoreGState()
}

/// TV launcher banner (16:9): the white wordmark on a transparent background, so it sits on the
/// launcher's wallpaper like icon-pack banners (Projectivy + Projectify) instead of a black box.
func banner(_ w: Int, _ name: String) {
	let h = w * 9 / 16
	let ctx = makeContext(w, h)
	wordmark(ctx, cx: CGFloat(w) / 2, cy: CGFloat(h) / 2, xHeight: CGFloat(h) * 0.31, color: white)
	save(ctx, name)
}

/// Transparent splash/toolbar logo, same canvas as DUNE's (3:2).
func logo(_ w: Int, _ name: String) {
	let h = w * 2 / 3
	let ctx = makeContext(w, h)
	wordmark(ctx, cx: CGFloat(w) / 2, cy: CGFloat(h) / 2, xHeight: CGFloat(h) * 0.135, color: white)
	save(ctx, name)
}

let mode = CommandLine.arguments.count > 2 ? CommandLine.arguments[2] : "preview"
if mode == "preview" {
	icon(512, "preview_icon.png")
	banner(960, "preview_banner.png")
	logo(1350, "preview_logo.png")
} else {
	for (dpi, iconPx, bannerW) in [("mdpi", 80, 160), ("hdpi", 120, 240), ("xhdpi", 160, 320), ("xxhdpi", 240, 480), ("xxxhdpi", 320, 640)] {
		icon(iconPx, "mipmap-\(dpi)/app_icon.png", rounded: false)
		banner(bannerW, "mipmap-\(dpi)/app_banner.png")
	}
	banner(320, "drawable/app_banner.png")
	logo(1350, "drawable/app_logo.png")
}
