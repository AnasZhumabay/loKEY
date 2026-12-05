import SwiftUI
import UIKit

// «Итоги года в loKEY»: полноэкранные сторис в «поп»-стиле.
// Плоские сочные цвета, огромный жирный шрифт, слова влетают по одному,
// геометрические фигуры выпрыгивают и пульсируют в ритм.
// Своё: палитра loKEY, «расшифровка» цифр, замки и ключи, переходы-маски
// (замочная скважина, круг от касания, жалюзи сейфа, диагональный срез).

// MARK: - Слайды и палитры

enum RecapSlide: Hashable {
    case intro, files, photos, topCase, unlocks, calm, chat, score, summary
}

/// Плоская палитра слайда: фон, цвет текста (с контрастом к фону) и два цвета фигур.
struct RecapPalette {
    let base: Color
    let ink: Color
    let a: Color
    let b: Color

    private static let dark = Color(hex: 0x0E1115)
    static func of(_ s: RecapSlide, score: Double) -> RecapPalette {
        switch s {
        case .intro:   return .init(base: Color(hex: 0x3EC6BE), ink: dark, a: Color(hex: 0xFFE14D), b: Color(hex: 0x5B3DF0))
        case .files:   return .init(base: Color(hex: 0x5B3DF0), ink: .white, a: Color(hex: 0xFF9AD5), b: Color(hex: 0x3EC6BE))
        case .photos:  return .init(base: Color(hex: 0xFFE14D), ink: dark, a: Color(hex: 0xFF4F8B), b: Color(hex: 0x5B3DF0))
        case .topCase: return .init(base: Color(hex: 0xFF7A2F), ink: dark, a: Color(hex: 0x2B1A6E), b: Color(hex: 0xFFE9D2))
        case .unlocks: return .init(base: Color(hex: 0x1F4FE0), ink: .white, a: Color(hex: 0xFFD23F), b: Color(hex: 0xFF9AD5))
        case .calm:    return .init(base: Color(hex: 0xF4EEDF), ink: dark, a: Color(hex: 0x2BB673), b: Color(hex: 0x3EC6BE))
        case .chat:    return .init(base: Color(hex: 0xE8407F), ink: .white, a: Color(hex: 0x1C1340), b: Color(hex: 0xFFE14D))
        case .score:
            let c = score >= 0.8 ? Color(hex: 0x3EC6BE) : (score >= 0.5 ? Color(hex: 0xFFB44D) : Color(hex: 0xFF6B5E))
            return .init(base: dark, ink: .white, a: c, b: Color(hex: 0x5B3DF0))
        case .summary: return .init(base: Color(hex: 0x5B3DF0), ink: .white, a: Color(hex: 0x3EC6BE), b: Color(hex: 0xFFE14D))
        }
    }
}

/// Переходы между слайдами — по кругу, чтобы не повторяться подряд.
private enum RecapTransition: CaseIterable { case keyhole, pixels, circle, blinds, diagonal }

/// Ритм «бита»: короткий толчок каждые полсекунды (120 ударов в минуту).
private func beat(_ now: Date) -> CGFloat { RecapBeat.pulse(now) }

// MARK: - Экран

