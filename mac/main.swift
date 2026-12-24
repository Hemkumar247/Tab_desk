import Cocoa
import Darwin

/// Dock app for the TabDesk checkout in Downloads. The switch starts and stops
/// server.py. The tablet already treats a dead server as "Not reachable".
let root = "/Users/hemkumar/Downloads/tabdesk"
let python = root + "/venv/bin/python"
let server = root + "/server.py"
let logURL = URL(fileURLWithPath: root + "/tabdesk.log")

/// Details the installed tablet drops when the server sends them empty.
/// The clock, Agents, system, files, and music cards stay on the screen.
let showItems: [(key: String, title: String, detail: String)] = [
    ("weather", "Weather", "Temperature and sky"),
    ("calendar", "Calendar", "Today’s events"),
    ("now", "Now playing", "The track on this Mac"),
    ("shortcuts", "Shortcuts", "Buttons saved on this Mac"),
    ("grok", "Grok session", "This chat, on the Agents card"),
    ("files", "Recent files", "Names on the Files card"),
    ("finished", "Finished work", "Other lines on the Agents card"),
]

let delegate = DockApp()
let app = NSApplication.shared
app.delegate = delegate
app.setActivationPolicy(.regular)
app.run()

final class DockApp: NSObject, NSApplicationDelegate {
    let window = NSWindow(
        contentRect: NSRect(x: 0, y: 0, width: 460, height: 640),
        styleMask: [.titled, .closable, .miniaturizable],
        backing: .buffered,
        defer: false)
    let toggle = NSSwitch()
    let stateLabel = NSTextField(labelWithString: "Checking")
    let detail = NSTextField(wrappingLabelWithString: "The tablet shows the same words: Connected, or Not reachable.")
    var showSwitches: [NSSwitch] = []
    var currentShow: [String: Bool] = [:]
    var showGen = 0
    var painting = false
    var paintingShow = false
    var working = false
    var serverWasUp = false

