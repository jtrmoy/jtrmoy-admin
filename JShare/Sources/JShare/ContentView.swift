import AppKit
import SwiftUI

struct ContentView: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        VStack(spacing: 0) {
            header
            Divider()
            statusBanner
            HSplitView {
                FilePaneView(kind: .mac)
                    .frame(minWidth: 360)
                FilePaneView(kind: .phone)
                    .frame(minWidth: 360)
            }
            Divider()
            transferBar
        }
        .background(Color(nsColor: .windowBackgroundColor))
        .alert("JShare", isPresented: Binding(
            get: { model.errorMessage != nil },
            set: { if !$0 { model.errorMessage = nil } }
        )) {
            Button("OK", role: .cancel) { model.errorMessage = nil }
        } message: {
            Text(model.errorMessage ?? "")
        }
        .sheet(item: $model.prompt) { prompt in
            NamePromptView(prompt: prompt)
                .environmentObject(model)
        }
        .alert("Delete", isPresented: Binding(
            get: { model.confirmDelete != nil },
            set: { if !$0 { model.confirmDelete = nil } }
        )) {
            Button("Cancel", role: .cancel) { model.confirmDelete = nil }
            Button("Delete", role: .destructive) {
                if let prompt = model.confirmDelete {
                    model.performDelete(prompt)
                }
            }
        } message: {
            Text(deleteMessage)
        }
        .onAppear { model.refreshAll() }
    }

    private var header: some View {
        HStack(spacing: 12) {
            Image(nsImage: NSApp.applicationIconImage)
                .resizable()
                .frame(width: 22, height: 22)
            Text("JShare")
                .font(.headline)
            Spacer()
            if !model.rawDevices.isEmpty {
                Picker("Device", selection: Binding(
                    get: { model.selectedDeviceID ?? model.rawDevices.first?.id ?? "" },
                    set: { model.selectDevice($0) }
                )) {
                    ForEach(model.rawDevices) { device in
                        Text(device.displayName).tag(device.id)
                    }
                }
                .frame(maxWidth: 240)
            }
            if !model.storages.isEmpty {
                Picker("Storage", selection: Binding(
                    get: { model.selectedStorageID ?? model.storages.first?.id ?? 0 },
                    set: { model.selectStorage($0) }
                )) {
                    ForEach(model.storages) { storage in
                        Text(storage.displayName).tag(storage.id)
                    }
                }
                .frame(maxWidth: 200)
            }
            Toggle("Hidden files", isOn: Binding(
                get: { model.showHidden },
                set: { _ in model.toggleHidden() }
            ))
            .toggleStyle(.checkbox)
            .accessibilityLabel("Hidden files")
            Button("Refresh") { model.refreshAll() }
                .accessibilityLabel("Refresh")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    private var statusBanner: some View {
        HStack(spacing: 8) {
            Circle()
                .fill(statusColor)
                .frame(width: 8, height: 8)
            Text(model.statusMessage)
                .font(.callout)
                .foregroundStyle(.secondary)
            Spacer()
            if model.isBusy {
                ProgressView()
                    .controlSize(.small)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(statusColor.opacity(0.08))
    }

    private var statusColor: Color {
        switch model.connectionState {
        case .connected:
            return .green
        case .noDevice:
            return .secondary
        case .androidNeedsFileTransfer, .phoneLockedOrNoStorage:
            return .orange
        case .deviceBusy, .error:
            return .red
        }
    }

    private var transferBar: some View {
        HStack(spacing: 12) {
            Button("To Phone") { model.copyMacSelectionToPhone() }
                .disabled(!model.canCopyToPhone)
            Button("To Mac") { model.copyPhoneSelectionToMac() }
                .disabled(!model.canCopyToMac)
            Button("New Folder") { model.requestNewFolder() }
            Button("Rename") { model.requestRename() }
            Button("Delete") { model.requestDelete() }
            Spacer()
            if let transfer = model.transfer {
                VStack(alignment: .trailing, spacing: 4) {
                    Text("\(transfer.isUpload ? "Copying to phone" : "Copying to Mac"): \(transfer.fileName)")
                        .font(.caption)
                        .lineLimit(1)
                    ProgressView(value: transfer.fraction)
                        .frame(width: 220)
                }
                Button("Cancel") { model.cancelTransfer() }
            } else if let storage = model.selectedStorage {
                Text("\(ByteFormat.string(for: storage.freeBytes)) free of \(ByteFormat.string(for: storage.maxCapacity))")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    private var deleteMessage: String {
        guard let prompt = model.confirmDelete else { return "" }
        if prompt.names.count == 1 {
            return "Delete “\(prompt.names[0])”? This cannot be undone."
        }
        return "Delete \(prompt.names.count) items? This cannot be undone."
    }
}

private struct NamePromptView: View {
    @EnvironmentObject private var model: AppModel
    @State var prompt: NamePrompt

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(prompt.title)
                .font(.headline)
            TextField(prompt.placeholder, text: $prompt.value)
                .textFieldStyle(.roundedBorder)
                .frame(width: 280)
            HStack {
                Spacer()
                Button("Cancel") { model.prompt = nil }
                Button("OK") { model.applyPrompt(prompt) }
                    .keyboardShortcut(.defaultAction)
            }
        }
        .padding(20)
    }
}