struct RecapView: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var systemReduce

    @State private var stats: RecapStats?
    @State private var index = 0
    @State private var from: Int?
    @State private var reveal: CGFloat = 1
    @State private var style: RecapTransition = .keyhole
    @State private var origin: CGPoint = .zero
    @State private var progress: Double = 0
    @State private var paused = false
    @State private var dragY: CGFloat = 0
    @State private var transitionCount = 0
    @State private var photos: [UIImage] = []
    @State private var audio = RecapAudio()
    @State private var motion = RecapMotion()
    @State private var lastBeat = -1
    @AppStorage("recap.sound") private var soundOn = true

    private let slideDuration: Double = 6.5
    private let tick = Timer.publish(every: 1.0 / 30, on: .main, in: .common).autoconnect()
    private var reduce: Bool { systemReduce || LKA11y.reduceMotion }

    private var slides: [RecapSlide] {
        guard let s = stats else { return [] }
        var list: [RecapSlide] = [.intro, .files]
        if photos.count >= 2 { list.append(.photos) }
        if s.topCaseName != nil { list.append(.topCase) }
        if s.unlocks > 0 { list.append(.unlocks) }
        list.append(.calm)
        if s.contacts > 0 { list.append(.chat) }
        list += [.score, .summary]
        return list
    }

    private var palette: RecapPalette {
        guard let stats, slides.indices.contains(index) else { return .of(.intro, score: 0) }
        return .of(slides[index], score: stats.score)
    }

    var body: some View {
        GeometryReader { g in
            ZStack {
                Color.black.ignoresSafeArea()
                if let stats, !slides.isEmpty {
                    if let from, from < slides.count {
                        // уходящий слайд — в готовом виде, без повторных анимаций
                        RecapScene(slide: slides[from], stats: stats, photos: photos, active: false, reduce: true)
                            .id("from-\(from)")
                    }
                    RecapScene(slide: slides[index], stats: stats, photos: photos, active: true, reduce: reduce,
                               squeezed: paused, tilt: reduce ? .zero : motion.tilt,
                               onReplay: { go(to: 0, origin: CGPoint(x: g.size.width / 2, y: g.size.height / 2)) },
                               onClose: { dismiss() })
                        .id("slide-\(index)")
                        .scaleEffect(reduce ? 1 : 1.06 - 0.06 * reveal)
                        .mask {
                            RecapMask(style: style, progress: reveal, origin: origin, reduce: reduce)
                                .ignoresSafeArea()
                        }
                        .opacity(reduce && from != nil ? Double(reveal) : 1)
                    chrome
                } else {
                    ProgressView().tint(.white)
                }
            }
            .contentShape(Rectangle())
            .gesture(tapGesture(size: g.size))
            .simultaneousGesture(holdGesture)
            .simultaneousGesture(dragGesture)
            .offset(y: max(0, dragY))
            .scaleEffect(1 - min(0.08, max(0, dragY) / 2000))
        }
        .ignoresSafeArea(.container, edges: .bottom)
        .environment(\.colorScheme, .dark)
        .statusBarHidden()
        .task {
            stats = await RecapBuilder.build(store: store)
            photos = await RecapPhotos.load(store: store)
        }
        .onAppear {
            RecapBeat.origin = Date()
            if soundOn { audio.start() }
            if !reduce { motion.start() }
        }
        .onDisappear { audio.stop(); motion.stop() }
        .onReceive(tick) { _ in advanceClock() }
        .accessibilityElement(children: .contain)
        .accessibilityAdjustableAction { dir in
            let mid = CGPoint(x: UIScreen.main.bounds.midX, y: UIScreen.main.bounds.midY)
            switch dir {
            case .increment: next(origin: mid)
            case .decrement: prev(origin: mid)
            @unknown default: break
            }
        }
    }

    // MARK: Шапка: полоски прогресса и «закрыть» — цветом текста текущего слайда

    private var chrome: some View {
        let ink = palette.ink
        return VStack(spacing: 10) {
            HStack(spacing: 4) {
                ForEach(slides.indices, id: \.self) { i in
                    GeometryReader { bar in
                        Capsule().fill(ink.opacity(0.25))
                            .overlay(alignment: .leading) {
                                Capsule().fill(ink).frame(width: bar.size.width * fill(for: i))
                            }
                    }
                    .frame(height: 3)
                }
            }
            HStack {
                HStack(spacing: 6) {
                    BrandMark(stem: ink, ring: ink.opacity(0.8)).frame(width: 22)
                    Text(verbatim: "loKEY · \(stats?.year ?? 2026)").font(.lk(13, .heavy)).foregroundStyle(ink)
                }
                .accessibilityHidden(true)
                Spacer()
                Button {
                    soundOn.toggle()
                    if soundOn { audio.start() } else { audio.stop() }
                } label: {
                    Image(systemName: soundOn ? "speaker.wave.2.fill" : "speaker.slash.fill").font(.system(size: 15, weight: .bold))
                        .foregroundStyle(ink).contentTransition(.symbolEffect(.replace))
                        .frame(width: 44, height: 44).background(ink.opacity(0.14), in: Circle())
                }
                .accessibilityLabel(soundOn ? "Выключить звук" : "Включить звук")
                Button { dismiss() } label: {
                    Image(systemName: "xmark").font(.system(size: 15, weight: .bold)).foregroundStyle(ink)
                        .frame(width: 44, height: 44).background(ink.opacity(0.14), in: Circle())
                }
                .accessibilityLabel("Закрыть итоги")
            }
            Spacer()
        }
        .padding(.horizontal, 14).padding(.top, 6)
        .animation(.easeInOut(duration: 0.4), value: index)
    }

    private func fill(for i: Int) -> CGFloat {
        if i < index { return 1 }
        if i > index { return 0 }
        return slides[i] == .summary ? 1 : CGFloat(progress)
    }

    // MARK: Управление

    private func advanceClock() {
        // лёгкая вибрация в такт (каждая доля), только пока идёт звук
        let b = RecapBeat.index(Date())
        if b != lastBeat {
            lastBeat = b
            if soundOn && audio.isPlaying && !paused && LKA11y.haptics {
                UIImpactFeedbackGenerator(style: b % 4 == 0 ? .medium : .light).impactOccurred(intensity: b % 4 == 0 ? 0.8 : 0.45)
            }
        }
        guard stats != nil, !paused, from == nil, index < slides.count, slides[index] != .summary else { return }
        if UIAccessibility.isVoiceOverRunning { return }
        progress += (1.0 / 30) / slideDuration
        if progress >= 1 {
            let s = UIScreen.main.bounds
            next(origin: CGPoint(x: s.width * 0.8, y: s.height * 0.55))
        }
    }

    private func next(origin p: CGPoint) {
        if index + 1 < slides.count { go(to: index + 1, origin: p) } else { dismiss() }
    }
    private func prev(origin p: CGPoint) {
        if index > 0 { go(to: index - 1, origin: p) } else { progress = 0 }
    }

    private func go(to i: Int, origin p: CGPoint) {
        guard i != index, from == nil else { return }
        Haptics.soft()
        origin = p
        style = RecapTransition.allCases[transitionCount % RecapTransition.allCases.count]
        transitionCount += 1
        from = index
        index = i
        progress = 0
        reveal = 0
        withAnimation(reduce ? .easeInOut(duration: 0.3) : .timingCurve(0.76, 0, 0.24, 1, duration: 0.7)) {
            reveal = 1
        } completion: {
            from = nil
        }
    }

    private func tapGesture(size: CGSize) -> some Gesture {
        SpatialTapGesture().onEnded { v in
            guard slides.indices.contains(index), slides[index] != .summary || v.location.y < size.height * 0.5 else { return }
            if v.location.x < size.width * 0.3 { prev(origin: v.location) } else { next(origin: v.location) }
        }
    }
    private var holdGesture: some Gesture {
        LongPressGesture(minimumDuration: 0.25, maximumDistance: 20)
            .onChanged { _ in paused = true }
            .onEnded { _ in paused = false }
    }
    private var dragGesture: some Gesture {
        DragGesture(minimumDistance: 24)
            .onChanged { v in if v.translation.height > 0 { paused = true; dragY = v.translation.height } }
            .onEnded { v in
                paused = false
                if v.translation.height > 140 { dismiss() } else { withAnimation(LKMotion.spring) { dragY = 0 } }
            }
    }
}

// MARK: - Маски переходов

private struct RecapMask: View {
    let style: RecapTransition
    var progress: CGFloat
    let origin: CGPoint
    let reduce: Bool
    var body: some View {
        if reduce { Rectangle() } else {
            switch style {
            case .keyhole: KeyholeShape(progress: progress).fill(Color.white)
            case .pixels: PixelRevealShape(progress: progress).fill(Color.white)
            case .circle: CircleRevealShape(progress: progress, origin: origin).fill(Color.white)
            case .blinds: BlindsShape(progress: progress).fill(Color.white)
            case .diagonal: DiagonalShape(progress: progress).fill(Color.white)
            }
        }
    }
}

