import SwiftUI
import UIKit

// Вторая волна анимаций: Face ID-сканер, ячейки ключа, «двойное дно», финальные секунды
// автоблокировки, перетаскивание файла в кейс, ключ при «потянуть вниз», живые пустые экраны,
// шифрование сообщений, исчезновение в пыль, реакции, свечение кнопок, переключатель-замок,
// пружинный тост, ключ в онбординге. Всё уважает «Уменьшение движения».

private var reduceAll: Bool { UIAccessibility.isReduceMotionEnabled || LKA11y.reduceMotion }

// MARK: 1. Face ID: сетка точек-сканер

/// Сетка точек, по которой бежит волна, — пока идёт проверка по лицу.
struct ScanDots: View {
    var color: Color = .lkAccent
    var body: some View {
        if reduceAll { EmptyView() } else {
            TimelineView(.animation(minimumInterval: 1.0 / 30)) { ctx in
                let t = ctx.date.timeIntervalSinceReferenceDate
                Canvas { gc, size in
                    let n = 9
                    let step = size.width / CGFloat(n)
                    for r in 0..<n {
                        for c in 0..<n {
                            let x = (CGFloat(c) + 0.5) * step, y = (CGFloat(r) + 0.5) * step
                            let dx = x - size.width / 2, dy = y - size.height / 2
                            let d = sqrt(dx * dx + dy * dy) / (size.width / 2)
                            guard d <= 1 else { continue }
                            let wave = 0.5 + 0.5 * sin(Double(d) * 9 - t * 6)
                            let rad = 1.2 + 1.8 * CGFloat(wave)
                            gc.fill(Path(ellipseIn: CGRect(x: x - rad, y: y - rad, width: rad * 2, height: rad * 2)),
                                    with: .color(color.opacity(0.25 + 0.6 * wave)))
                        }
                    }
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }
}

/// Красная вспышка по краям экрана при ошибке.
struct ErrorVignette: View {
    let trigger: Int
    var body: some View {
        Rectangle().fill(.clear)
            .overlay {
                RoundedRectangle(cornerRadius: 44, style: .continuous)
                    .strokeBorder(Color.lkDanger, lineWidth: 18)
                    .blur(radius: 18)
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)
            .keyframeAnimator(initialValue: 0.0, trigger: trigger) { v, o in v.opacity(o) } keyframes: { _ in
                LinearKeyframe(0.0, duration: 0.01)
                LinearKeyframe(0.9, duration: 0.12)
                CubicKeyframe(0.0, duration: 0.6)
            }
            .accessibilityHidden(true)
    }
}

// MARK: 2. Ячейки ключа

/// 8 ячеек по 4 символа: заполненная группа «защёлкивается», полный ключ — волна подсветки.
struct KeyGroupsMeter: View {
    let key: String
    private var filled: Int { min(8, key.filter { $0 != "-" }.count / 4) }
    @State private var wave = 0
    var body: some View {
        HStack(spacing: 5) {
            ForEach(0..<8, id: \.self) { i in
                Capsule()
                    .fill(i < filled ? Color.lkAccent : Color.lkInk.opacity(0.1))
                    .frame(height: 6)
                    .scaleEffect(y: i < filled ? 1 : 0.7)
                    .animation(.spring(response: 0.3, dampingFraction: 0.45), value: filled)
                    .keyframeAnimator(initialValue: 1.0, trigger: wave) { v, s in v.scaleEffect(s) } keyframes: { _ in
                        LinearKeyframe(1.0, duration: Double(i) * 0.05)
                        SpringKeyframe(1.6, duration: 0.12)
                        SpringKeyframe(1.0, duration: 0.25)
                    }
            }
        }
        .onChange(of: filled) { old, new in
            guard new > old else { return }
            Haptics.rigid()
            if new == 8 && !reduceAll { wave += 1; Haptics.success() }
        }
        .accessibilityElement()
        .accessibilityLabel(trf("Введено групп ключа: %lld из 8", filled))
    }
}

// MARK: 3. «Двойное дно»

/// Иллюстрация режима «под принуждением»: створки сейфа расходятся, за ними второе хранилище.
struct DoubleBottomHero: View {
    @State private var open = false
    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 22, style: .continuous).fill(Color.lkDanger.opacity(0.14))
                .frame(width: 150, height: 110)
                .overlay(Image(systemName: "eye.slash.fill").font(.system(size: 30, weight: .bold)).foregroundStyle(Color.lkDanger))
            HStack(spacing: open ? 120 : 0) {
                door(.leading)
                door(.trailing)
            }
        }
        .frame(height: 130)
        .onAppear {
            guard !reduceAll else { open = true; return }
            withAnimation(.spring(response: 0.9, dampingFraction: 0.7).delay(0.4)) { open = true }
        }
        .accessibilityHidden(true)
    }
    private func door(_ edge: HorizontalEdge) -> some View {
        RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color.lkCard2)
            .frame(width: 78, height: 116)
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Color.lkBorder, lineWidth: 1))
            .overlay(Circle().stroke(Color.lkMuted, lineWidth: 3).frame(width: 22, height: 22)
                .offset(x: edge == .leading ? 24 : -24))
            .rotation3DEffect(.degrees(open ? (edge == .leading ? 55 : -55) : 0),
                              axis: (x: 0, y: 1, z: 0), anchor: edge == .leading ? .leading : .trailing, perspective: 0.6)
    }
}

