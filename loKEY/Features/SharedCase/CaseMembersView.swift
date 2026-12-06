import SwiftUI

/// Участники кейса: роли, статусы, отзыв доступа (владелец) или выход (участник).
struct CaseMembersView: View {
    let caseId: String
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var members: [SharedMember] = []
    @State private var loaded = false
    @State private var revokeTarget: SharedMember?
    @State private var confirmLeave = false
    @State private var note: String?
    @State private var rotated: KeyRotationHandoff?
    @State private var pendingRotation = false
    @State private var rotating = false

    private var me: SharedMember? { members.first { $0.isMe } }
    private var iAmOwner: Bool { me.map { SharedRolePolicy.canManage($0.role) } ?? true }

    var body: some View {
        VStack(spacing: 0) {
            LKTopBar(title: "Участники").padding(.horizontal, 20).padding(.top, 8)
            ScrollView {
                VStack(spacing: 10) {
                    if !loaded { LKSkeletonRows(count: 2, height: 70) }
                    ForEach(Array(members.enumerated()), id: \.element.id) { i, m in row(m).lkAppear(i) }
                    if let note { Text(note).font(.lk(13, .medium)).foregroundStyle(Color.lkWarn).padding(12).lkCard() }
                    Text("Отзыв доступа не стирает то, что человек уже видел или скопировал. Если вы отозвали доступ, лучше сменить ключ кейса.")
                        .font(.lk(12, .medium)).foregroundStyle(Color.lkMuted).padding(.top, 6)
                    if iAmOwner, pendingRotation {
                        Text("Смена ключа не завершена. Пока она не закончена, кейс не открывается. Нажмите «Продолжить», связь с интернетом должна быть включена.")
                            .font(.lk(13, .medium)).foregroundStyle(Color.lkWarn).padding(12).lkCard()
                    }
                    if iAmOwner, pendingRotation || members.contains(where: { $0.status == .revoked }) {
                        Button(pendingRotation ? "Продолжить смену ключа" : "Сменить ключ кейса") { Task { await rotate() } }
                            .buttonStyle(.lkSecondary).disabled(rotating)
                    }
                    if !iAmOwner {
                        Button("Выйти из кейса", role: .destructive) { confirmLeave = true }.buttonStyle(.lkSecondary).padding(.top, 8)
                    }
                }
                .padding(.horizontal, 20).padding(.vertical, 12)
            }
        }
        .lkScreen()
        .task { await reload() }
        .sheet(isPresented: Binding(get: { rotated != nil }, set: { if !$0 { rotated = nil } })) {
            if let r = rotated { RotationResultView(handoff: r) { rotated = nil } }
        }
        .confirmationDialog(trf("Отозвать доступ у «%@»?", revokeTarget?.name ?? ""), isPresented: Binding(get: { revokeTarget != nil }, set: { if !$0 { revokeTarget = nil } }), titleVisibility: .visible) {
            Button("Отозвать доступ", role: .destructive) { if let t = revokeTarget { Task { await revoke(t) } } }
            Button("Отмена", role: .cancel) {}
        } message: { Text("Человек не сможет открывать кейс дальше, но то, что он уже видел или скопировал, останется у него. Рекомендуем сменить ключ кейса.") }
        .confirmationDialog("Выйти из кейса?", isPresented: $confirmLeave, titleVisibility: .visible) {
            Button("Выйти", role: .destructive) { Task { await leave() } }
            Button("Отмена", role: .cancel) {}
        }
    }

    private func row(_ m: SharedMember) -> some View {
        HStack(spacing: 12) {
            SharedAvatar(name: m.name, tint: m.status == .revoked ? .lkMuted : .lkAccent)
            VStack(alignment: .leading, spacing: 4) {
                Text(m.name).font(.lk(16, .bold))
                HStack(spacing: 6) {
                    SharedRoleTag(role: m.role)
                    Text(m.status.title).font(.lk(12, .semibold)).foregroundStyle(m.status == .active ? Color.lkAccent : Color.lkMuted)
                }
            }
            Spacer()
            if iAmOwner, !m.isMe, m.role != .owner, m.status != .revoked {
                Button { revokeTarget = m } label: { Image(systemName: "person.badge.minus").foregroundStyle(Color.lkDanger).frame(width: 44, height: 44) }
                    .accessibilityLabel(trf("Отозвать доступ: %@", m.name))
            }
        }
        .padding(12).lkCard()
        .opacity(m.status == .revoked ? 0.6 : 1)
        .accessibilityElement(children: .combine)
    }

    private func reload() async {
        pendingRotation = await store.repo.hasPendingKeyRotation(caseID: caseId)
        let list = (try? await store.sharedCases.members(caseId: caseId)) ?? []
        withAnimation(reduceMotion ? nil : LKMotion.spring) { members = list; loaded = true }
    }
    private func revoke(_ m: SharedMember) async {
        do { try await store.sharedCases.revoke(caseId: caseId, userId: m.id); store.showToast("Доступ отозван"); await reload() }
        catch { store.showToast(error.localizedDescription, isError: true) }
        revokeTarget = nil
    }
    private func leave() async {
        do { try await store.sharedCases.leave(caseId: caseId); store.showToast("Вы вышли из кейса"); dismiss() }
        catch { store.showToast(error.localizedDescription, isError: true) }
    }
    private func rotate() async {
        rotating = true
        defer { rotating = false }
        do { rotated = try await store.sharedCases.rotateKeyAfterRevoke(caseId: caseId); note = nil }
        catch { note = error.localizedDescription }
        pendingRotation = await store.repo.hasPendingKeyRotation(caseID: caseId)
        await store.refreshCases()
    }
}

/// После смены ключа: новый ключ и 12 слов восстановления. Старые слова больше не работают, поэтому закрыть экран можно только
/// после явного подтверждения, что новые записаны.
private struct RotationResultView: View {
    let handoff: KeyRotationHandoff
    let onDone: () -> Void
    @State private var saved = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Ключ кейса сменён").font(.lk(22, .bold))
                Text("Файлы перешифрованы, оставшиеся участники получили новый ключ автоматически. Прежние слова восстановления и прежний ключ больше не работают. Запишите новые и храните отдельно от телефона.")
                    .font(.lk(14, .medium)).foregroundStyle(Color.lkMuted)
                Text("Слова восстановления").font(.lk(13, .bold)).foregroundStyle(Color.lkMuted)
                Text(handoff.recoveryWords.enumerated().map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n"))
                    .font(.lk(16, .semibold)).textSelection(.enabled).padding(12).lkCard()
                Text("Новый ключ").font(.lk(13, .bold)).foregroundStyle(Color.lkMuted)
                Text(handoff.keyString).font(.system(.body, design: .monospaced)).textSelection(.enabled).padding(12).lkCard()
                Toggle("Я записал(а) слова и ключ", isOn: $saved)
                Button("Готово") { onDone() }.buttonStyle(.lkSecondary).disabled(!saved)
            }
            .padding(20)
        }
        .lkScreen()
        .interactiveDismissDisabled(true)
    }
}