/// Замочная скважина из центра: круг + трапеция, растут до размеров экрана.
private struct KeyholeShape: Shape {
    var progress: CGFloat
    var animatableData: CGFloat { get { progress } set { progress = newValue } }
    func path(in r: CGRect) -> Path {
        if progress >= 0.999 { return Path(r.insetBy(dx: -50, dy: -50)) }
        let scale = progress * progress * (max(r.width, r.height) / 40) * 1.6
        let c = CGPoint(x: r.midX, y: r.midY - 20 * scale)
        var p = Path()
        let rad = 16 * scale
        p.addEllipse(in: CGRect(x: c.x - rad, y: c.y - rad, width: rad * 2, height: rad * 2))
        p.move(to: CGPoint(x: c.x - 7 * scale, y: c.y + 8 * scale))
        p.addLine(to: CGPoint(x: c.x + 7 * scale, y: c.y + 8 * scale))
        p.addLine(to: CGPoint(x: c.x + 13 * scale, y: c.y + 44 * scale))
        p.addLine(to: CGPoint(x: c.x - 13 * scale, y: c.y + 44 * scale))
        p.closeSubpath()
        return p
    }
}

/// Круг из точки касания.
private struct CircleRevealShape: Shape {
    var progress: CGFloat
    let origin: CGPoint
    var animatableData: CGFloat { get { progress } set { progress = newValue } }
    func path(in r: CGRect) -> Path {
        let o = CGPoint(x: min(max(origin.x, r.minX), r.maxX), y: min(max(origin.y, r.minY), r.maxY))
        let far = [CGPoint(x: r.minX, y: r.minY), CGPoint(x: r.maxX, y: r.minY), CGPoint(x: r.minX, y: r.maxY), CGPoint(x: r.maxX, y: r.maxY)]
            .map { hypot($0.x - o.x, $0.y - o.y) }.max() ?? 1000
        let rad = far * progress
        return Path(ellipseIn: CGRect(x: o.x - rad, y: o.y - rad, width: rad * 2, height: rad * 2))
    }
}

/// «Жалюзи сейфа»: горизонтальные полосы раскрываются волной сверху вниз.
private struct BlindsShape: Shape {
    var progress: CGFloat
    var animatableData: CGFloat { get { progress } set { progress = newValue } }
    func path(in r: CGRect) -> Path {
        let n = 9
        let h = r.height / CGFloat(n)
        var p = Path()
        for i in 0..<n {
            let local = min(1, max(0, progress * 1.6 - CGFloat(i) * 0.6 / CGFloat(n)))
            let bh = h * local
            p.addRect(CGRect(x: r.minX, y: r.minY + CGFloat(i) * h + (h - bh) / 2, width: r.width, height: bh + 0.5))
        }
        return p
    }
}

/// Диагональный срез: новый слайд наезжает из правого нижнего угла.
private struct DiagonalShape: Shape {
    var progress: CGFloat
    var animatableData: CGFloat { get { progress } set { progress = newValue } }
    func path(in r: CGRect) -> Path {
        if progress >= 0.999 { return Path(r.insetBy(dx: -50, dy: -50)) }
        let start = r.width + 20, end = -r.height - 20
        let d = start + (end - start) * progress
        var p = Path()
        p.move(to: CGPoint(x: r.minX + d, y: r.maxY + 10))
        p.addLine(to: CGPoint(x: r.minX + d + r.height, y: r.minY - 10))
        p.addLine(to: CGPoint(x: r.maxX + r.height, y: r.minY - 10))
        p.addLine(to: CGPoint(x: r.maxX + r.height, y: r.maxY + 10))
        p.closeSubpath()
        return p
    }
}

// MARK: - Сцена одного слайда

private struct RecapScene: View {
    let slide: RecapSlide
    let stats: RecapStats
    var photos: [UIImage] = []
    let active: Bool
    let reduce: Bool
    var squeezed = false
    var tilt: CGSize = .zero
    var onReplay: () -> Void = {}
    var onClose: () -> Void = {}

    var body: some View {
        let pal = RecapPalette.of(slide, score: stats.score)
        ZStack {
            PopBackground(slide: slide, palette: pal, active: active, reduce: reduce, squeezed: squeezed, tilt: tilt)
            content(pal)
                .padding(.horizontal, 24)
                .padding(.top, 74)
                .padding(.bottom, 24)
        }
        .foregroundStyle(pal.ink)
    }

