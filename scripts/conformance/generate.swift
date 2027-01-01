// Copyright (c) 2026 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT
//
//
// Runs cases.js against a real i18next, inside JavaScriptCore (no Node needed), and writes the answers as the JSON
// file the conformance tests read. Taken from i18next-swift.
//
//   swift scripts/conformance/generate.swift <i18next.js> core/src/test/resources/conformance/core.json
//
// The fixtures were recorded with i18next 27.2.2: https://cdn.jsdelivr.net/npm/i18next@27.2.2/dist/umd/i18next.js
// Recorded in UTC, whatever the zone of the machine that runs it. macOS only (JavaScriptCore).

import Foundation
import JavaScriptCore

let arguments = CommandLine.arguments
guard (3...5).contains(arguments.count) else {
    FileHandle.standardError.write(Data("usage: generate.swift <i18next.js> <output.json> [cases file] [plugin.js]\n".utf8))
    exit(2)
}
let (bundlePath, outputPath) = (arguments[1], arguments[2])
let casesName = arguments.count > 3 ? arguments[3] : "cases.js"
let pluginPath = arguments.count > 4 ? arguments[4] : nil

let directory = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
func read(_ path: String) -> String {
    guard let text = try? String(contentsOfFile: path, encoding: .utf8) else {
        FileHandle.standardError.write(Data("cannot read \(path)\n".utf8))
        exit(1)
    }
    return text
}

setenv("TZ", "UTC", 1)  // before JavaScriptCore reads it
let context = JSContext()!
context.exceptionHandler = { _, exception in
    FileHandle.standardError.write(Data("JS error: \(exception?.toString() ?? "?")\n".utf8))
    exit(1)
}
context.evaluateScript("var console = { log() {}, warn() {}, error() {}, info() {}, debug() {} };")
context.evaluateScript(read(bundlePath))  // the bundle sets `globalThis.i18next`
if let pluginPath { context.evaluateScript(read(pluginPath)) }  // `globalThis.i18nextICU`
context.evaluateScript(read(directory.appendingPathComponent("harness.js").path))
context.evaluateScript(read(directory.appendingPathComponent(casesName).path))

guard let json = context.evaluateScript("JSON.stringify(__run())")?.toString() else { exit(1) }
try! (json + "\n").write(toFile: outputPath, atomically: true, encoding: .utf8)
print("wrote \(outputPath)")