// MARK: 4. Последние секунды автоблокировки

/// Пульс и красный цвет в последние 10 секунд.
struct FinalSecondsPulse: ViewModifier {
    let secondsLeft: Int?
    func body(content: Content) -> some View {
        let last = (secondsLeft ?? 99) <= 10 && (secondsLeft ?? 0) > 0
        content
            .keyframeAnimator(initialValue: 1.0, trigger: last ? secondsLeft ?? 0 : -1) { v, s in v.scaleEffect(s) } keyframes: { _ in
                SpringKeyframe(last && !reduceAll ? 1.18 : 1, duration: 0.12)
                SpringKeyframe(1, duration: 0.3, spring: .bouncy)
            }
    }
}

// MARK: 6. Ключ при «потянуть вниз»

/// Ключ поворачивается вслед за пальцем; на отпускание за порогом — щелчок и обновление.
struct PullKeyHeader: View {
    let refreshing: Bool
    /// Имя coordinateSpace у ScrollView и положение шапки в покое (верхний отступ контента).
    var space: String = "lkPullScroll"
    var restY: CGFloat = 8
    let onTrigger: () -> Void
    @State private var pull: CGFloat = 0
    @State private var armed = false
    private let threshold: CGFloat = 80

    var body: some View {
        GeometryReader { g in
            let y = g.frame(in: .named(space)).minY
            Color.clear
                .onChange(of: y) { _, new in
                    pull = max(0, new - restY)
                    if pull > threshold && !armed { armed = true; Haptics.rigid() }
                    if pull < 6 && armed { armed = false; if !refreshing { onTrigger() } }
                }
        }
        .frame(height: 0)
        .overlay(alignment: .top) {
            TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !refreshing)) { ctx in
                let spin = refreshing && !reduceAll ? ctx.date.timeIntervalSinceReferenceDate * 360 : 0
                Image(systemName: armed || refreshing ? "key.fill" : "key")
                    .font(.system(size: 22, weight: .bold))
                    .foregroundStyle(Color.lkAccent)
                    .rotationEffect(.degrees(Double(min(pull, threshold)) / Double(threshold) * 180 - 90 + spin))
                    .frame(width: 44, height: 44)
                    .background(Color.lkCard, in: Circle())
                    .overlay(Circle().stroke(Color.lkAccent.opacity(armed ? 0.8 : 0.25), lineWidth: 2))
                    .scaleEffect(armed ? 1.1 : 1)
                    .animation(.spring(response: 0.3, dampingFraction: 0.5), value: armed)
            }
            .offset(y: refreshing ? 6 : -pull * 0.55)
            .opacity(refreshing ? 1 : Double(min(1, pull / 40)))
        }
        .accessibilityHidden(true)
    }
}