    @ViewBuilder private func content(_ pal: RecapPalette) -> some View {
        switch slide {
        case .intro:
            VStack(alignment: .leading, spacing: 14) {
                Spacer()
                Sticker(text: "Итоги года", pal: pal, active: active, reduce: reduce, tilt: -4)
                CipherText(text: "\(stats.year)", active: active, reduce: reduce, delay: 0.4)
                    .font(.lk(130, .heavy)).tracking(-7).lineLimit(1).minimumScaleFactor(0.6)
                    .modifier(BeatPulse(active: active, reduce: reduce, amount: 0.035))
                KineticText(text: "Твой год под замком", size: 40, active: active, reduce: reduce, delay: 0.9)
                KineticText(text: "Посмотрим, что ты сберёг", size: 18, weight: .semibold, active: active, reduce: reduce, delay: 1.5)
                    .opacity(0.8)
                Spacer()
                Text("Нажми, чтобы продолжить").font(.lk(13, .bold)).opacity(0.65)
                    .modifier(PopIn(active: active, delay: 2.2, reduce: reduce))
            }
            .frame(maxWidth: .infinity, alignment: .leading)

        case .files:
            VStack(alignment: .leading, spacing: 12) {
                Sticker(text: "Файлы", pal: pal, active: active, reduce: reduce, tilt: 3)
                FileLockGrid(pal: pal, active: active, reduce: reduce).frame(height: 170)
                Spacer(minLength: 0)
                CountUpText(value: stats.filesHeadline, active: active, reduce: reduce, delay: 0.9)
                    .font(.lk(160, .heavy)).tracking(-8).lineLimit(1).minimumScaleFactor(0.5)
                    .modifier(BeatPulse(active: active, reduce: reduce))
                KineticText(text: plural(stats.filesHeadline, "файл зашифрован", "файла зашифровано", "файлов зашифровано"),
                            size: 36, active: active, reduce: reduce, delay: 1.3)
                KineticText(text: trf("%@ шифртекста. Ключи — только у тебя.", LKFormat.bytes(stats.totalBytes)),
                            size: 17, weight: .semibold, active: active, reduce: reduce, delay: 1.8)
                    .opacity(0.85)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

        case .photos:
            VStack(alignment: .leading, spacing: 14) {
                Sticker(text: "Фото года", pal: pal, active: active, reduce: reduce, tilt: -3)
                Spacer(minLength: 0)
                PhotoMarquee(photos: photos, accent: pal.a, active: active, reduce: reduce)
                    .frame(height: 330).padding(.horizontal, -24)
                Spacer(minLength: 0)
                KineticText(text: "Самые тёплые кадры — под замком", size: 40, active: active, reduce: reduce, delay: 0.8)
                KineticText(text: "Их видишь только ты. Даже мы — нет.", size: 17, weight: .semibold, active: active, reduce: reduce, delay: 1.4)
                    .opacity(0.8)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

        case .topCase:
            VStack(alignment: .leading, spacing: 14) {
                Sticker(text: "Любимый кейс", pal: pal, active: active, reduce: reduce, tilt: -3)
                Spacer(minLength: 0)
                HStack { Spacer(); LockingTile(pal: pal, active: active, reduce: reduce); Spacer() }
                Spacer(minLength: 0)
                KineticText(text: stats.topCaseName ?? "", size: 52, active: active, reduce: reduce, delay: 0.9)
                KineticText(text: stats.topCaseUnlocks > 0
                            ? trf("Открывали %lld раз — чаще всех остальных", stats.topCaseUnlocks)
                            : tr("Самый наполненный кейс года"),
                            size: 18, weight: .semibold, active: active, reduce: reduce, delay: 1.4)
                    .opacity(0.85)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

        case .unlocks:
            VStack(alignment: .leading, spacing: 12) {
                Sticker(text: "Открытия", pal: pal, active: active, reduce: reduce, tilt: 2)
                CountUpText(value: stats.unlocks, active: active, reduce: reduce, delay: 0.3)
                    .font(.lk(160, .heavy)).tracking(-8).lineLimit(1).minimumScaleFactor(0.5)
                    .modifier(BeatPulse(active: active, reduce: reduce))
                KineticText(text: plural(stats.unlocks, "раз ты открыл кейс", "раза ты открывал кейсы", "раз ты открывал кейсы"),
                            size: 32, active: active, reduce: reduce, delay: 0.8)
                KineticText(text: stats.busiestMonth.map { trf("Самый активный месяц — %@", monthName($0)) } ?? tr("Спокойный год без суеты"),
                            size: 17, weight: .semibold, active: active, reduce: reduce, delay: 1.3)
                    .opacity(0.85)
                Spacer(minLength: 10)
                MonthBars(highlight: stats.busiestMonth, pal: pal, active: active, reduce: reduce).frame(height: 160)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

        case .calm:
            VStack(alignment: .leading, spacing: 16) {
                Sticker(text: "Спокойствие", pal: pal, active: active, reduce: reduce, tilt: -2)
                Spacer()
                HStack { Spacer(); PulseShield(pal: pal, failed: stats.failedAttempts > 0, active: active, reduce: reduce)
                    .frame(width: 210, height: 210); Spacer() }
                Spacer()
                if stats.failedAttempts == 0 {
                    KineticText(text: "Ни одной чужой попытки", size: 44, active: active, reduce: reduce, delay: 0.7)
                    KineticText(text: "Никто, кроме тебя, не пытался войти в аккаунт или открыть кейс.",
                                size: 17, weight: .semibold, active: active, reduce: reduce, delay: 1.3).opacity(0.8)
                } else {
                    KineticText(text: "\(stats.failedAttempts) " + plural(stats.failedAttempts, "неудачная попытка", "неудачные попытки", "неудачных попыток"),
                                size: 44, active: active, reduce: reduce, delay: 0.7)
                    KineticText(text: "Все отбиты. Проверь «Журнал событий», если это был не ты.",
                                size: 17, weight: .semibold, active: active, reduce: reduce, delay: 1.3).opacity(0.8)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

        case .chat:
            VStack(alignment: .leading, spacing: 14) {
                Sticker(text: "Защищённый чат", pal: pal, active: active, reduce: reduce, tilt: 3)
                Spacer()
                KeyExchange(pal: pal, active: active, reduce: reduce).frame(height: 170)
                Spacer()
                CountUpText(value: stats.contacts, active: active, reduce: reduce, delay: 0.6)
                    .font(.lk(150, .heavy)).tracking(-8).lineLimit(1)
                    .modifier(BeatPulse(active: active, reduce: reduce))
                KineticText(text: plural(stats.contacts, "собеседник", "собеседника", "собеседников"), size: 36, active: active, reduce: reduce, delay: 1.0)
                KineticText(text: stats.verifiedContacts > 0 ? trf("С %lld ты сверил код безопасности", stats.verifiedContacts)
                                                             : tr("Сверь коды безопасности — это займёт минуту"),
                            size: 17, weight: .semibold, active: active, reduce: reduce, delay: 1.5).opacity(0.85)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

        case .score:
            VStack(alignment: .leading, spacing: 16) {
                Sticker(text: "Степень защиты", pal: pal, active: active, reduce: reduce, tilt: -3)
                Spacer()
                HStack { Spacer(); ScoreRing(score: stats.score, pal: pal, active: active, reduce: reduce).frame(width: 250, height: 250); Spacer() }
                Spacer()
                KineticText(text: verdict(stats.score), size: 44, active: active, reduce: reduce, delay: 1.2)
                KineticText(text: stats.score >= 1 ? tr("Всё настроено. Так держать!") : tr("Пара шагов в «Центре аккаунта» — и будет максимум"),
                            size: 17, weight: .semibold, active: active, reduce: reduce, delay: 1.7).opacity(0.85)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

        case .summary:
            SummarySlide(stats: stats, pal: pal, active: active, reduce: reduce, onReplay: onReplay, onClose: onClose)
        }
    }

    private func verdict(_ s: Double) -> String {
        tr(s >= 1 ? "Защита на максимуме" : (s >= 0.8 ? "Защита хорошая" : (s >= 0.5 ? "Можно лучше" : "Защита слабая")))
    }
}

// MARK: - Тексты

func plural(_ n: Int, _ one: String, _ few: String, _ many: String) -> String {
    let a = n % 100, b = n % 10
    let form = (a >= 11 && a <= 14) ? many : (b == 1 ? one : ((b >= 2 && b <= 4) ? few : many))
    return tr(form)
}

private func monthName(_ m: Int) -> String {
    let f = DateFormatter()
    f.locale = LKBundle.uiLocale
    f.setLocalizedDateFormatFromTemplate("LLLL")
    var c = DateComponents(); c.year = 2026; c.month = m; c.day = 1
    return f.string(from: Calendar.current.date(from: c) ?? Date())
}

/// Наклейка-подпись: цвет фона и текста меняются местами, лёгкий наклон.
private struct Sticker: View {
    let text: String
    let pal: RecapPalette
    let active: Bool
    let reduce: Bool
    var tilt: Double = -3
    var body: some View {
        Text(LocalizedStringKey(text)).font(.lk(15, .heavy)).textCase(.uppercase).tracking(0.6)
            .foregroundStyle(pal.base)
            .padding(.horizontal, 14).padding(.vertical, 8)
            .background(pal.ink, in: Capsule())
            .rotationEffect(.degrees(tilt))
            .modifier(PopIn(active: active, delay: 0.15, reduce: reduce))
            .accessibilityAddTraits(.isHeader)
    }
}

/// Слова выезжают снизу по одному, каждое из своей «прорези».
private struct KineticText: View {
    let text: String
    var size: CGFloat = 40
    var weight: Font.Weight = .heavy
    let active: Bool
    let reduce: Bool
    var delay: Double = 0
    @State private var shown = false

    var body: some View {
        let words = tr(text).split(separator: " ").map(String.init)
        FlowLayout(spacing: size * 0.22, lineSpacing: size * -0.02) {
            ForEach(Array(words.enumerated()), id: \.offset) { i, w in
                Text(verbatim: w)
                    .font(.lk(size, weight)).tracking(weight == .heavy ? -size * 0.035 : 0)
                    .fixedSize()
                    .offset(y: shown || reduce ? 0 : size * 1.2)
                    .rotationEffect(.degrees(shown || reduce ? 0 : 8), anchor: .bottomLeading)
                    .animation(.spring(response: 0.5, dampingFraction: 0.78).delay(delay + Double(i) * 0.07), value: shown)
                    .clipped()
                    .padding(.vertical, -size * 0.06)
            }
        }
        .onAppear { if active { shown = true } }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(tr(text))
    }
}

/// Простая раскладка «как текст»: элементы идут в строку и переносятся.
private struct FlowLayout: Layout {
    var spacing: CGFloat = 8
    var lineSpacing: CGFloat = 0
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxW = proposal.width ?? .infinity
        var x: CGFloat = 0, y: CGFloat = 0, lineH: CGFloat = 0, width: CGFloat = 0
        for s in subviews {
            let sz = s.sizeThatFits(.unspecified)
            if x > 0 && x + sz.width > maxW { y += lineH + lineSpacing; x = 0; lineH = 0 }
            x += sz.width + spacing; lineH = max(lineH, sz.height); width = max(width, x - spacing)
        }
        return CGSize(width: min(width, maxW), height: y + lineH)
    }
    func placeSubviews(in b: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        // переносим по той же ширине, по которой считали высоту, иначе строки наезжают на соседей
        let maxX = b.minX + (proposal.width ?? b.width)
        var x = b.minX, y = b.minY, lineH: CGFloat = 0
        for s in subviews {
            let sz = s.sizeThatFits(.unspecified)
            if x > b.minX && x + sz.width > maxX { y += lineH + lineSpacing; x = b.minX; lineH = 0 }
            s.place(at: CGPoint(x: x, y: y), proposal: .unspecified)
            x += sz.width + spacing; lineH = max(lineH, sz.height)
        }
    }
}

/// «Расшифровка»: каждый символ перебирает случайные знаки и встаёт на место по очереди.
private struct CipherText: View {
    let text: String
    let active: Bool
    let reduce: Bool
    var delay: Double = 0
    @State private var start: Date?
    private static let glyphs = Array("0123456789ABCDEF#$%&@*?")

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: done)) { ctx in
            Text(verbatim: render(at: ctx.date)).monospacedDigit()
        }
        .onAppear { if active && !reduce { start = Date().addingTimeInterval(delay) } }
        .accessibilityLabel(text)
    }
    private var done: Bool {
        guard let start, !reduce else { return true }
        return Date().timeIntervalSince(start) > 0.6 + Double(text.count) * 0.12 + 0.1
    }
    private func render(at now: Date) -> String {
        guard let start, !reduce else { return text }
        let t = now.timeIntervalSince(start)
        if t < 0 { return String(repeating: "·", count: text.count) }
        return String(text.enumerated().map { i, ch in t > 0.6 + Double(i) * 0.12 ? ch : Self.glyphs.randomElement() ?? ch })
    }
}

/// Появление с пружинкой.
private struct PopIn: ViewModifier {
    let active: Bool
    var delay: Double = 0
    let reduce: Bool
    @State private var on = false
    func body(content: Content) -> some View {
        content
            .scaleEffect(on || reduce ? 1 : 0.4)
            .opacity(on || reduce ? 1 : 0)
            .animation(.spring(response: 0.5, dampingFraction: 0.55).delay(delay), value: on)
            .onAppear { if active { on = true } }
    }
}

/// Пульс в ритм «бита».
private struct BeatPulse: ViewModifier {
    let active: Bool
    let reduce: Bool
    var amount: CGFloat = 0.045
    func body(content: Content) -> some View {
        if reduce || !active { content } else {
            TimelineView(.animation(minimumInterval: 1.0 / 30)) { ctx in
                content.scaleEffect(1 + amount * beat(ctx.date), anchor: .bottomLeading)
            }
        }
    }
}

// MARK: - Фон: плоский цвет + геометрические фигуры

private enum PopShapeKind { case circle, pill, burst, ring, key }

private struct PopShapeSpec {
    let kind: PopShapeKind
    let useA: Bool
    let x: CGFloat, y: CGFloat      // доля экрана
    let size: CGFloat               // доля ширины
    let rotation: Double
    let spin: Double                // градусов в секунду
}

private struct PopBackground: View {
    let slide: RecapSlide
    let palette: RecapPalette
    let active: Bool
    let reduce: Bool
    var squeezed = false
    var tilt: CGSize = .zero
    @State private var shown = false

    private var specs: [PopShapeSpec] {
        switch slide {
        case .intro:   return [.init(kind: .burst, useA: true, x: 0.92, y: 0.12, size: 0.75, rotation: 0, spin: 10),
                               .init(kind: .circle, useA: false, x: 0.0, y: 1.08, size: 0.75, rotation: 0, spin: 0),
                               .init(kind: .key, useA: false, x: 0.2, y: 0.24, size: 0.26, rotation: -30, spin: 0)]
        case .files:   return [.init(kind: .pill, useA: true, x: 1.0, y: 0.62, size: 0.9, rotation: -28, spin: 0),
                               .init(kind: .ring, useA: false, x: 0.1, y: 0.97, size: 0.7, rotation: 0, spin: -8)]
        case .photos:  return [.init(kind: .burst, useA: true, x: 0.9, y: 0.15, size: 0.55, rotation: 0, spin: 14),
                               .init(kind: .circle, useA: false, x: 0.05, y: 0.98, size: 0.7, rotation: 0, spin: 0)]
        case .topCase: return [.init(kind: .circle, useA: false, x: 0.5, y: 0.42, size: 1.25, rotation: 0, spin: 0),
                               .init(kind: .burst, useA: true, x: 0.1, y: 0.1, size: 0.45, rotation: 10, spin: -14)]
        case .unlocks: return [.init(kind: .burst, useA: true, x: 0.95, y: 0.2, size: 0.6, rotation: 0, spin: 12),
                               .init(kind: .pill, useA: false, x: -0.1, y: 0.62, size: 0.8, rotation: 35, spin: 0)]
        case .calm:    return [.init(kind: .ring, useA: true, x: 0.5, y: 0.4, size: 1.3, rotation: 0, spin: 6),
                               .init(kind: .circle, useA: false, x: 0.95, y: 0.92, size: 0.55, rotation: 0, spin: 0)]
        case .chat:    return [.init(kind: .circle, useA: true, x: 0.85, y: 0.35, size: 0.8, rotation: 0, spin: 0),
                               .init(kind: .burst, useA: false, x: 0.12, y: 0.6, size: 0.35, rotation: 0, spin: 18)]
        case .score:   return [.init(kind: .burst, useA: true, x: 0.5, y: 0.42, size: 1.15, rotation: 0, spin: 5),
                               .init(kind: .pill, useA: false, x: 0.95, y: 0.95, size: 0.6, rotation: -40, spin: 0)]
        case .summary: return [.init(kind: .circle, useA: true, x: 0.0, y: 0.1, size: 0.7, rotation: 0, spin: 0),
                               .init(kind: .burst, useA: false, x: 1.02, y: 0.5, size: 0.5, rotation: 0, spin: 9)]
        }
    }

    var body: some View {
        GeometryReader { g in
            ZStack {
                palette.base
                TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !active || reduce)) { ctx in
                    let t = ctx.date.timeIntervalSinceReferenceDate
                    ZStack {
                        ForEach(specs.indices, id: \.self) { i in
                            let s = specs[i]
                            let d = g.size.width * s.size
                            shape(s.kind, color: s.useA ? palette.a : palette.b)
                                .frame(width: d, height: s.kind == .pill ? d * 0.42 : d)
                                .rotationEffect(.degrees(s.rotation + (reduce ? 0 : s.spin * t.truncatingRemainder(dividingBy: 3600))))
                                .scaleEffect((shown || reduce ? 1 : 0.01) * (1 + (active && !reduce ? 0.025 * beat(ctx.date) : 0)))
                                // «резинка»: при удержании фигуры сжимаются, отпустил — отскакивают
                                .scaleEffect(squeezed ? 0.8 : 1)
                                .animation(squeezed ? .spring(response: 0.3, dampingFraction: 0.8) : .spring(response: 0.45, dampingFraction: 0.35), value: squeezed)
                                .position(x: g.size.width * s.x, y: g.size.height * s.y)
                                // параллакс: дальние (крупные) фигуры двигаются сильнее
                                .offset(x: tilt.width * 26 * s.size, y: tilt.height * 26 * s.size)
                                .animation(.spring(response: 0.75, dampingFraction: 0.6).delay(Double(i) * 0.12), value: shown)
                        }
                    }
                }
            }
        }
        .ignoresSafeArea()
        .accessibilityHidden(true)
        .onAppear { shown = true }
    }

    @ViewBuilder private func shape(_ k: PopShapeKind, color: Color) -> some View {
        switch k {
        case .circle: Circle().fill(color)
        case .pill: Capsule().fill(color)
        case .burst: Burst(points: 12, inner: 0.72).fill(color)
        case .ring: Circle().strokeBorder(color, lineWidth: 26)
        case .key:
            Image(systemName: "key.fill").resizable().scaledToFit().foregroundStyle(color)
        }
    }
}

/// Звезда-«взрыв» с зубцами.
private struct Burst: Shape {
    let points: Int
    let inner: CGFloat
    func path(in r: CGRect) -> Path {
        let c = CGPoint(x: r.midX, y: r.midY)
        let R = min(r.width, r.height) / 2
        var p = Path()
        for i in 0..<(points * 2) {
            let ang = Double(i) * .pi / Double(points) - .pi / 2
            let rad = i % 2 == 0 ? R : R * inner
            let pt = CGPoint(x: c.x + rad * CGFloat(cos(ang)), y: c.y + rad * CGFloat(sin(ang)))
            i == 0 ? p.move(to: pt) : p.addLine(to: pt)
        }
        p.closeSubpath()
        return p
    }
}

// MARK: - Графика слайдов

/// Сетка файлов: значки падают и превращаются в замки.
private struct FileLockGrid: View {
    let pal: RecapPalette
    let active: Bool
    let reduce: Bool
    @State private var dropped = false
    @State private var locked = false
    private let icons = ["doc.fill", "photo.fill", "video.fill", "doc.text.fill", "creditcard.fill", "person.text.rectangle.fill",
                         "heart.text.square.fill", "airplane", "house.fill", "briefcase.fill", "note.text", "key.fill"]
    var body: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 4), spacing: 10) {
            ForEach(icons.indices, id: \.self) { i in
                Image(systemName: locked ? "lock.fill" : icons[i])
                    .font(.system(size: 20, weight: .bold))
                    .foregroundStyle(locked ? pal.base : pal.ink)
                    .contentTransition(.symbolEffect(.replace))
                    .frame(maxWidth: .infinity).frame(height: 46)
                    .background(locked ? pal.a : pal.ink.opacity(0.16), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .offset(y: dropped || reduce ? 0 : -260)
                    .opacity(dropped || reduce ? 1 : 0)
                    .rotationEffect(.degrees(dropped || reduce ? 0 : Double((i % 3) - 1) * 18))
                    .animation(.spring(response: 0.55, dampingFraction: 0.62).delay(Double(i) * 0.05), value: dropped)
                    .animation(.spring(response: 0.35, dampingFraction: 0.6).delay(Double(i) * 0.04), value: locked)
            }
        }
        .accessibilityHidden(true)
        .onAppear {
            guard active else { dropped = true; locked = true; return }
            dropped = true
            DispatchQueue.main.asyncAfter(deadline: .now() + (reduce ? 0.2 : 1.1)) { locked = true; Haptics.rigid() }
        }
    }
}

