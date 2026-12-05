import SwiftUI
import CoreImage
import CoreImage.CIFilterBuiltins

/// «Центр аккаунта»: профиль, степень защиты, вход и безопасность, устройства.
struct AccountCenterView: View {
    @Environment(AppStore.self) private var store
    @Environment(Router.self) private var router

    @State private var showAccount = false
    @State private var mfaSetup: MFASetup?
    @State private var mfaBusy = false
    @State private var confirmDisableMFA = false
    @State private var ringIn = false

    var body: some View {
        @Bindable var s = store
        SettingsPage(title: "Центр аккаунта") {
            profile.lkAppear(0)
            scoreCard.padding(.horizontal, 16).padding(.top, 8).lkAppear(1)
            SettingsBand()
            SettingsSectionView(section: SettingsSection(id: "login", title: "Вход и безопасность", items: [
                SettingsItem(id: "faceid", icon: "faceid", title: "Face ID для кейсов",
                             subtitle: "Если снять код-пароль устройства, iOS удалит ключи кейсов с телефона: нужны ключ-файл или 12 слов",
                             toggle: $s.faceIDEnabled),
                SettingsItem(id: "mfa", icon: "lock.shield", title: "Двухфакторный вход",
                             subtitle: mfaOn ? "Authenticator · включено" : "Authenticator или SMS",
                             toggle: Binding(get: { mfaOn }, set: { new in
                                 if new { Task { await setMFA(true) } } else { confirmDisableMFA = true }
                             }), disabled: mfaBusy),
                SettingsItem(id: "email", icon: "envelope", title: "Запасной email",
                             trailing: backup.isEmpty ? "Не добавлен" : backup, trailingColor: backup.isEmpty ? .lkWarn : .lkMuted,
                             action: { showAccount = true }),
                SettingsItem(id: "keys", icon: "key", title: "Ключи и 12 слов сохранены", subtitle: "Без них доступ не вернуть",
                             toggle: $s.keysSaved),
            ])).lkAppear(2)
            SettingsBand()
            SettingsSectionView(section: SettingsSection(id: "devices", title: "Где выполнен вход", items: [
                SettingsItem(id: "sessions", icon: "laptopcomputer.and.iphone", title: "Устройства и сеансы",
                             subtitle: "Завершите сеанс на устройстве, которое не узнаёте",
                             action: { router.push(.sessions) }),
            ])).lkAppear(3)
        }
        .onAppear { withAnimation(.easeOut(duration: 1.1).delay(0.25)) { ringIn = true } }
        .sheet(isPresented: $showAccount) {
            AccountSheet().presentationDetents([.large]).presentationBackground(Color.lkCard)
        }
        .sheet(item: $mfaSetup) { setup in
            MFASetupSheet(setup: setup).presentationDetents([.large]).presentationBackground(Color.lkCard)
        }
        .confirmationDialog("Выключить двухфакторный вход?", isPresented: $confirmDisableMFA, titleVisibility: .visible) {
            Button("Выключить", role: .destructive) { Task { await setMFA(false) } }
            Button("Отмена", role: .cancel) {}
        }
    }

    private var mfaOn: Bool { store.account?.mfaEnabled ?? false }
    private var backup: String { store.account?.backupEmail ?? "" }

    // MARK: Профиль

    private var profile: some View {
        let name = store.account?.username ?? "username"
        return VStack(spacing: 10) {
            ZStack {
                Circle().stroke(AngularGradient(colors: [.lkAccent, .lkPurple, .lkAccent], center: .center), lineWidth: 2.5)
                    .frame(width: 86, height: 86)
                Text(String(name.prefix(1)).uppercased()).font(.lk(32, .heavy)).foregroundStyle(Color.lkBg)
                    .frame(width: 74, height: 74)
                    .background(LinearGradient(colors: [.lkAccent, .lkAccentDim], startPoint: .topLeading, endPoint: .bottomTrailing), in: Circle())
            }
            .accessibilityHidden(true)
            Text(verbatim: "@\(name)").font(.lk(20, .heavy)).tracking(-0.3).lineLimit(1)
            Text(verbatim: store.account?.email ?? "—").font(.lk(14, .medium)).foregroundStyle(Color.lkMuted).lineLimit(1)
        }
        .frame(maxWidth: .infinity).padding(.top, 8).padding(.bottom, 6)
        .accessibilityElement(children: .combine)
    }

