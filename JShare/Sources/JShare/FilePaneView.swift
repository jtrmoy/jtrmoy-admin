import SwiftUI
import UniformTypeIdentifiers


enum PaneKind {
    case mac
    case phone

    var title: String {
        switch self {
        case .mac: return "Mac"
        case .phone: return "Phone"
        }
    }
}

struct FilePaneView: View {
    @EnvironmentObject private var model: AppModel
    let kind: PaneKind

    var body: some View {
        VStack(spacing: 0) {
            paneHeader
            breadcrumbs
            columnHeader
            Divider()
            list
        }
        .background(Color(nsColor: .controlBackgroundColor))
        .onDrop(of: dropTypes, isTargeted: nil, perform: handleDrop)
        .onTapGesture { model.focusedPane = kind == .mac ? .mac : .phone }
    }

    private var paneHeader: some View {
        HStack {
            Label(kind.title, systemImage: kind == .mac ? "laptopcomputer" : "smartphone")
                .font(.headline)
            Spacer()
            if kind == .mac {
                Button("Home") { model.goMacHome() }
                Button("Choose…") { model.chooseMacFolder() }
            } else {
                Button("Refresh") { model.refreshPhone() }
                    .disabled(!model.connectionState.isConnected)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
    }

    private var breadcrumbs: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 4) {
                ForEach(crumbs) { crumb in
                    Button(crumb.title) {
                        if kind == .mac {
                            model.goMac(crumb)
                        } else {
                            model.goPhone(crumb)
                        }
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(.primary)
                    if crumb.id != crumbs.last?.id {
                        Image(systemName: "chevron.right")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(.horizontal, 12)
            .padding(.bottom, 6)
        }
    }

    private var columnHeader: some View {
        HStack(spacing: 0) {
            headerButton("Name", column: .name)
                .frame(maxWidth: .infinity, alignment: .leading)
            headerButton("Size", column: .size)
                .frame(width: 90, alignment: .trailing)
            headerButton("Date", column: .date)
                .frame(width: 160, alignment: .trailing)
        }
        .font(.caption)
        .foregroundStyle(.secondary)
        .padding(.horizontal, 12)
        .padding(.vertical, 4)
    }

    private var list: some View {
        Group {
            if kind == .phone && !model.connectionState.isConnected {
                emptyPhone
            } else if items.isEmpty {
                VStack {
                    Spacer()
                    Text(kind == .mac ? "This folder is empty" : "This folder is empty")
                        .foregroundStyle(.secondary)
                    Spacer()
                }
            } else {
                List(selection: selection) {
                    ForEach(items) { item in
                        FileRow(item: item)
                            .tag(item.id)
                            .contentShape(Rectangle())
                            .simultaneousGesture(TapGesture(count: 2).onEnded {
                                if kind == .mac {
                                    model.openMac(item)
                                } else {
                                    model.openPhone(item)
                                }
                            })
                            .onDrag { dragProvider(for: item) }
                    }
                }
                .listStyle(.inset)
            }
        }
    }

    private var emptyPhone: some View {
        VStack(spacing: 10) {
            Spacer()
            Image(systemName: "cable.connector")
                .font(.system(size: 36))
                .foregroundStyle(.secondary)
            Text(model.statusMessage)
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
                .frame(maxWidth: 320)
            Text("Connect an Android phone over USB, unlock it, and choose File transfer.")
                .font(.caption)
                .foregroundStyle(.tertiary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: 340)
            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding()
    }

    private var items: [FileItem] {
        kind == .mac ? model.macItems : model.phoneItems
    }

    private var crumbs: [PathCrumb] {
        kind == .mac ? model.macCrumbs : model.phoneCrumbs
    }

    private var selection: Binding<Set<String>> {
        kind == .mac ? $model.macSelection : $model.phoneSelection
    }

    private var dropTypes: [UTType] {
        kind == .mac ? [.fileURL, .jshareMTPItems] : [.fileURL]
    }

    private func headerButton(_ title: String, column: SortColumn) -> some View {
        Button {
            if kind == .mac {
                model.sortMac(column)
            } else {
                model.sortPhone(column)
            }
        } label: {
            HStack(spacing: 4) {
                Text(title)
                if currentColumn == column {
                    Image(systemName: currentDirection == .ascending ? "chevron.up" : "chevron.down")
                }
            }
        }
        .buttonStyle(.plain)
    }

    private var currentColumn: SortColumn {
        kind == .mac ? model.macSortColumn : model.phoneSortColumn
    }

    private var currentDirection: SortDirection {
        kind == .mac ? model.macSortDirection : model.phoneSortDirection
    }

    private func handleDrop(_ providers: [NSItemProvider]) -> Bool {
        model.focusedPane = kind == .mac ? .mac : .phone
        if kind == .mac {
            return model.handleMacDrop(providers: providers)
        }
        return model.handlePhoneDrop(providers: providers)
    }

    private func dragProvider(for item: FileItem) -> NSItemProvider {
        if kind == .mac, let url = item.localURL {
            return NSItemProvider(object: url as NSURL)
        }
        let ids = model.phoneSelection.contains(item.id)
            ? model.phoneItems.filter { model.phoneSelection.contains($0.id) }.compactMap(\.objectID)
            : [item.objectID].compactMap { $0 }
        let provider = NSItemProvider()
        provider.registerDataRepresentation(forTypeIdentifier: UTType.jshareMTPItems.identifier, visibility: .all) { completion in
            let data = try? JSONEncoder().encode(ids)
            completion(data, nil)
            return nil
        }
        return provider
    }
}

private struct FileRow: View {
    let item: FileItem

    var body: some View {
        HStack(spacing: 0) {
            HStack(spacing: 8) {
                Image(systemName: item.isDirectory ? "folder.fill" : "doc")
                    .foregroundStyle(item.isDirectory ? Color.accentColor : Color.secondary)
                Text(item.name)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Text(item.isDirectory ? "—" : ByteFormat.string(for: item.size))
                .frame(width: 90, alignment: .trailing)
                .foregroundStyle(.secondary)
            Text(ByteFormat.dateString(item.modified))
                .frame(width: 160, alignment: .trailing)
                .foregroundStyle(.secondary)
        }
        .padding(.vertical, 2)
    }
}