/// Плитка кейса, на которой защёлкивается замок.
private struct LockingTile: View {
    let pal: RecapPalette
    let active: Bool
    let reduce: Bool
    @State private var closed = false
    @State private var landed = false
    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 48, style: .continuous).fill(pal.a)
                .frame(width: 200, height: 200)
                .rotation3DEffect(.degrees(landed || reduce ? 0 : 70), axis: (x: 1, y: -0.4, z: 0), perspective: 0.6)
            Image(systemName: closed ? "lock.fill" : "lock.open.fill")
                .font(.system(size: 84, weight: .heavy)).foregroundStyle(pal.b)
                .contentTransition(.symbolEffect(.replace.downUp))
        }
        .rotationEffect(.degrees(landed || reduce ? -6 : 20))
        .scaleEffect(landed || reduce ? 1 : 0.3)
        .opacity(landed || reduce ? 1 : 0)
        .animation(.spring(response: 0.7, dampingFraction: 0.55), value: landed)
        .animation(.spring(response: 0.35, dampingFraction: 0.5), value: closed)
        .accessibilityHidden(true)
        .onAppear {
            guard active else { landed = true; closed = true; return }
            landed = true
            DispatchQueue.main.asyncAfter(deadline: .now() + (reduce ? 0.1 : 0.75)) { closed = true; Haptics.lock() }
        }
    }
}

