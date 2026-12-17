//
//  PhotoEnhancementProcessor.swift
//  DiveHub
//

import UIKit

/// UVM server first. On-device Bech only if the cloud path fails.
nonisolated enum PhotoEnhancementProcessor {
    struct Result: Sendable {
        let jpeg: Data
        /// `offline` = on-device Bech; `server` = UVM / image-job / AI.
        let source: String
    }

    static func process(jpeg: Data) async throws -> Data {
        try await processResult(jpeg: jpeg).jpeg
    }

    static func processResult(jpeg: Data) async throws -> Result {
        let profile = await MainActor.run { NetworkService.cardLookProfile }
        do {
            let processed = try await NetworkService.shared.processPhotoUnderwaterVisionModule(
                imageJPEG: jpeg,
                engine: profile.engine,
                strength: profile.strength,
                mode: profile.mode
            )
            return Result(jpeg: processed, source: "server")
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            do {
                let imageId = try await NetworkService.shared.uploadImageForProcessing(jpegData: jpeg)
                let payload = await MainActor.run {
                    NetworkService.ImageProcessParamsPayload(
                        depth: 25,
                        strength: 50,
                        dehaze: 0,
                        clarity: 0,
                        temperature: 0,
                        auto_ai: false,
                        pipeline: "default"
                    )
                }
                let job = try await NetworkService.shared.createImageProcessJob(imageId: imageId, params: payload)
                let processed = try await NetworkService.shared.waitForImageProcessJob(jobId: job.job_id, maxWaitSeconds: 120)
                return Result(jpeg: processed, source: "server")
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                do {
                    let processed = try await NetworkService.shared.processUnderwaterPhotoWithAI(
                        imageData: jpeg,
                        depthMeters: 10,
                        strength: profile.strength ?? 0.7,
                        useAi: false,
                        pipeline: "default"
                    )
                    return Result(jpeg: processed, source: "server")
                } catch is CancellationError {
                    throw CancellationError()
                } catch {
                    let strength = profile.strength ?? BechUnderwaterColorCorrection.defaultStrength
                    let local = await Task.detached(priority: .userInitiated) { () -> Data? in
                        guard let processed = BechUnderwaterColorCorrection.processJPEG(jpeg, strength: strength) else {
                            return nil
                        }
                        return ProcessedMediaBranding.watermarkJPEG(processed)
                    }.value
                    if let local {
                        return Result(jpeg: local, source: "offline")
                    }
                    throw error
                }
            }
        }
    }

    static func jpegData(from image: UIImage, maxSide: CGFloat = 2048) -> Data? {
        CloudImageJPEGEncoder.jpegData(from: image, maxSide: maxSide)
    }

    static func jpegData(from imageData: Data, maxSide: CGFloat = 2048) -> Data? {
        CloudImageJPEGEncoder.jpegData(from: imageData, maxSide: maxSide)
    }
}