    // MARK: Степень защиты

    private var scoreCard: some View {
        let items = store.securityItems
        let done = items.filter(\.done).count
        let score = store.securityScore
        let color: Color = score >= 0.8 ? .lkAccent : (score >= 0.5 ? .lkWarn : .lkDanger)
        let verdict = tr(score >= 1 ? "Защита на максимуме" : (score >= 0.8 ? "Защита хорошая" : (score >= 0.5 ? "Можно лучше" : "Защита слабая")))
        let todo = items.filter { !$0.done }
        return VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 16) {
                ZStack {
                    Circle().stroke(Color.lkInk.opacity(0.08), lineWidth: 7)
                    Circle().trim(from: 0, to: ringIn ? score : 0)
                        .stroke(AngularGradient(colors: [color.opacity(0.5), color], center: .center), style: StrokeStyle(lineWidth: 7, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                        .shadow(color: color.opacity(0.5), radius: 6)
                    Text("\(Int((score * 100).rounded()))").font(.lk(22, .heavy)).tracking(-0.5)
                        .contentTransition(.numericText())
                }
                .frame(width: 74, height: 74)
                .animation(LKMotion.spring, value: score)
                VStack(alignment: .leading, spacing: 4) {
                    Text(verdict).font(.lk(18, .heavy)).tracking(-0.3).foregroundStyle(color)
                    Text(verbatim: String(format: tr("Выполнено %lld из %lld"), done, items.count)).font(.lk(13, .medium)).foregroundStyle(Color.lkMuted)
                        .contentTransition(.numericText())
                }
                Spacer(minLength: 0)
            }
            if todo.isEmpty {
                Label("Всё настроено. Так держать!", systemImage: "checkmark.seal.fill")
                    .font(.lk(13, .bold)).foregroundStyle(Color.lkAccent)
                    .symbolEffect(.bounce, value: score)
            } else {
                VStack(spacing: 8) {
                    ForEach(todo.prefix(3)) { item in
                        HStack(spacing: 12) {
                            Image(systemName: item.icon).font(.system(size: 13, weight: .semibold)).foregroundStyle(Color.lkWarn)
                                .frame(width: 30, height: 30).background(Color.lkWarn.opacity(0.14), in: Circle())
                            Text(item.title).font(.lk(13, .semibold)).lineLimit(1).minimumScaleFactor(0.8)
                            Spacer(minLength: 6)
                            Button { fix(item) } label: {
                                Text("Включить").font(.lk(12, .heavy)).foregroundStyle(Color.lkBg)
                                    .padding(.horizontal, 12).frame(height: 30).background(Color.lkAccent, in: Capsule())
                            }
                            .buttonStyle(LKPressStyle(scale: 0.9))
                        }
                        .transition(.asymmetric(insertion: .opacity, removal: .move(edge: .trailing).combined(with: .opacity)))
                    }
                }
                .animation(LKMotion.spring, value: todo.map(\.id))
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.lkCard, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(color.opacity(0.28), lineWidth: 1))
    }

    private func fix(_ item: SecurityItem) {
        Haptics.success()
        switch item.fix {
        case .mfa: Task { await setMFA(true) }
        case .backupEmail: showAccount = true
        default: withAnimation(LKMotion.spring) { store.applyFix(item.fix) }
        }
    }

    private func setMFA(_ on: Bool) async {
        guard !mfaBusy else { return }
        mfaBusy = true
        defer { mfaBusy = false }
        do {
            let setup = try await store.repo.setMFA(enabled: on, method: .authenticator)
            if let fresh = await store.repo.restoreSession() {
                store.updateAccount(fresh)
            } else if var acc = store.account {
                acc.mfaEnabled = on
                store.updateAccount(acc)
            }
            if on {
                if let setup, setup.otpauthUri != nil { mfaSetup = setup }
                else { store.showToast("Двухфакторный вход включён") }
            } else {
                store.showToast("Двухфакторный вход выключен")
            }
        } catch {
            store.showError(error)
        }
    }
}


// MARK: - Аккаунт: запасной email

private struct AccountSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @State private var email = ""
    @State private var error: String?
    @State private var saving = false

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Capsule().fill(Color.lkGrabber).frame(width: 40, height: 5).frame(maxWidth: .infinity)
            VStack(alignment: .leading, spacing: 4) {
                Text("@\(store.account?.username ?? "")").font(.lk(24, .heavy))
                Text(store.account?.email ?? "").font(.lk(14, .medium)).foregroundStyle(Color.lkMuted)
            }
            LKField(title: "Запасной email", error: error) {
                TextField("name@example.com", text: $email)
                    .keyboardType(.emailAddress).textContentType(.emailAddress)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .tint(Color.lkAccent)
                    .onChange(of: email) { _, _ in error = nil }
            }
            Text("Нужен, чтобы вернуть доступ к аккаунту. Оставьте поле пустым, чтобы удалить запасной email.")
                .font(.lk(13, .medium)).foregroundStyle(Color.lkMuted)
            Spacer(minLength: 0)
            Button { Task { await save() } } label: {
                if saving { ProgressView().tint(Color.lkBg) } else { Text("Сохранить") }
            }
            .buttonStyle(.lkPrimary).disabled(saving)
            Button("Отмена") { dismiss() }.buttonStyle(.lkSecondary)
        }
        .padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 24)
        .foregroundStyle(Color.lkText)
        .onAppear { email = store.account?.backupEmail ?? "" }
    }

    private func save() async {
        let v = email.trimmingCharacters(in: .whitespacesAndNewlines)
        if !v.isEmpty {
            let ok = v.range(of: #"^[^@\s]+@[^@\s]+\.[^@\s]{2,}$"#, options: .regularExpression) != nil
            guard ok else { error = "Введите корректный email"; return }
        }
        saving = true
        defer { saving = false }
        do {
            let acc = try await store.repo.updateBackupEmail(v.isEmpty ? nil : v)
            store.updateAccount(acc)
            store.showToast(v.isEmpty ? "Запасной email удалён" : "Запасной email сохранён")
            dismiss()
        } catch {
            store.showError(error)
        }
    }
}

