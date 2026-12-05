import SwiftUI
import UIKit

// Анимации-«радости» по всему приложению: волна замков, шифрование нового файла,
// сминание при удалении, круговая смена темы. Все учитывают «Уменьшение движения».

private var lkReduce: Bool { UIAccessibility.isReduceMotionEnabled || LKA11y.reduceMotion }

// MARK: - Волна замков («Закрыть все» / встряхивание)

/// Печать-замок поверх карточки: появляется с задержкой по индексу, по карточкам прокатывается волна.
struct LockWaveStamp: View {
    let trigger: Int
    let delay: Double
    var radius: CGFloat = 24

    private struct V { var scale: CGFloat = 0; var opacity: Double = 0; var ring: CGFloat = 0.6; var ringOpacity: Double = 0 }

    var body: some View {
        if lkReduce { Color.clear } else {
            ZStack {
                RoundedRectangle(cornerRadius: radius, style: .continuous).fill(Color.lkAccent.opacity(0.22))
                Circle().stroke(Color.lkAccent, lineWidth: 3).frame(width: 60, height: 60)
                    .modifier(RingMod())
                Image(systemName: "lock.fill").font(.system(size: 26, weight: .heavy)).foregroundStyle(.white)
                    .frame(width: 58, height: 58).background(Color.lkAccent, in: Circle())
                    .shadow(color: Color.lkAccent.opacity(0.5), radius: 12)
            }
            .allowsHitTesting(false)
            .keyframeAnimator(initialValue: V(), trigger: trigger) { content, v in
                content.environment(\.lkStampRing, v.ring).environment(\.lkStampRingOpacity, v.ringOpacity)
                    .scaleEffect(v.scale).opacity(v.opacity)
            } keyframes: { _ in
                KeyframeTrack(\.scale) {
                    LinearKeyframe(0.3, duration: delay)
                    SpringKeyframe(1.08, duration: 0.28, spring: .bouncy)
                    SpringKeyframe(1, duration: 0.2)
                    LinearKeyframe(1, duration: 0.45)
                    CubicKeyframe(0.85, duration: 0.25)
                }
                KeyframeTrack(\.opacity) {
                    LinearKeyframe(0, duration: delay)
                    LinearKeyframe(1, duration: 0.12)
                    LinearKeyframe(1, duration: 0.81)
                    LinearKeyframe(0, duration: 0.25)
                }
                KeyframeTrack(\.ring) {
                    LinearKeyframe(0.6, duration: delay + 0.1)
                    CubicKeyframe(2.2, duration: 0.6)
                }
                KeyframeTrack(\.ringOpacity) {
                    LinearKeyframe(0, duration: delay + 0.1)
                    LinearKeyframe(0.9, duration: 0.05)
                    CubicKeyframe(0, duration: 0.55)
                }
            }
            .accessibilityHidden(true)
        }
    }
}

private struct StampRingKey: EnvironmentKey { static let defaultValue: CGFloat = 0.6 }
private struct StampRingOpacityKey: EnvironmentKey { static let defaultValue: Double = 0 }
extension EnvironmentValues {
    var lkStampRing: CGFloat { get { self[StampRingKey.self] } set { self[StampRingKey.self] = newValue } }
    var lkStampRingOpacity: Double { get { self[StampRingOpacityKey.self] } set { self[StampRingOpacityKey.self] = newValue } }
}
private struct RingMod: ViewModifier {
    @Environment(\.lkStampRing) private var ring
    @Environment(\.lkStampRingOpacity) private var op
    func body(content: Content) -> some View { content.scaleEffect(ring).opacity(op) }
}

// MARK: - Шифрование нового файла