/// Двенадцать месяцев: столбики растут, самый активный подсвечен.
private struct MonthBars: View {
    let highlight: Int?
    let pal: RecapPalette
    let active: Bool
    let reduce: Bool
    @State private var grow = false
    var body: some View {
        HStack(alignment: .bottom, spacing: 6) {
            ForEach(1...12, id: \.self) { m in
                let h: CGFloat = m == highlight ? 1 : 0.25 + 0.45 * CGFloat((m * 37) % 11) / 11
                VStack(spacing: 6) {
                    GeometryReader { g in
                        VStack { Spacer(minLength: 0)
                            RoundedRectangle(cornerRadius: 6, style: .continuous)
                                .fill(m == highlight ? pal.a : pal.ink.opacity(0.25))
                                .frame(height: g.size.height * (grow || reduce ? h : 0.02))
                        }
                    }
                    Text(verbatim: "\(m)").font(.lk(10, .heavy)).opacity(m == highlight ? 1 : 0.55)
                }
                .animation(.spring(response: 0.6, dampingFraction: 0.6).delay(0.9 + Double(m) * 0.04), value: grow)
            }
        }
        .accessibilityHidden(true)
        .onAppear { grow = true }
    }
}

/// Щит с расходящимися волнами.
private struct PulseShield: View {
    let pal: RecapPalette
    let failed: Bool
    let active: Bool
    let reduce: Bool
    @State private var on = false
    var body: some View {
        ZStack {
            if !reduce && active {
                ForEach(0..<3, id: \.self) { i in
                    Circle().stroke(pal.a, lineWidth: 4)
                        .scaleEffect(on ? 1.0 : 0.35).opacity(on ? 0 : 0.9)
                        .animation(.easeOut(duration: 2.0).repeatForever(autoreverses: false).delay(Double(i) * 0.66), value: on)
                }
            }
            Image(systemName: failed ? "exclamationmark.shield.fill" : "checkmark.shield.fill")
                .font(.system(size: 110, weight: .heavy))
                .foregroundStyle(pal.base, pal.a)
                .symbolRenderingMode(.palette)
                .symbolEffect(.bounce, value: on)
        }
        .accessibilityHidden(true)
        .onAppear { if active { on = true } }
    }
}