// MARK: 7. Живые пустые экраны

/// Медленное покачивание, как у ключа на брелоке.
struct LKSwing: ViewModifier {
    @State private var on = false
    func body(content: Content) -> some View {
        content
            .rotationEffect(.degrees(reduceAll ? 0 : (on ? 9 : -9)), anchor: .top)
            .onAppear {
                guard !reduceAll else { return }
                withAnimation(.easeInOut(duration: 1.6).repeatForever(autoreverses: true)) { on = true }
            }
    }
}

// MARK: 8. Шифрование сообщения

/// Свежее сообщение на мгновение показывается шифром и «расшифровывается».
struct CipherReveal: View {
    let text: String
    let fresh: Bool
    @State private var start: Date?
    private static let glyphs = Array("0123456789ABCDEF#%&@*")
    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: done)) { ctx in
            Text(verbatim: render(ctx.date))
        }
        .onAppear { if fresh && !reduceAll { start = Date() } }
        .accessibilityLabel(text)
    }
    private var done: Bool { start.map { Date().timeIntervalSince($0) > 0.7 } ?? true }
    private func render(_ now: Date) -> String {
        guard let start else { return text }
        let t = now.timeIntervalSince(start)
        guard t < 0.7 else { return text }
        let revealed = Int(Double(text.count) * max(0, (t - 0.15) / 0.55))
        return String(text.enumerated().map { i, ch in
            i < revealed || ch == " " || ch == "\n" ? ch : (Self.glyphs.randomElement() ?? ch)
        })
    }
}

// MARK: 9. Исчезновение в пыль

/// Маска «пыли»: чем больше прогресс, тем больше дыр и меньше вещества.
private struct DustMask: View {
    let progress: CGFloat
    var body: some View {
        Canvas { gc, size in
            gc.fill(Path(CGRect(origin: .zero, size: size)), with: .color(.white))
            guard progress > 0 else { return }
            gc.blendMode = .destinationOut
            let cell: CGFloat = 7
            var i = 0.0
            var y: CGFloat = 0
            while y < size.height {
                var x: CGFloat = 0
                while x < size.width {
                    i += 1
                    let seed = CGFloat(abs((sin(i * 12.9898) * 43758.5453).truncatingRemainder(dividingBy: 1)))
                    let local = min(1, max(0, progress * 1.5 - seed * 0.5 + (x / size.width) * 0.3))
                    if local > 0 {
                        let r = cell * local
                        gc.fill(Path(ellipseIn: CGRect(x: x + (cell - r) / 2, y: y + (cell - r) / 2, width: r * 1.2, height: r * 1.2)), with: .color(.black))
                    }
                    x += cell
                }
                y += cell
            }
        }
    }
}

private struct DustModifier: ViewModifier {
    let progress: CGFloat
    func body(content: Content) -> some View {
        content
            .mask(DustMask(progress: progress))
            .offset(x: progress * 30, y: -progress * 18)
            .blur(radius: progress * 2)
            .opacity(1 - Double(progress) * 0.6)
    }
}

extension AnyTransition {
    /// Сообщение рассыпается в пыль и сдувается вправо-вверх.
    static var lkDust: AnyTransition {
        reduceAll ? .opacity : .modifier(active: DustModifier(progress: 1), identity: DustModifier(progress: 0))
    }
}

// MARK: 10. Реакция-пузырь

