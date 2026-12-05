import SwiftUI
import UIKit
import AVFoundation
import CoreMotion

// Дополнения «Итогов года»: свой бит (синтез на лету, без чужой музыки), вибрация в такт,
// параллакс от наклона телефона, конфетти из ключей, пиксельный переход, счётчик чисел, фото года.

// MARK: - Ритм

/// Общий отсчёт бита: фигуры, цифры, звук и вибрация считают удары от одной точки.
enum RecapBeat {
    static let bpm: Double = 120
    static var period: Double { 60 / bpm }
    nonisolated(unsafe) static var origin = Date()
    /// 0…1: короткий толчок в момент удара.
    static func pulse(_ now: Date) -> CGFloat {
        let t = now.timeIntervalSince(origin)
        let phase = (t.truncatingRemainder(dividingBy: period) + period).truncatingRemainder(dividingBy: period) / period
        return CGFloat(pow(max(0, cos(phase * .pi * 2)), 10))
    }
    static func index(_ now: Date) -> Int { Int(floor(now.timeIntervalSince(origin) / period)) }
}

// MARK: - Звук: синтезированный луп 120 BPM

/// Диагностика звука — только в отладочной сборке.
private func log(_ s: @autoclosure () -> String) {
    #if DEBUG
    print(s())
    #endif
}

/// Бочка, хэт и мягкий аккордовый «пэд» (Am–F–C–G), 8 секунд по кругу.
/// Категория `.playback` + `mixWithOthers`: играет и в беззвучном режиме (как сторис), чужую музыку не останавливает.
/// Выключается кнопкой динамика в шапке итогов.
@MainActor
final class RecapAudio {
    private let engine = AVAudioEngine()
    private let player = AVAudioPlayerNode()
    private var buffer: AVAudioPCMBuffer?
    private(set) var isPlaying = false

    private var attached = false

    func start() {
        guard !isPlaying else { return }
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: [.mixWithOthers])
            try AVAudioSession.sharedInstance().setActive(true)
        } catch { log("[RecapAudio] session error: \(error)"); return }
        let format = AVAudioFormat(standardFormatWithSampleRate: 44_100, channels: 1)!
        if buffer == nil { buffer = Self.makeLoop(format: format) }
        guard let buffer else { log("[RecapAudio] no buffer"); return }
        if !attached {
            engine.attach(player)
            engine.connect(player, to: engine.mainMixerNode, format: format)
            attached = true
        }
        engine.mainMixerNode.outputVolume = 0.8
        engine.prepare()
        do { try engine.start() } catch { log("[RecapAudio] engine error: \(error)"); return }
        player.scheduleBuffer(buffer, at: nil, options: .loops)
        player.play()
        RecapBeat.origin = Date()
        isPlaying = true
        log("[RecapAudio] playing, frames=\(buffer.frameLength), route=\(AVAudioSession.sharedInstance().currentRoute.outputs.map(\.portType.rawValue))")
    }

    func stop() {
        guard isPlaying else { return }
        player.stop()
        engine.stop()
        isPlaying = false
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private static func makeLoop(format: AVAudioFormat) -> AVAudioPCMBuffer? {
        let sr = format.sampleRate
        let beat = 60.0 / RecapBeat.bpm
        let bars = 4, beatsPerBar = 4
        let total = Int(sr * beat * Double(bars * beatsPerBar))
        guard let buf = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(total)),
              let out = buf.floatChannelData?[0] else { return nil }
        buf.frameLength = AVAudioFrameCount(total)
        for i in 0..<total { out[i] = 0 }

        // аккорды по такту: Am, F, C, G (частоты трёх нот)
        let chords: [[Double]] = [[220.0, 261.63, 329.63], [174.61, 220.0, 261.63], [196.0, 261.63, 329.63], [196.0, 246.94, 293.66]]
        let barLen = Int(sr * beat * Double(beatsPerBar))
        for (b, chord) in chords.enumerated() {
            for n in 0..<barLen {
                let i = b * barLen + n
                let t = Double(n) / sr
                let env = min(1, t / 0.4) * min(1, (Double(barLen - n) / sr) / 0.3)
                var v = 0.0
                for f in chord { v += sin(2 * .pi * f * t) + 0.3 * sin(2 * .pi * f * 2 * t) }
                out[i] += Float(v * 0.025 * env)
            }
        }
        // бочка на каждую долю, хэт — между долями
        var seed: UInt64 = 7
        func noise() -> Double { seed = seed &* 6364136223846793005 &+ 1; return Double(Int64(bitPattern: seed >> 11) % 2000) / 1000 - 1 }
        let beatLen = Int(sr * beat)
        for k in 0..<(bars * beatsPerBar) {
            let start = k * beatLen
            var phase = 0.0
            for n in 0..<Int(sr * 0.28) where start + n < total {
                let t = Double(n) / sr
                let f = 45 + 110 * exp(-t * 28)
                phase += 2 * .pi * f / sr
                out[start + n] += Float(sin(phase) * exp(-t * 11) * 0.75)
            }
            let hat = start + beatLen / 2
            var prev = 0.0
            for n in 0..<Int(sr * 0.05) where hat + n < total {
                let x = noise(); let hp = x - prev; prev = x
                out[hat + n] += Float(hp * exp(-Double(n) / sr * 70) * 0.12)
            }
        }
        // мягкое ограничение, чтобы не было щелчков
        for i in 0..<total { out[i] = tanhf(out[i] * 1.2) * 0.85 }
        return buf
    }
}

