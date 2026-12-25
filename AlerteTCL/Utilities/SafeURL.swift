//
//  SafeURL.swift
//  AlerteTCL
//
//  Replaces `URL(string: "…")!` force-unwraps. Use only for addresses the application itself writes.
//

import Foundation

extension URL {
    /// Constructs a URL from an address of the shared module. Traps only in debug builds
    /// so a typo is caught early; in release falls back to `about:blank`
    /// to avoid shipping a crash.
    static func trusted(_ string: String) -> URL {
        if let url = URL(string: string) {
            return url
        }
        #if DEBUG
        preconditionFailure("Invalid trusted URL: \(string)")
        #else
        return URL(string: "about:blank")!
        #endif
    }
}