    func applicationDidFinishLaunching(_ notification: Notification) {
        window.title = "TabDesk"
        window.isReleasedWhenClosed = false
        let content = NSView(frame: window.contentView!.bounds)
        content.autoresizingMask = [.width, .height]
        window.contentView = content

        let title = NSTextField(labelWithString: "This Mac")
        title.font = .systemFont(ofSize: 22, weight: .semibold)
        title.frame = NSRect(x: 28, y: 586, width: 300, height: 30)

        stateLabel.font = .systemFont(ofSize: 15, weight: .medium)
        stateLabel.frame = NSRect(x: 28, y: 558, width: 300, height: 22)

        detail.font = .systemFont(ofSize: 13)
        detail.textColor = .secondaryLabelColor
        detail.frame = NSRect(x: 28, y: 508, width: 404, height: 44)

        toggle.frame = NSRect(x: 384, y: 574, width: 48, height: 28)
        toggle.target = self
        toggle.action = #selector(flipped(_:))

        let hint = NSTextField(labelWithString: "Quit leaves the switch as it is.")
        hint.font = .systemFont(ofSize: 12)
        hint.textColor = .tertiaryLabelColor
        hint.frame = NSRect(x: 28, y: 24, width: 400, height: 18)

        let section = NSTextField(labelWithString: "Show on the tablet")
        section.font = .systemFont(ofSize: 18, weight: .semibold)
        section.frame = NSRect(x: 28, y: 468, width: 400, height: 26)

        let note = NSTextField(wrappingLabelWithString: "The clock, Agents, system, files, and music cards stay. These switches turn the details on those cards on and off.")
        note.font = .systemFont(ofSize: 13)
        note.textColor = .secondaryLabelColor
        note.frame = NSRect(x: 28, y: 408, width: 404, height: 52)

        content.addSubview(title)
        content.addSubview(stateLabel)
        content.addSubview(detail)
        content.addSubview(toggle)
        content.addSubview(section)
        content.addSubview(note)
        content.addSubview(hint)

        var y: CGFloat = 360
        for (i, item) in showItems.enumerated() {
            let name = NSTextField(labelWithString: item.title)
            name.font = .systemFont(ofSize: 15, weight: .medium)
            name.frame = NSRect(x: 28, y: y + 16, width: 300, height: 20)
            let sub = NSTextField(labelWithString: item.detail)
            sub.font = .systemFont(ofSize: 12)
            sub.textColor = .secondaryLabelColor
            sub.frame = NSRect(x: 28, y: y, width: 300, height: 16)
            let sw = NSSwitch()
            sw.frame = NSRect(x: 384, y: y + 6, width: 48, height: 28)
            sw.tag = i
            sw.state = .on
            sw.target = self
            sw.action = #selector(showFlipped(_:))
            showSwitches.append(sw)
            currentShow[item.key] = true
            content.addSubview(name)
            content.addSubview(sub)
            content.addSubview(sw)
            y -= 46
        }

        paintShow(readShowFile())
        window.center()
        window.makeKeyAndOrderFront(nil)
        app.activate(ignoringOtherApps: true)
        refresh()
        Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in self?.refresh() }
    }

    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        if !flag { window.makeKeyAndOrderFront(nil) }
        return true
    }

    @objc func flipped(_ sender: NSSwitch) {
        if painting || working { return }
        let turnOn = sender.state == .on
        working = true
        paint(on: turnOn, text: turnOn ? "Starting" : "Stopping")
        DispatchQueue.global(qos: .userInitiated).async {
            let ok = turnOn ? self.startServer() : self.stopServer()
            DispatchQueue.main.async {
                self.working = false
                if !ok { self.refresh() }
                else { self.paint(on: self.listening(), text: nil) }
            }
        }
    }

    func refresh() {
        if working { return }
        let on = listening()
        if on && !serverWasUp { loadShowFromServer() }
        serverWasUp = on
        paint(on: on, text: nil)
    }

    @objc func showFlipped(_ sender: NSSwitch) {
        if paintingShow { return }
        guard sender.tag >= 0 && sender.tag < showItems.count else { return }
        let key = showItems[sender.tag].key
        currentShow[key] = sender.state == .on
        showGen += 1
        saveShow(currentShow)
    }

    func paintShow(_ flags: [String: Bool]) {
        paintingShow = true
        for (i, item) in showItems.enumerated() {
            showSwitches[i].state = (flags[item.key] ?? true) ? .on : .off
            currentShow[item.key] = flags[item.key] ?? true
        }
        paintingShow = false
    }

    func configURL() -> URL { URL(fileURLWithPath: root + "/config.json") }

    func readShowFile() -> [String: Bool] {
        guard let data = try? Data(contentsOf: configURL()),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let extras = obj["extras"] as? [String: Any],
              let show = extras["show"] as? [String: Bool] else { return currentShow }
        var flags: [String: Bool] = [:]
        for item in showItems { flags[item.key] = show[item.key] ?? true }
        return flags
    }

    func writeShowFile(_ flags: [String: Bool]) {
        let url = configURL()
        guard let data = try? Data(contentsOf: url),
              var obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return }
        let mode = (try? FileManager.default.attributesOfItem(atPath: url.path)[.posixPermissions] as? NSNumber)?.uint16Value ?? 0o600
        var extras = obj["extras"] as? [String: Any] ?? [:]
        var show = extras["show"] as? [String: Any] ?? [:]
        for item in showItems { show[item.key] = flags[item.key] ?? true }
        extras["show"] = show
        obj["extras"] = extras
        guard let out = try? JSONSerialization.data(withJSONObject: obj, options: [.prettyPrinted, .sortedKeys]) else { return }
        try? out.write(to: url, options: .atomic)
        try? FileManager.default.setAttributes([.posixPermissions: NSNumber(value: mode)], ofItemAtPath: url.path)
    }

    func saveShow(_ flags: [String: Bool]) {
        if listening() { postShow(flags) } else { writeShowFile(flags) }
    }

    func loadShowFromServer() {
        let gen = showGen
        var req = URLRequest(url: URL(string: "http://127.0.0.1:8765/api/show")!)
        req.timeoutInterval = 2
        URLSession.shared.dataTask(with: req) { data, response, _ in
            guard gen == self.showGen,
                  let http = response as? HTTPURLResponse, http.statusCode == 200,
                  let data = data,
                  let flags = try? JSONSerialization.jsonObject(with: data) as? [String: Bool] else { return }
            DispatchQueue.main.async {
                guard gen == self.showGen else { return }
                self.paintShow(flags)
            }
        }.resume()
    }

    func postShow(_ flags: [String: Bool]) {
        var body: [String: Bool] = [:]
        for item in showItems { body[item.key] = flags[item.key] ?? true }
        guard let data = try? JSONSerialization.data(withJSONObject: body) else { return }
        var req = URLRequest(url: URL(string: "http://127.0.0.1:8765/api/show")!)
        req.httpMethod = "POST"
        req.timeoutInterval = 3
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("1", forHTTPHeaderField: "X-TabDesk")
        req.httpBody = data
        let gen = showGen
        URLSession.shared.dataTask(with: req) { data, response, _ in
            let ok = (response as? HTTPURLResponse)?.statusCode == 200
            DispatchQueue.main.async {
                if ok { return }
                guard gen == self.showGen else { return }
                self.paintShow(self.readShowFile())
            }
        }.resume()
    }

    func paint(on: Bool, text: String?) {
        painting = true
        toggle.state = on ? .on : .off
        painting = false
        toggle.isEnabled = !working
        let word = text ?? (on ? "Connected" : "Not reachable")
        stateLabel.stringValue = word
        stateLabel.textColor = on ? NSColor(calibratedRed: 0.12, green: 0.48, blue: 0.28, alpha: 1) : .secondaryLabelColor
    }

    func listening() -> Bool {
        let fd = socket(AF_INET, SOCK_STREAM, 0)
        if fd < 0 { return false }
        defer { close(fd) }
        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = UInt16(8765).bigEndian
        addr.sin_addr.s_addr = inet_addr("127.0.0.1")
        var one: Int32 = 1
        _ = setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, &one, socklen_t(MemoryLayout<Int32>.size))
        var tv = timeval(tv_sec: 0, tv_usec: 200_000)
        _ = setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
        return withUnsafePointer(to: &addr) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                connect(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) == 0
            }
        }
    }

    func startServer() -> Bool {
        if listening() { return true }
        guard FileManager.default.isExecutableFile(atPath: python) else { return false }
        let out = (try? FileHandle(forWritingTo: logURL)) ?? {
            FileManager.default.createFile(atPath: logURL.path, contents: nil)
            return try? FileHandle(forWritingTo: logURL)
        }()
        out?.seekToEndOfFile()
        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: "/usr/bin/nohup")
        proc.arguments = [python, server]
        proc.currentDirectoryURL = URL(fileURLWithPath: root)
        proc.standardOutput = out
        proc.standardError = out
        do { try proc.run() } catch { return false }
        for _ in 0..<40 {
            if listening() { return true }
            usleep(250_000)
        }
        return listening()
    }

    func stopServer() -> Bool {
        let pids = listeners()
        if pids.isEmpty { return !listening() }
        for pid in pids { kill(pid, SIGTERM) }
        for _ in 0..<20 {
            if !listening() { return true }
            usleep(150_000)
        }
        for pid in listeners() { kill(pid, SIGKILL) }
        usleep(200_000)
        return !listening()
    }

    /// Processes listening on port 8765 whose command is this project's server.
    func listeners() -> [pid_t] {
        let task = Process()
        let pipe = Pipe()
        task.executableURL = URL(fileURLWithPath: "/usr/sbin/lsof")
        task.arguments = ["-nP", "-iTCP:8765", "-sTCP:LISTEN", "-t"]
        task.standardOutput = pipe
        task.standardError = Pipe()
        do { try task.run() } catch { return [] }
        task.waitUntilExit()
        let data = pipe.fileHandleForReading.readDataToEndOfFile()
        let text = String(data: data, encoding: .utf8) ?? ""
        return text.split(whereSeparator: { $0.isNewline }).compactMap { line in
            guard let pid = pid_t(line) else { return nil }
            return command(of: pid).contains("server.py") ? pid : nil
        }
    }

    func command(of pid: pid_t) -> String {
        let task = Process()
        let pipe = Pipe()
        task.executableURL = URL(fileURLWithPath: "/bin/ps")
        task.arguments = ["-p", String(pid), "-o", "command="]
        task.standardOutput = pipe
        task.standardError = Pipe()
        do { try task.run() } catch { return "" }
        task.waitUntilExit()
        let data = pipe.fileHandleForReading.readDataToEndOfFile()
        return String(data: data, encoding: .utf8) ?? ""
    }
}