// MARK: - Наклон телефона

@MainActor
@Observable
final class RecapMotion {
    private let manager = CMMotionManager()
    var tilt: CGSize = .zero

    func start() {
        guard manager.isDeviceMotionAvailable, !manager.isDeviceMotionActive else { return }
        manager.deviceMotionUpdateInterval = 1.0 / 30
        manager.startDeviceMotionUpdates(to: .main) { [weak self] m, _ in
            guard let self, let m else { return }
            let x = max(-1, min(1, m.attitude.roll / 0.6))
            let y = max(-1, min(1, (m.attitude.pitch - 0.7) / 0.6))
            self.tilt = CGSize(width: x, height: y)
        }
    }
    func stop() { manager.stopDeviceMotionUpdates() }
}

// MARK: - Пиксельный переход

/// Новый слайд собирается из квадратиков, проявляющихся в случайном порядке.
struct PixelRevealShape: Shape {
    var progress: CGFloat
    var animatableData: CGFloat { get { progress } set { progress = newValue } }
    func path(in r: CGRect) -> Path {
        if progress >= 0.999 { return Path(r.insetBy(dx: -50, dy: -50)) }
        let cols = 11
        let size = r.width / CGFloat(cols)
        let rows = Int(ceil(r.height / size))
        var p = Path()
        for row in 0..<rows {
            for col in 0..<cols {
                let i = Double(row * cols + col)
                let seed = (sin(i * 12.9898) * 43758.5453).truncatingRemainder(dividingBy: 1)
                let s = CGFloat(abs(seed))
                let local = min(1, max(0, (progress * 1.6 - s * 0.6)))
                guard local > 0 else { continue }
                let side = size * local + 0.6
                p.addRect(CGRect(x: r.minX + CGFloat(col) * size + (size - side) / 2,
                                 y: r.minY + CGFloat(row) * size + (size - side) / 2, width: side, height: side))
            }
        }
        return p
    }
}

// MARK: - Счётчик

/// Число «набегает» от нуля с замедлением в конце, затем пульсирует в ритм.
struct CountUpText: View {
    let value: Int
    let active: Bool
    let reduce: Bool
    var delay: Double = 0.3
    var duration: Double = 1.3
    @State private var start: Date?

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: finished)) { ctx in
            Text(verbatim: "\(current(ctx.date))").monospacedDigit()
        }
        .onAppear { if active && !reduce { start = Date().addingTimeInterval(delay) } }
        .accessibilityLabel("\(value)")
    }
    private var finished: Bool {
        guard let start, !reduce else { return true }
        return Date().timeIntervalSince(start) > duration + 0.1
    }
    private func current(_ now: Date) -> Int {
        guard let start, !reduce, active else { return value }
        let t = min(1, max(0, now.timeIntervalSince(start) / duration))
        let eased = 1 - pow(1 - t, 3)
        return Int((Double(value) * eased).rounded())
    }
}

// MARK: - Конфетти из ключей и замков

