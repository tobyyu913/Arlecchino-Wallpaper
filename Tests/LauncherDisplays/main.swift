import AppKit
final class TestDelegate {
    var locked = false
    lazy var launcher = DesktopLauncher()
    func showPreferences() {}
}
let appDelegate = TestDelegate()
let application = NSApplication.shared
application.setActivationPolicy(.accessory)
let defaults = UserDefaults.standard
for key in ["launcherEnabled", "launcherInternalDisplays", "launcherExternalDisplays"] { defaults.removeObject(forKey: key) }
defaults.register(defaults: ["launcherEnabled": true, "launcherInternalDisplays": true, "launcherExternalDisplays": false])
for enabled in [false, true] {
    for builtIn in [false, true] {
        for internalDisplays in [false, true] {
            for externalDisplays in [false, true] {
                precondition(LauncherDisplayPolicy.allows(enabled: enabled, builtIn: builtIn, internalDisplays: internalDisplays, externalDisplays: externalDisplays) == (enabled && (builtIn ? internalDisplays : externalDisplays)))
            }
        }
    }
}
let launcher = DesktopLauncher(frontmostBundle: { "com.apple.Safari" })
func isBuiltIn(_ screen: NSScreen) -> Bool {
    let id = (screen.deviceDescription[NSDeviceDescriptionKey("NSScreenNumber")] as! NSNumber).uint32Value
    return CGDisplayIsBuiltin(id) != 0
}
launcher.rebuild()
precondition(launcher.windows.count == NSScreen.screens.filter(isBuiltIn).count)
for screen in NSScreen.screens { precondition(launcher.allows(screen) == isBuiltIn(screen)) }
for (internalEnabled, externalEnabled) in [(false,true),(true,true),(true,false),(false,false)] {
    defaults.set(internalEnabled, forKey: "launcherInternalDisplays")
    defaults.set(externalEnabled, forKey: "launcherExternalDisplays")
    launcher.rebuild()
    let allowed = NSScreen.screens.filter { isBuiltIn($0) ? internalEnabled : externalEnabled }
    precondition(launcher.windows.count == allowed.count)
    launcher.updateFrames()
    for screen in NSScreen.screens where !launcher.allows(screen) {
        launcher.reveal(on: screen)
        precondition(launcher.summonedWindow == nil)
    }
}
defaults.set(true, forKey: "launcherInternalDisplays")
defaults.set(true, forKey: "launcherExternalDisplays")
launcher.rebuild()
if let screen = NSScreen.screens.first {
    launcher.reveal(on: screen)
    precondition(launcher.summonedWindow != nil)
}
defaults.set(false, forKey: "launcherEnabled")
launcher.rebuild()
precondition(launcher.windows.isEmpty && launcher.summonedWindow == nil && !launcher.canSummon)
launcher.reveal(); launcher.toggle(); launcher.updateFrames()
precondition(launcher.windows.isEmpty && launcher.summonedWindow == nil)
for key in ["launcherEnabled", "launcherInternalDisplays", "launcherExternalDisplays"] { defaults.removeObject(forKey: key) }
print("PASS: all display-policy combinations; built-in-only default; selected-screen windows/frame updates; blocked-display summons; disabling closes desktop/panel and blocks hotkey reveal")