/// Поверх иконки нового файла бегут случайные символы, затем защёлкивается замок и всё растворяется.
struct EncryptFlash: View {
    var cornerRadius: CGFloat = 15
    @State private var start = Date()
    private static let glyphs = Array("0123456789ABCDEF#%&@")
    var body: some View {
        if lkReduce { Color.clear } else {
            TimelineView(.animation(minimumInterval: 1.0 / 20)) { ctx in
                let t = ctx.date.timeIntervalSince(start)
                ZStack {
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous).fill(Color.lkCard)
                    if t < 0.9 {
                        VStack(spacing: 0) {
                            ForEach(0..<3, id: \.self) { _ in
                                Text(verbatim: String((0..<3).map { _ in Self.glyphs.randomElement() ?? "0" }))
                                    .font(.lkMono(11, .bold)).foregroundStyle(Color.lkAccent)
                            }
                        }
                    } else {
                        Image(systemName: "lock.fill").font(.system(size: 20, weight: .heavy)).foregroundStyle(Color.lkAccent)
                            .scaleEffect(t < 1.1 ? 0.6 + (t - 0.9) * 3 : 1.2 - min(0.2, (t - 1.1)))
                    }
                }
                .opacity(t < 1.25 ? 1 : max(0, 1 - (t - 1.25) / 0.35))
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            .onAppear { start = Date() }
        }
    }
}

// MARK: - Сминание при удалении

extension View {
    /// Файл «сминается» и улетает вниз-вправо, к корзине.
    func lkCrumple(_ on: Bool) -> some View {
        self
            .scaleEffect(x: on ? 0.08 : 1, y: on ? 0.05 : 1, anchor: .center)
            .rotationEffect(.degrees(on ? 38 : 0))
            .offset(x: on ? 150 : 0, y: on ? 320 : 0)
            .blur(radius: on ? 3 : 0)
            .opacity(on ? 0 : 1)
            .animation(lkReduce ? .easeOut(duration: 0.2) : .easeIn(duration: 0.45), value: on)
    }
}

// MARK: - Смена темы кругом

enum ThemeReveal {
    /// Снимок старой темы поверх окна; в нём расширяется «дыра» из точки касания, под ней — уже новая тема.
    @MainActor
    static func run(from point: CGPoint, change: () -> Void) {
        guard !lkReduce,
              let win = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
                .flatMap(\.windows).first(where: \.isKeyWindow),
              let snap = win.snapshotView(afterScreenUpdates: false) else { change(); return }
        snap.isUserInteractionEnabled = false
        win.addSubview(snap)
        change()
        let b = win.bounds
        let maxR = hypot(max(point.x, b.width - point.x), max(point.y, b.height - point.y)) + 20
        func path(_ r: CGFloat) -> CGPath {
            let p = UIBezierPath(rect: b)
            p.append(UIBezierPath(arcCenter: point, radius: r, startAngle: 0, endAngle: .pi * 2, clockwise: true))
            return p.cgPath
        }
        let mask = CAShapeLayer()
        mask.fillRule = .evenOdd
        mask.path = path(maxR)
        snap.layer.mask = mask
        CATransaction.begin()
        CATransaction.setCompletionBlock { snap.removeFromSuperview() }
        let anim = CABasicAnimation(keyPath: "path")
        anim.fromValue = path(1)
        anim.toValue = path(maxR)
        anim.duration = 0.65
        anim.timingFunction = CAMediaTimingFunction(controlPoints: 0.65, 0, 0.35, 1)
        mask.add(anim, forKey: "reveal")
        CATransaction.commit()
    }
}

// MARK: - Иконки вкладок

/// Своё движение у каждой вкладки при нажатии.
struct TabIconBump: ViewModifier {
    let tab: AppTab
    let trigger: Int
    private struct V { var rot: Double = 0; var scale: CGFloat = 1; var y: CGFloat = 0; var x: CGFloat = 1 }
    func body(content: Content) -> some View {
        if lkReduce { content } else {
            content.keyframeAnimator(initialValue: V(), trigger: trigger) { c, v in
                c.rotationEffect(.degrees(v.rot)).scaleEffect(x: v.scale * v.x, y: v.scale).offset(y: v.y)
            } keyframes: { _ in
                let spin: Double = tab == .favorites ? 216 : (tab == .settings ? 90 : 0)
                let jump: CGFloat = tab == .cases ? -7 : 0
                let squash: CGFloat = tab == .journal ? 1.35 : 1
                KeyframeTrack(\.rot) {
                    SpringKeyframe(spin, duration: 0.35, spring: .snappy)
                    SpringKeyframe(spin == 216 ? 216 : 0, duration: 0.3)
                    LinearKeyframe(0, duration: 0.01)
                }
                KeyframeTrack(\.y) {
                    SpringKeyframe(jump, duration: 0.16)
                    SpringKeyframe(0, duration: 0.35, spring: .bouncy)
                }
                KeyframeTrack(\.x) {
                    SpringKeyframe(squash, duration: 0.18)
                    SpringKeyframe(1, duration: 0.4, spring: .bouncy)
                }
                KeyframeTrack(\.scale) {
                    SpringKeyframe(0.85, duration: 0.1)
                    SpringKeyframe(1.12, duration: 0.2)
                    SpringKeyframe(1, duration: 0.3, spring: .bouncy)
                }
            }
        }
    }
}