struct KeyConfetti: View {
    let colors: [Color]
    let active: Bool
    @State private var start = Date()
    private struct Bit { let x: CGFloat; let delay: Double; let speed: CGFloat; let spin: Double; let sway: CGFloat; let symbol: Int; let color: Int; let size: CGFloat }
    private let bits: [Bit] = (0..<42).map { i in
        func r(_ k: Double) -> Double { abs((sin(Double(i) * k) * 43758.5453).truncatingRemainder(dividingBy: 1)) }
        return Bit(x: CGFloat(r(12.9898)), delay: r(78.233) * 0.9, speed: CGFloat(260 + r(39.34) * 260),
                   spin: (r(11.1) - 0.5) * 720, sway: CGFloat(r(5.7) * 40), symbol: i % 4, color: i % 4, size: CGFloat(16 + r(3.3) * 14))
    }
    private let symbols = ["key.fill", "lock.fill", "sparkle", "star.fill"]
    private static let symbolIDs: [Int] = (0..<4).flatMap { s in (0..<4).map { c in s * 10 + c } }

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 60, paused: !active)) { ctx in
            let t = ctx.date.timeIntervalSince(start)
            Canvas { gc, size in
                for b in bits {
                    let tt = t - b.delay
                    guard tt > 0, tt < 4.5 else { continue }
                    let y = -40 + b.speed * CGFloat(tt) + 60 * CGFloat(tt * tt)
                    guard y < size.height + 40 else { continue }
                    let x = b.x * size.width + sin(tt * 3 + Double(b.x) * 10) * b.sway
                    guard let sym = gc.resolveSymbol(id: b.symbol * 10 + b.color) else { continue }
                    gc.drawLayer { l in
                        l.translateBy(x: x, y: y)
                        l.rotate(by: .degrees(b.spin * tt))
                        l.opacity = tt > 3.5 ? max(0, 4.5 - tt) : 1
                        l.draw(sym, at: .zero)
                    }
                }
            } symbols: {
                // один плоский ForEach: вложенные списки символов Canvas не поддерживает (падение)
                ForEach(Self.symbolIDs, id: \.self) { id in
                    Image(systemName: symbols[id / 10]).font(.system(size: 22, weight: .bold))
                        .foregroundStyle(colors[(id % 10) % colors.count]).tag(id)
                }
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .onAppear { start = Date() }
    }
}

// MARK: - Фото года

enum RecapPhotos {
    /// Миниатюры фото из уже открытых кейсов. Расшифровываются только в память, на диск не пишутся.
    @MainActor
    static func load(store: AppStore, limit: Int = 8) async -> [UIImage] {
        var out: [UIImage] = []
        for c in store.activeCases where c.isUnlocked {
            guard out.count < limit, let files = try? await store.repo.listFiles(caseID: c.id) else { continue }
            for f in files where [.jpg, .heic, .png].contains(f.kind) {
                guard out.count < limit, let data = try? await store.repo.openFile(id: f.id),
                      let img = UIImage(data: data) else { continue }
                let thumb = await img.byPreparingThumbnail(ofSize: CGSize(width: 360, height: 360)) ?? img
                out.append(thumb)
            }
        }
        return out
    }
}

/// Две ленты фото, плывущие навстречу друг другу под наклоном.
struct PhotoMarquee: View {
    let photos: [UIImage]
    let accent: Color
    let active: Bool
    let reduce: Bool
    @State private var shown = false
    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !active || reduce)) { ctx in
            let t = reduce ? 0 : ctx.date.timeIntervalSinceReferenceDate
            VStack(spacing: 14) {
                row(Array(photos.prefix((photos.count + 1) / 2)), shift: CGFloat(t * 38), tilt: -6)
                row(Array(photos.suffix(photos.count / 2)).isEmpty ? photos : Array(photos.suffix(photos.count / 2)),
                    shift: -CGFloat(t * 30), tilt: -6)
            }
        }
        .scaleEffect(shown || reduce ? 1 : 0.6)
        .opacity(shown || reduce ? 1 : 0)
        .animation(.spring(response: 0.7, dampingFraction: 0.65).delay(0.25), value: shown)
        .onAppear { shown = true }
        .accessibilityHidden(true)
    }
    private func row(_ items: [UIImage], shift: CGFloat, tilt: Double) -> some View {
        let w: CGFloat = 132, gap: CGFloat = 12
        let span = CGFloat(max(items.count, 1)) * (w + gap)
        let off = (shift.truncatingRemainder(dividingBy: span) + span).truncatingRemainder(dividingBy: span)
        return HStack(spacing: gap) {
            ForEach(0..<(items.count * 3), id: \.self) { i in
                Image(uiImage: items[i % items.count]).resizable().scaledToFill()
                    .frame(width: w, height: w * 1.15).clipped()
                    .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(.white, lineWidth: 4))
                    .rotationEffect(.degrees(i % 2 == 0 ? 3 : -3))
            }
        }
        .offset(x: off - span)
        .rotationEffect(.degrees(tilt))
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
