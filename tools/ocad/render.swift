// Renders the first page of a PDF map to a PNG with a white background: swift render.swift <karta.pdf> <ut.png> <pixlar per punkt>
import Foundation
import PDFKit
import CoreGraphics
import ImageIO
import UniformTypeIdentifiers

let args = CommandLine.arguments
let url = URL(fileURLWithPath: args[1])
let pixelsPerPoint = Double(args[3])!
guard let doc = PDFDocument(url: url), let page = doc.page(at: 0) else { fatalError("no pdf") }
let box = page.bounds(for: .mediaBox)
print("box:", box)
let w = Int(box.width * pixelsPerPoint), h = Int(box.height * pixelsPerPoint)
let cs = CGColorSpaceCreateDeviceRGB()
let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: cs,
                    bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
ctx.interpolationQuality = .high
ctx.setShouldAntialias(true)
ctx.scaleBy(x: pixelsPerPoint, y: pixelsPerPoint)
page.draw(with: .mediaBox, to: ctx)
let image = ctx.makeImage()!
let dest = CGImageDestinationCreateWithURL(URL(fileURLWithPath: args[2]) as CFURL, UTType.png.identifier as CFString, 1, nil)!
CGImageDestinationAddImage(dest, image, nil)
CGImageDestinationFinalize(dest)
print("size:", w, h)