/// Реакция выскакивает с перелётом и кольцом-всплеском.
struct ReactionPop: ViewModifier {
    let trigger: Int
    private struct V { var scale: CGFloat = 1; var ring: CGFloat = 0; var ringOpacity: Double = 0 }
    func body(content: Content) -> some View {
        if reduceAll { content } else {
            content.keyframeAnimator(initialValue: V(), trigger: trigger) { c, v in
                c.scaleEffect(v.scale)
                    .background(Circle().stroke(Color.lkAccent, lineWidth: 2).scaleEffect(v.ring).opacity(v.ringOpacity))
            } keyframes: { _ in
                KeyframeTrack(\.scale) {
                    SpringKeyframe(1.7, duration: 0.15)
                    SpringKeyframe(0.9, duration: 0.12)
                    SpringKeyframe(1, duration: 0.25, spring: .bouncy)
                }
                KeyframeTrack(\.ring) {
                    LinearKeyframe(0.5, duration: 0.05)
                    CubicKeyframe(2.4, duration: 0.45)
                }
                KeyframeTrack(\.ringOpacity) {
                    LinearKeyframe(0.9, duration: 0.05)
                    CubicKeyframe(0, duration: 0.45)
                }
            }
        }
    }
}

// MARK: 11. Свечение от касания

/// Мягкое свечение при нажатии на основных кнопках (без своего жеста, чтобы не мешать прокрутке).
struct TouchGlow: ViewModifier {
    let pressed: Bool
    var color: Color = .white
    func body(content: Content) -> some View {
        content
            .overlay {
                RadialGradient(colors: [color.opacity(pressed ? 0.42 : 0), .clear], center: .center, startRadius: 0, endRadius: 120)
                    .clipShape(Capsule())
                    .scaleEffect(pressed ? 1 : 0.6)
                    .animation(.easeOut(duration: pressed ? 0.08 : 0.45), value: pressed)
                    .allowsHitTesting(false)
            }
    }
}

// MARK: 12. Переключатель-замок

/// Переключатель: в кружке замок, при включении он защёлкивается.
struct LKLockToggleStyle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        let on = configuration.isOn
        return Button { configuration.isOn.toggle() } label: {
            ZStack(alignment: on ? .trailing : .leading) {
                Capsule().fill(on ? Color.lkAccent : Color.lkInk.opacity(0.16)).frame(width: 52, height: 32)
                Circle().fill(.white).frame(width: 28, height: 28)
                    .shadow(color: .black.opacity(0.18), radius: 2, y: 1)
                    .overlay(
                        Image(systemName: on ? "lock.fill" : "lock.open.fill")
                            .font(.system(size: 12, weight: .heavy))
                            .foregroundStyle(on ? Color.lkAccent : Color.lkMuted)
                            .contentTransition(.symbolEffect(.replace))
                    )
                    .padding(2)
            }
            .animation(.spring(response: 0.32, dampingFraction: 0.68), value: on)
        }
        .buttonStyle(.plain)
        .frame(minWidth: 52, minHeight: 44)
        .accessibilityRepresentation { Toggle(isOn: configuration.$isOn) { configuration.label } }
    }
}

// MARK: 14. Ключ в онбординге

/// Ключ едет по дорожке вверху экрана вместе со страницами и на последней входит в скважину.
struct TravelKey: View {
    let index: Int
    let count: Int
    var body: some View {
        GeometryReader { g in
            let w = g.size.width - 44
            let p = CGFloat(index) / CGFloat(max(count - 1, 1))
            let last = index >= count - 1
            ZStack(alignment: .leading) {
                Capsule().fill(Color.lkInk.opacity(0.08)).frame(height: 3).padding(.horizontal, 22)
                Capsule().fill(Color.lkAccent.opacity(0.6)).frame(width: max(0, w * p), height: 3).padding(.leading, 22)
                Image(systemName: "lock.fill").font(.system(size: 16, weight: .bold))
                    .foregroundStyle(last ? Color.lkAccent : Color.lkMuted)
                    .frame(width: 22).offset(x: g.size.width - 22)
                    .symbolEffect(.bounce, value: last)
                Image(systemName: "key.fill").font(.system(size: 18, weight: .bold))
                    .foregroundStyle(Color.lkAccent)
                    .rotationEffect(.degrees(last ? 90 : -45 + Double(index) * 6))
                    .frame(width: 22)
                    .offset(x: last ? g.size.width - 44 : 22 + w * p - 11)
            }
            .frame(height: 24)
            .animation(reduceAll ? nil : .spring(response: 0.6, dampingFraction: 0.65), value: index)
        }
        .frame(height: 24)
        .accessibilityHidden(true)
    }
}

