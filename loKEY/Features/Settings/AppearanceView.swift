import SwiftUI
import UIKit

/// «Оформление»: три живых превью (светлое, тёмное, как в iOS), выбор в одно касание.
/// Превью рисуются настоящими токенами темы, поэтому выглядят как приложение.
struct AppearanceView: View {
    @Environment(AppStore.self) private var store
    @Environment(\.colorScheme) private var current
    /// Центры превью в координатах окна: из них расходится круг новой темы.
    @State private var centers: [AppAppearance: CGPoint] = [:]

    var body: some View {
        SettingsPage(title: "Оформление") {
            SettingsHeader(title: "Тема")
            HStack(alignment: .top, spacing: 12) {
                option(.light)
                option(.dark)
                option(.system)
            }
            .padding(.horizontal, 16).padding(.top, 4)

            SettingsFootnote(text: store.appearance == .system
                             ? "Тема меняется вместе с iPhone: например, вечером, если в iOS включено «Автоматически»."
                             : "Выбранная тема работает всегда, независимо от настроек iPhone.")
                .animation(.easeInOut(duration: 0.2), value: store.appearance)
        }
    }

    private func option(_ a: AppAppearance) -> some View {
        let on = store.appearance == a
        return Button {
            guard !on else { return }
            Haptics.soft()
            let p = centers[a] ?? CGPoint(x: UIScreen.main.bounds.midX, y: 260)
            ThemeReveal.run(from: p) { store.appearance = a }
        } label: {
            VStack(spacing: 10) {
                preview(a)
                    .background(GeometryReader { g in
                        Color.clear
                            .onAppear { centers[a] = CGPoint(x: g.frame(in: .global).midX, y: g.frame(in: .global).midY) }
                    })
                    .overlay(
                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                            .strokeBorder(on ? Color.lkAccent : Color.lkBorder, lineWidth: on ? 2.5 : 1)
                    )
                    .scaleEffect(on ? 1 : 0.96)
                    .shadow(color: on ? Color.lkAccent.opacity(0.25) : .clear, radius: 10, y: 4)
                Text(LocalizedStringKey(a.title)).font(.lk(14, on ? .bold : .semibold))
                    .foregroundStyle(on ? Color.lkText : Color.lkText2)
                    .lineLimit(1).minimumScaleFactor(0.8)
                ZStack {
                    Circle().strokeBorder(on ? Color.lkAccent : Color.lkMuted.opacity(0.6), lineWidth: 1.5)
                    if on {
                        Circle().fill(Color.lkAccent)
                        Image(systemName: "checkmark").font(.system(size: 11, weight: .heavy)).foregroundStyle(.white)
                    }
                }
                .frame(width: 22, height: 22)
                .animation(LKMotion.snappy, value: on)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(LKPressStyle(scale: 0.95))
        .animation(LKMotion.spring, value: on)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(tr(a.title))
        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
    }

    /// Мини-экран приложения. «Как в iOS» — половина светлая, половина тёмная.
    @ViewBuilder private func preview(_ a: AppAppearance) -> some View {
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)
        Group {
            switch a {
            case .light: MiniScreen().environment(\.colorScheme, .light)
            case .dark: MiniScreen().environment(\.colorScheme, .dark)
            case .system:
                ZStack {
                    MiniScreen().environment(\.colorScheme, .light)
                    MiniScreen().environment(\.colorScheme, .dark)
                        .mask(DiagonalHalf())
                }
            }
        }
        .frame(height: 170)
        .clipShape(shape)
    }
}

/// Нижне-правая половина по диагонали.
private struct DiagonalHalf: Shape {
    func path(in r: CGRect) -> Path {
        var p = Path()
        p.move(to: CGPoint(x: r.maxX, y: r.minY + r.height * 0.25))
        p.addLine(to: CGPoint(x: r.maxX, y: r.maxY))
        p.addLine(to: CGPoint(x: r.minX, y: r.maxY))
        p.addLine(to: CGPoint(x: r.minX, y: r.minY + r.height * 0.75))
        p.closeSubpath()
        return p
    }
}

/// Упрощённая главная loKEY: карточка защиты, две плитки кейсов, нижняя панель.
private struct MiniScreen: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 4) {
                Capsule().fill(Color.lkText).frame(width: 26, height: 5)
                Spacer()
                Circle().fill(Color.lkCard).frame(width: 10, height: 10)
                    .overlay(Circle().stroke(Color.lkBorder, lineWidth: 0.5))
            }
            RoundedRectangle(cornerRadius: 7, style: .continuous).fill(Color.lkAccent)
                .frame(height: 38)
                .overlay(alignment: .topLeading) {
                    VStack(alignment: .leading, spacing: 3) {
                        Capsule().fill(Color.lkBg.opacity(0.9)).frame(width: 18, height: 6)
                        Capsule().fill(Color.lkBg.opacity(0.55)).frame(width: 30, height: 3)
                    }
                    .padding(6)
                }
            HStack(spacing: 5) {
                tile(.lkAccent)
                tile(.lkPurple)
            }
            HStack(spacing: 5) {
                tile(.lkWarn)
                tile(.lkBlue)
            }
            Spacer(minLength: 0)
            Capsule().fill(Color.lkCard2).frame(height: 12)
                .overlay(Circle().fill(Color.lkAccent).frame(width: 9, height: 9))
        }
        .padding(8)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.lkBg)
        .accessibilityHidden(true)
    }

    private func tile(_ c: Color) -> some View {
        RoundedRectangle(cornerRadius: 5, style: .continuous).fill(Color.lkCard)
            .frame(height: 26)
            .overlay(alignment: .topLeading) {
                RoundedRectangle(cornerRadius: 2.5).fill(c.opacity(0.85)).frame(width: 8, height: 8).padding(4)
            }
            .overlay(RoundedRectangle(cornerRadius: 5, style: .continuous).stroke(Color.lkBorder, lineWidth: 0.5))
    }
}
