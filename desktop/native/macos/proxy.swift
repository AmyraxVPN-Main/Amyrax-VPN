import Foundation
import Security
import SystemConfiguration

typealias Settings = [String: Any]
let name = "Amyrax VPN" as CFString
let protocols = ["HTTP", "HTTPS"]
let automatic = ["ProxyAutoConfigEnable", "ProxyAutoDiscoveryEnable", "SOCKSEnable"]

func primaryService() -> String? {
    for family in ["IPv4", "IPv6"] {
        let key = "State:/Network/Global/\(family)" as CFString
        if let state = SCDynamicStoreCopyValue(nil, key) as? Settings,
           let service = state["PrimaryService"] as? String { return service }
    }
    return nil
}

func leading(_ original: Settings, to port: Int) -> Settings {
    var next = original
    for scheme in protocols {
        next[scheme + "Enable"] = 1
        next[scheme + "Proxy"] = "127.0.0.1"
        next[scheme + "Port"] = port
    }
    for key in automatic { next[key] = 0 }
    return next
}

func restored(_ current: Settings, original: Settings, port: Int) -> Settings {
    var next = current
    for scheme in protocols {
        // Leave another program's replacement proxy alone.
        guard current[scheme + "Proxy"] as? String == "127.0.0.1",
              current[scheme + "Port"] as? Int == port else { continue }
        for suffix in ["Enable", "Proxy", "Port"] {
            let key = scheme + suffix
            next[key] = original[key]
        }
    }
    for key in automatic where current[key] as? Int == 0 { next[key] = original[key] }
    return next
}

enum Problem: Error { case preferences, service, backup, apply, changed }

func change(_ prefs: SCPreferences, service: String, edit: (Settings) throws -> Settings) throws {
    SCPreferencesSynchronize(prefs)
    guard SCPreferencesLock(prefs, true) else { throw Problem.preferences }
    defer { SCPreferencesUnlock(prefs) }
    guard let network = SCNetworkServiceCopy(prefs, service as CFString),
          let proxy = SCNetworkServiceCopyProtocol(network, kSCNetworkProtocolTypeProxies)
    else { throw Problem.service }
    let before = SCNetworkProtocolGetConfiguration(proxy) as? Settings ?? [:]
    let after = try edit(before)
    if NSDictionary(dictionary: before).isEqual(to: after) { return }
    guard SCNetworkProtocolSetConfiguration(proxy, after as CFDictionary),
          SCPreferencesCommitChanges(prefs), SCPreferencesApplyChanges(prefs) else { throw Problem.apply }
}

func recover(_ prefs: SCPreferences, backup: URL) throws {
    guard FileManager.default.fileExists(atPath: backup.path) else { return }
    let saved = try PropertyListSerialization.propertyList(from: Data(contentsOf: backup), format: nil) as? Settings
    guard let service = saved?["service"] as? String, let port = saved?["port"] as? Int,
          let original = saved?["original"] as? Settings else { throw Problem.backup }
    try change(prefs, service: service) { restored($0, original: original, port: port) }
    try FileManager.default.removeItem(at: backup)
}

func run() throws {
    let args = CommandLine.arguments
    guard args.count == 2 || args.count == 3 else { throw Problem.preferences }
    let backup = URL(fileURLWithPath: args[1])
    var auth: AuthorizationRef?
    guard AuthorizationCreate(nil, nil, [], &auth) == errAuthorizationSuccess, let auth else { throw Problem.preferences }
    defer { AuthorizationFree(auth, []) }
    guard let prefs = SCPreferencesCreateWithAuthorization(nil, name, nil, auth) else { throw Problem.preferences }
    try recover(prefs, backup: backup)
    guard args.count == 3 else { return }
    guard let port = Int(args[2]), (1...65535).contains(port), let service = primaryService() else { throw Problem.service }
    do {
        try change(prefs, service: service) { original in
            let saved: Settings = ["service": service, "port": port, "original": original]
            let data = try PropertyListSerialization.data(fromPropertyList: saved, format: .binary, options: 0)
            try data.write(to: backup, options: .atomic)
            return leading(original, to: port)
        }
        print("ready")
        fflush(stdout)
        var input = pollfd(fd: STDIN_FILENO, events: Int16(POLLIN), revents: 0)
        while poll(&input, 1, 3000) == 0 {
            let current = SCDynamicStoreCopyProxies(nil) as? Settings ?? [:]
            guard primaryService() == service, protocols.allSatisfy({
                current[$0 + "Enable"] as? Int == 1 && current[$0 + "Proxy"] as? String == "127.0.0.1" &&
                    current[$0 + "Port"] as? Int == port
            }) else { throw Problem.changed }
        }
    } catch {
        try recover(prefs, backup: backup)
        throw error
    }
    try recover(prefs, backup: backup)
}

if CommandLine.arguments.dropFirst().first == "--self-test" {
    let before: Settings = ["HTTPEnable": 0, "HTTPProxy": "cached", "SOCKSEnable": 1, "ExceptionsList": ["localhost"]]
    var active = leading(before, to: 18190)
    precondition(NSDictionary(dictionary: before).isEqual(to: restored(active, original: before, port: 18190)))
    active["HTTPSProxy"] = "changed"
    precondition(restored(active, original: before, port: 18190)["HTTPSProxy"] as? String == "changed")
    print(primaryService() == nil ? "Offline" : "Found the primary network service")
} else {
    signal(SIGPIPE, SIG_IGN)
    umask(0o077)
    do { try run() } catch {
        fputs("macOS proxy: \(error)\n", stderr)
        exit(1)
    }
}
