import SwiftUI

// MARK: - Архив кейсов

/// Архив: кейсы, скрытые с главной. Остаются зашифрованными, их можно открыть или вернуть.
/// Хранится на этом устройстве (список id), на сервер не уходит.
struct ArchiveView: View {
    @Environment(AppStore.self) private var store
    @Environment(Router.self) private var router

    var body: some View {
        let list = store.archivedCases.sorted { $0.updatedAt > $1.updatedAt }
        SettingsPage(title: "Архив") {
            if list.isEmpty {
                SettingsEmptyState(icon: "archivebox", title: "Архив пуст",
                                   text: "Уберите редкий кейс с главной: удерживайте карточку кейса и выберите «В архив». Он останется зашифрованным.")
            } else {
                SettingsFootnote(text: "Эти кейсы скрыты с главной. Они по-прежнему зашифрованы, их можно открыть или вернуть.")
                    .padding(.bottom, 6)
                SettingsCard {
                    ForEach(Array(list.enumerated()), id: \.element.id) { i, c in
                        if i > 0 { SettingsDivider(inset: 74) }
                        row(c).lkAppear(i)
                    }
                }
            }
        }
        .animation(LKMotion.spring, value: list.map(\.id))
    }

    private func row(_ c: VaultCase) -> some View {
        HStack(spacing: 14) {
            Button { open(c) } label: {
                HStack(spacing: 14) {
                    Image(systemName: c.icon.systemName).font(.system(size: 18, weight: .semibold)).foregroundStyle(c.level.tint)
                        .frame(width: 44, height: 44)
                        .background(c.level.tint.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: c.name).font(.lk(16, .semibold)).foregroundStyle(Color.lkText).lineLimit(1)
                        HStack(spacing: 5) {
                            Image(systemName: c.isUnlocked ? "lock.open" : "lock").font(.system(size: 11, weight: .semibold))
                            Text(trf("Файлов: %lld", c.fileCount))
                        }
                        .font(.lk(13, .medium)).foregroundStyle(Color.lkMuted)
                    }
                    Spacer(minLength: 6)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(SettingsRowStyle())
            .accessibilityLabel(trf("%@, открыть", c.name))

            Button {
                Haptics.soft()
                withAnimation(LKMotion.spring) { store.setArchived(false, caseID: c.id) }
                store.showToast(trf("«%@» снова на главной", c.name))
            } label: {
                Text("Вернуть").font(.lk(14, .bold)).foregroundStyle(Color.lkText)
                    .padding(.horizontal, 16).frame(minHeight: 36)
                    .background(Color.lkRaised, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .frame(minHeight: 44)
            }
            .buttonStyle(LKPressStyle(scale: 0.94))
            .accessibilityLabel(trf("Вернуть «%@» на главную", c.name))
        }
        .padding(.horizontal, 14).padding(.vertical, 6)
        .transition(.asymmetric(insertion: .opacity, removal: .move(edge: .trailing).combined(with: .opacity)))
    }

    private func open(_ c: VaultCase) {
        router.push(c.isUnlocked ? .vaultCase(caseID: c.id) : .unlock(caseID: c.id))
    }
}

// MARK: - Заблокированные контакты

/// Заблокированные в чате. Блокировка на этом устройстве: чат скрыт из списков, отправка выключена,
/// новые сообщения не попадают в счётчик непрочитанных. Сервер о блокировке не знает.
struct BlockedView: View {
    @Environment(AppStore.self) private var store

    @State private var contacts: [String: ChatContact] = [:]
    @State private var unblockTarget: String?

    var body: some View {
        let ids = store.blockedContactIDs.sorted { name($0).localizedCaseInsensitiveCompare(name($1)) == .orderedAscending }
        SettingsPage(title: "Заблокированные") {
            if ids.isEmpty {
                SettingsEmptyState(icon: "hand.raised", title: "Никого нет",
                                   text: "Заблокировать можно в меню чата «⋯». Чат исчезнет из списка, новые сообщения не будут попадать в счётчик. Контакт не узнает о блокировке.")
            } else {
                SettingsFootnote(text: "Чаты с этими контактами скрыты, а их сообщения не попадают в счётчик непрочитанных. Они не узнают о блокировке.")
                    .padding(.bottom, 6)
                SettingsCard {
                    ForEach(Array(ids.enumerated()), id: \.element) { i, id in
                        if i > 0 { SettingsDivider(inset: 78) }
                        row(id).lkAppear(i)
                    }
                }
            }
        }
        .animation(LKMotion.spring, value: ids)
        .task {
            var map: [String: ChatContact] = [:]
            for id in store.blockedContactIDs { if let c = await store.chat.contact(id: id) { map[id] = c } }
            contacts = map
        }
        .confirmationDialog(unblockTarget.map { trf("Разблокировать %@?", name($0)) } ?? "",
                            isPresented: Binding(get: { unblockTarget != nil }, set: { if !$0 { unblockTarget = nil } }),
                            titleVisibility: .visible, presenting: unblockTarget) { id in
            Button("Разблокировать") {
                Haptics.soft()
                withAnimation(LKMotion.spring) { store.setBlocked(false, contactID: id) }
                Task { await store.refreshChat() }
            }
            Button("Отмена", role: .cancel) {}
        } message: { _ in
            Text("Снова увидите чат и новые сообщения. Он не узнает, что был заблокирован.")
        }
    }

    private func name(_ id: String) -> String { contacts[id]?.name ?? tr("Удалённый контакт") }

    private func row(_ id: String) -> some View {
        let c = contacts[id]
        let title = name(id)
        return HStack(spacing: 14) {
            Text(String(title.prefix(1)).uppercased()).font(.lk(18, .heavy)).foregroundStyle(Color.lkText2)
                .frame(width: 48, height: 48).background(Color.lkRaised, in: Circle())
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: title).font(.lk(16, .semibold)).lineLimit(1)
                if let u = c?.username { Text(verbatim: "@\(u)").font(.lk(13, .medium)).foregroundStyle(Color.lkMuted).lineLimit(1) }
            }
            Spacer(minLength: 6)
            Button { unblockTarget = id } label: {
                Text("Разблокировать").font(.lk(14, .bold)).foregroundStyle(Color.lkBg)
                    .padding(.horizontal, 14).frame(minHeight: 36)
                    .background(Color.lkAccent, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .frame(minHeight: 44)
            }
            .buttonStyle(LKPressStyle(scale: 0.94))
            .accessibilityLabel(trf("Разблокировать %@", title))
        }
        .padding(.horizontal, 14).padding(.vertical, 8)
        .transition(.asymmetric(insertion: .opacity, removal: .move(edge: .trailing).combined(with: .opacity)))
    }
}