// MARK: - Заставка при запуске

/// Логотип рисуется, «вдыхает», затем его «o» раскрывается порталом, сквозь который виден экран приложения.
/// Держится, пока приложение не готово (`ready`), но не меньше ~1,5 с.
struct LaunchSplash: View {
    let ready: Bool
    let onFinish: () -> Void
    @State private var started = Date()
    @State private var hole: CGFloat = 0
    @State private var logoScale: CGFloat = 1
    @State private var logoOpacity: Double = 1
    @State private var wordmark = false
    @State private var revealing = false
    private let logoWidth: CGFloat = 130

    var body: some View {
        GeometryReader { g in
            // центр «o» в знаке: (198/244, 92/137) от рамки логотипа
            let h = logoWidth * 137 / 244
            let center = CGPoint(x: g.size.width / 2 + (198.0 / 244 - 0.5) * logoWidth,
                                 y: g.size.height / 2 + (92.0 / 137 - 0.5) * h)
            let far = hypot(max(center.x, g.size.width - center.x), max(center.y, g.size.height - center.y)) + 30
            ZStack {
                GlowBackground()
                    .mask(HoleShape(center: center, radius: hole * far).fill(style: FillStyle(eoFill: true)))
                VStack(spacing: 18) {
                    AnimatedBrandMark().frame(width: logoWidth)
                    BrandWordmark(size: 22).opacity(wordmark ? 1 : 0).offset(y: wordmark ? 0 : 8)
                }
                .scaleEffect(logoScale, anchor: UnitPoint(x: 198.0 / 244, y: 0.35))
                .opacity(logoOpacity)
            }
            .ignoresSafeArea()
        }
        .ignoresSafeArea()
        .allowsHitTesting(!revealing)
        .onAppear {
            started = Date()
            withAnimation(.easeOut(duration: 0.5).delay(0.9)) { wordmark = true }
            if ready { scheduleReveal() }
        }
        .onChange(of: ready) { _, r in if r { scheduleReveal() } }
        .accessibilityHidden(true)
    }

    private func scheduleReveal() {
        guard !revealing else { return }
        let wait = max(0, 1.55 - Date().timeIntervalSince(started))
        DispatchQueue.main.asyncAfter(deadline: .now() + wait) { reveal() }
    }

    private func reveal() {
        guard !revealing else { return }
        revealing = true
        if reduceAll {
            withAnimation(.easeOut(duration: 0.3)) { logoOpacity = 0; hole = 1.2 }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.32) { onFinish() }
            return
        }
        // «вдох» — и портал из «o»
        withAnimation(.easeInOut(duration: 0.16)) { logoScale = 0.9 }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
            Haptics.soft()
            withAnimation(.timingCurve(0.7, 0, 0.3, 1, duration: 0.7)) { hole = 1; logoScale = 9 }
            withAnimation(.easeIn(duration: 0.35).delay(0.1)) { logoOpacity = 0 }
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.9) { onFinish() }
    }
}

/// Прямоугольник с круглой «дырой» (заливка even-odd).
private struct HoleShape: Shape {
    let center: CGPoint
    var radius: CGFloat
    var animatableData: CGFloat { get { radius } set { radius = newValue } }
    func path(in r: CGRect) -> Path {
        var p = Path(r.insetBy(dx: -40, dy: -40))
        p.addEllipse(in: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2))
        return p
    }
}