/// Два собеседника и ключ, который летает между ними.
private struct KeyExchange: View {
    let pal: RecapPalette
    let active: Bool
    let reduce: Bool
    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !active || reduce)) { ctx in
            let x = reduce || !active ? 0 : sin(ctx.date.timeIntervalSinceReferenceDate * 1.8)
            HStack {
                bubble("bubble.left.fill", pal.a)
                Spacer()
                bubble("bubble.right.fill", pal.b)
            }
            .overlay {
                Image(systemName: "key.fill").font(.system(size: 34, weight: .heavy)).foregroundStyle(pal.ink)
                    .rotationEffect(.degrees(x * 25 - 45))
                    .offset(x: CGFloat(x) * 70, y: CGFloat(-abs(x)) * 30)
            }
        }
        .padding(.horizontal, 10)
        .accessibilityHidden(true)
    }
    private func bubble(_ s: String, _ c: Color) -> some View {
        Image(systemName: s).font(.system(size: 76)).foregroundStyle(c)
            .modifier(PopIn(active: active, delay: 0.2, reduce: reduce))
    }
}

/// Кольцо степени защиты: заполняется и считает число.
private struct ScoreRing: View {
    let score: Double
    let pal: RecapPalette
    let active: Bool
    let reduce: Bool
    @State private var shown: Double = 0
    var body: some View {
        ZStack {
            Circle().fill(pal.base)
            Circle().stroke(pal.ink.opacity(0.12), lineWidth: 26)
            Circle().trim(from: 0, to: shown)
                .stroke(pal.a, style: StrokeStyle(lineWidth: 26, lineCap: .round))
                .rotationEffect(.degrees(-90))
            Text(verbatim: "\(Int((shown * 100).rounded()))")
                .font(.lk(96, .heavy)).tracking(-4)
                .contentTransition(.numericText(value: shown))
        }
        .accessibilityElement().accessibilityLabel(trf("Степень защиты %lld из 100", Int((score * 100).rounded())))
        .onAppear {
            if !active || reduce { shown = score; return }
            withAnimation(.easeOut(duration: 1.8).delay(0.4)) { shown = score }
        }
    }
}

