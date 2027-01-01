import SwiftUI

@main
struct JShareApp: App {
    @StateObject private var model = AppModel()

    var body: some Scene {
        WindowGroup("JShare") {
            ContentView()
                .environmentObject(model)
                .frame(minWidth: 980, minHeight: 620)
        }
        .defaultSize(width: 1180, height: 740)
        .commands {
            CommandGroup(replacing: .newItem) {}
            CommandMenu("Device") {
                Button("Refresh") { model.refreshAll() }
                    .keyboardShortcut("r", modifiers: [.command])
                Button("Copy to Phone") { model.copyMacSelectionToPhone() }
                    .keyboardShortcut("]", modifiers: [.command])
                    .disabled(!model.canCopyToPhone)
                Button("Copy to Mac") { model.copyPhoneSelectionToMac() }
                    .keyboardShortcut("[", modifiers: [.command])
                    .disabled(!model.canCopyToMac)
                Divider()
                Button("Copy debug log") { model.copyDebugLog() }
            }
            CommandMenu("Go") {
                Button("Home") { model.goMacHome() }
                    .keyboardShortcut("h", modifiers: [.command, .shift])
                Button("Enclosing Folder") { model.goUpFocusedPane() }
                    .keyboardShortcut(.upArrow, modifiers: [.command])
                Button("Open Selected Folder") { model.openSelectedFolder() }
                    .keyboardShortcut(.return, modifiers: [])
            }
        }
    }
}