// MARK: - 2FA: QR-код

private struct MFASetupSheet: View {
    let setup: MFASetup
    @Environment(\.dismiss) private var dismiss

    private var secret: String? {
        guard let u = setup.otpauthUri, let c = URLComponents(string: u) else { return nil }
        return c.queryItems?.first { $0.name.lowercased() == "secret" }?.value
    }

    var body: some View {
        VStack(spacing: 16) {
            Capsule().fill(Color.lkGrabber).frame(width: 40, height: 5)
            Text("Двухфакторный вход").font(.lk(24, .heavy))
            Text("Отсканируйте код в Google Authenticator или другом приложении.")
                .font(.lk(14, .medium)).foregroundStyle(Color.lkMuted).multilineTextAlignment(.center)
            if let uri = setup.otpauthUri, let img = Self.qr(uri) {
                Image(uiImage: img).interpolation(.none).resizable().scaledToFit()
                    .frame(width: 220, height: 220).padding(14)
                    .background(Color.white, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .accessibilityLabel("QR-код для приложения-аутентификатора")
            }
            if let secret {
                VStack(spacing: 6) {
                    Text("ИЛИ ВВЕДИТЕ КЛЮЧ ВРУЧНУЮ").font(.lk(11, .heavy)).tracking(1.1).foregroundStyle(Color.lkMuted)
                    Text(secret).font(.lkMono(15, .semibold)).textSelection(.enabled)
                        .multilineTextAlignment(.center)
                }
            }
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: "exclamationmark.triangle").foregroundStyle(Color.lkWarn)
                Text("Никому не показывайте этот код. Сохраните его в надёжном месте: без него войти будет сложнее.")
                    .font(.lk(13, .semibold)).foregroundStyle(Color.lkWarnText)
            }
            .padding(12).background(Color.lkWarn.opacity(0.1), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            Spacer(minLength: 0)
            Button("Готово") { dismiss() }.buttonStyle(.lkPrimary)
        }
        .padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 24)
        .foregroundStyle(Color.lkText)
    }

    static func qr(_ s: String) -> UIImage? {
        let f = CIFilter.qrCodeGenerator()
        f.message = Data(s.utf8)
        f.correctionLevel = "M"
        guard let out = f.outputImage?.transformed(by: CGAffineTransform(scaleX: 10, y: 10)),
              let cg = CIContext().createCGImage(out, from: out.extent) else { return nil }
        return UIImage(cgImage: cg)
    }
}
