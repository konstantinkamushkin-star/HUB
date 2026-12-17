//
//  ChatVoiceRecorder.swift
//  DiveHub
//
//  AAC/M4A voice notes for chat (parity with Android ChatVoiceRecorder).
//

import AVFoundation
import Combine
import Foundation

enum ChatVoiceError: LocalizedError {
    case microphoneDenied
    case recordingFailed

    var errorDescription: String? {
        switch self {
        case .microphoneDenied:
            return "ui_chat_microphone_permission_denied".localized
        case .recordingFailed:
            return "ui_chat_voice_recording_failed".localized
        }
    }
}

@MainActor
final class ChatVoiceRecorder: ObservableObject {
    @Published private(set) var isRecording = false

    private var recorder: AVAudioRecorder?
    private var fileURL: URL?

    func ensurePermission() async throws {
        let session = AVAudioSession.sharedInstance()
        switch session.recordPermission {
        case .granted:
            return
        case .denied:
            throw ChatVoiceError.microphoneDenied
        case .undetermined:
            let granted = await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in
                session.requestRecordPermission { cont.resume(returning: $0) }
            }
            if !granted {
                throw ChatVoiceError.microphoneDenied
            }
        @unknown default:
            throw ChatVoiceError.microphoneDenied
        }
    }

    /// Starts recording into a temp `.m4a` file. Returns `false` if already recording.
    @discardableResult
    func start() throws -> Bool {
        if recorder != nil { return false }
        try ensureSessionActive()
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("chat_voice_\(UUID().uuidString).m4a")
        let settings: [String: Any] = [
            AVFormatIDKey: Int(kAudioFormatMPEG4AAC),
            AVSampleRateKey: 44_100,
            AVNumberOfChannelsKey: 1,
            AVEncoderAudioQualityKey: AVAudioQuality.medium.rawValue,
        ]
        let r = try AVAudioRecorder(url: url, settings: settings)
        r.prepareToRecord()
        guard r.record() else {
            throw ChatVoiceError.recordingFailed
        }
        recorder = r
        fileURL = url
        isRecording = true
        return true
    }

    /// Stops recording and returns the file URL when non-empty.
    func stopAndReset() -> URL? {
        defer {
            recorder = nil
            fileURL = nil
            isRecording = false
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
        guard let recorder else { return nil }
        let url = fileURL
        recorder.stop()
        guard let url,
              FileManager.default.fileExists(atPath: url.path),
              (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0 > 0 else {
            try? url.map { try FileManager.default.removeItem(at: $0) }
            return nil
        }
        return url
    }

    func cancel() {
        recorder?.stop()
        recorder = nil
        if let fileURL {
            try? FileManager.default.removeItem(at: fileURL)
        }
        fileURL = nil
        isRecording = false
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private func ensureSessionActive() throws {
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetoothHFP])
        try session.setActive(true)
    }
}