// MARK: - Итоговая карточка

private struct SummarySlide: View {
    let stats: RecapStats
    let pal: RecapPalette
    let active: Bool
    let reduce: Bool
    let onReplay: () -> Void
    let onClose: () -> Void
    @State private var flipped = false
    @State private var shareImage: Image?

    var body: some View {
        VStack(spacing: 16) {
            Spacer(minLength: 0)
            RecapCard(stats: stats, pal: pal)
                .overlay {
                    if active && !reduce {
                        KeyConfetti(colors: [pal.a, pal.b, Color(hex: 0xFF9AD5), .white], active: active)
                            .frame(width: 600, height: 1100).offset(y: 150)
                    }
                }
                .rotation3DEffect(.degrees(flipped || reduce ? 0 : -100), axis: (x: 0, y: 1, z: 0), perspective: 0.5)
                .rotationEffect(.degrees(flipped || reduce ? -2 : 8))
                .scaleEffect(flipped || reduce ? 1 : 0.8)
                .opacity(flipped || reduce ? 1 : 0)
                .animation(.spring(response: 0.85, dampingFraction: 0.62).delay(0.2), value: flipped)
            Text("Только цифры: без названий кейсов и файлов")
                .font(.lk(13, .semibold)).opacity(0.8)
                .modifier(PopIn(active: active, delay: 1.0, reduce: reduce))
            Spacer(minLength: 0)
            VStack(spacing: 10) {
                if let shareImage {
                    ShareLink(item: shareImage, preview: SharePreview(Text(verbatim: "loKEY \(stats.year)"), image: shareImage)) {
                        Label("Поделиться", systemImage: "square.and.arrow.up")
                            .font(.lk(17, .heavy)).foregroundStyle(pal.base)
                            .frame(maxWidth: .infinity, minHeight: 54)
                            .background(pal.ink, in: Capsule())
                    }
                }
                HStack(spacing: 10) {
                    Button(action: onReplay) {
                        Label("Ещё раз", systemImage: "arrow.counterclockwise")
                            .font(.lk(15, .bold)).frame(maxWidth: .infinity, minHeight: 48)
                            .background(pal.ink.opacity(0.16), in: Capsule())
                    }
                    Button(action: onClose) {
                        Text("Готово").font(.lk(15, .bold)).frame(maxWidth: .infinity, minHeight: 48)
                            .background(pal.ink.opacity(0.16), in: Capsule())
                    }
                }
                .foregroundStyle(pal.ink)
            }
            .modifier(PopIn(active: active, delay: 1.2, reduce: reduce))
        }
        .onAppear {
            guard active else { flipped = true; return }
            flipped = true
            Haptics.success()
            let r = ImageRenderer(content: RecapCard(stats: stats, pal: pal).frame(width: 340).padding(34)
                .background(pal.base).environment(\.colorScheme, .dark))
            r.scale = 3
            if let ui = r.uiImage { shareImage = Image(uiImage: ui) }
        }
    }
}

/// Карточка для «Поделиться»: только агрегированные цифры.
private struct RecapCard: View {
    let stats: RecapStats
    let pal: RecapPalette
    private let cardBg = Color(hex: 0x0E1115)
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 8) {
                BrandMark(stem: .white, ring: pal.a).frame(width: 28)
                Text(verbatim: "loKEY").font(.lk(18, .heavy)).foregroundStyle(.white)
                Spacer()
                Text(verbatim: "\(stats.year)").font(.lk(18, .heavy)).foregroundStyle(cardBg)
                    .padding(.horizontal, 10).padding(.vertical, 4).background(pal.b, in: Capsule())
            }
            Text("Мой год под замком").font(.lk(30, .heavy)).tracking(-1).foregroundStyle(.white)
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                cell("\(stats.filesHeadline)", plural(stats.filesHeadline, "файл", "файла", "файлов"), Color(hex: 0xFF9AD5))
                cell("\(stats.casesCount)", plural(stats.casesCount, "кейс", "кейса", "кейсов"), Color(hex: 0xFFE14D))
                cell("\(stats.unlocks)", plural(stats.unlocks, "открытие", "открытия", "открытий"), Color(hex: 0x86AEFF))
                cell("\(Int((stats.score * 100).rounded()))", tr("защита из 100"), pal.a)
            }
            HStack(spacing: 6) {
                Image(systemName: "lock.fill").font(.system(size: 11, weight: .bold))
                Text("Зашифровано на iPhone").font(.lk(12, .bold))
            }
            .foregroundStyle(.white.opacity(0.65))
        }
        .padding(20)
        .background(cardBg, in: RoundedRectangle(cornerRadius: 30, style: .continuous))
        .accessibilityElement(children: .combine)
    }
    /// Плоская цветная плашка с тёмным текстом.
    private func cell(_ value: String, _ label: String, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(verbatim: value).font(.lk(34, .heavy)).tracking(-1.5)
            Text(verbatim: label).font(.lk(12, .heavy)).lineLimit(1).minimumScaleFactor(0.8)
        }
        .foregroundStyle(cardBg)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(c, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}