#if DEBUG
/// Витрина для проверки анимаций кадрами (аргумент запуска -lokeyDelightLab). В релиз не попадает.
struct DelightLabView: View {
    @State private var wave = 0
    @State private var phase: UnlockView.Phase = .idle
    @State private var hot = false
    @State private var crumple = false
    @State private var key = ""
    @State private var secs = 12
    @State private var toggle = false
    @State private var msgs = ["Привет! Это секрет 🔐", "Встречаемся в 7"]
    @State private var react = 0
    @State private var page = 0
    @State private var fresh = UUID()
    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                TravelKey(index: page, count: 7)
                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                    ForEach(0..<2, id: \.self) { i in
                        RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Color.lkCard).frame(height: 80)
                            .overlay(Text(verbatim: "Кейс \(i + 1)").font(.lk(16, .bold)))
                            .overlay { LockWaveStamp(trigger: wave, delay: Double(i) * 0.08) }
                    }
                }
                HStack(spacing: 20) {
                    ZStack { RoundedRectangle(cornerRadius: 28).fill(Color.lkCard).frame(width: 110, height: 110); ScanDots().frame(width: 90, height: 90) }
                    ScanTile(phase: phase, icon: .health, reduceMotion: false).scaleEffect(0.85)
                    AutoLockPill(secondsLeft: secs, total: 900)
                }
                KeyGroupsMeter(key: key)
                HStack {
                    DoubleBottomHero().scaleEffect(0.7).frame(width: 160)
                    Toggle("t", isOn: $toggle).labelsHidden().toggleStyle(LKLockToggleStyle())
                    RoundedRectangle(cornerRadius: 15, style: .continuous).fill(Color.lkAccent.opacity(0.2)).frame(width: 52, height: 52)
                        .overlay { if hot { EncryptFlash() } }
                    RoundedRectangle(cornerRadius: 20).fill(Color.lkWarn).frame(width: 50, height: 40).lkCrumple(crumple)
                }
                VStack(alignment: .trailing, spacing: 8) {
                    ForEach(msgs, id: \.self) { m in
                        CipherReveal(text: m, fresh: true).id(fresh)
                            .font(.lk(15, .medium)).padding(12)
                            .background(Color.lkAccent.opacity(0.25), in: RoundedRectangle(cornerRadius: 18))
                            .transition(.lkDust)
                    }
                    Text("❤️").padding(6).background(Color.lkCard, in: Capsule()).modifier(ReactionPop(trigger: react))
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
                Image(systemName: "key.fill").font(.system(size: 34)).foregroundStyle(Color.lkAccent).modifier(LKSwing())
                Button("Кнопка") {}.buttonStyle(.lkPrimary)
            }
            .padding(20)
        }
        .lkScreen()
        .task {
            while !Task.isCancelled {
                key = ""; secs = 12; fresh = UUID()
                msgs = ["Привет! Это секрет 🔐", "Встречаемся в 7"]
                try? await Task.sleep(for: .seconds(0.8)); wave += 1; phase = .scanning
                for _ in 0..<8 { try? await Task.sleep(for: .milliseconds(180)); key += "ABCD" }
                page = (page + 1) % 7
                try? await Task.sleep(for: .seconds(0.8)); phase = .success; hot = true; crumple = true; toggle.toggle(); react += 1
                withAnimation(.easeInOut(duration: 0.9)) { msgs.removeFirst() }
                for _ in 0..<3 { try? await Task.sleep(for: .seconds(1)); secs -= 1 }
                phase = .idle; hot = false; crumple = false
            }
        }
    }
}
#endif
