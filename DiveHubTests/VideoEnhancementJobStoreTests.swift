//
//  VideoEnhancementJobStoreTests.swift
//  DiveHubTests
//

import XCTest
@testable import DiveHub

final class VideoEnhancementJobStoreTests: XCTestCase {
    private var store: VideoEnhancementJobStore!
    private var jobId: String!

    override func setUp() {
        super.setUp()
        store = VideoEnhancementJobStore.shared
        jobId = UUID().uuidString
    }

    override func tearDown() {
        let job = VideoEnhancementJob(
            id: jobId,
            state: .failed,
            createdAt: Date(),
            completedAt: Date(),
            sourceFilename: "source_\(jobId!).mp4",
            uploadFilename: "upload_\(jobId!).mp4",
            resultFilename: "result_\(jobId!).mp4",
            engine: "ai2",
            durationSeconds: 10,
            bgTaskId: nil,
            resultEntryId: nil,
            processingSource: nil,
            errorMessage: nil,
            progressFraction: 0,
            progressETA: 0
        )
        store.deleteArtifacts(for: job, keepResult: false)
        super.tearDown()
    }

    func testCopySourceAndMultipartRoundTrip() throws {
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("src_\(jobId!).mp4")
        let bytes = Data("hello-video".utf8)
        try bytes.write(to: tmp)
        defer { try? FileManager.default.removeItem(at: tmp) }

        let sourceName = try store.copySource(from: tmp, jobId: jobId)
        XCTAssertEqual(sourceName, "source_\(jobId!).mp4")
        let copied = try Data(contentsOf: store.url(for: sourceName))
        XCTAssertEqual(copied, bytes)

        let multipart = try store.writeMultipartBody(from: store.url(for: sourceName), jobId: jobId)
        XCTAssertTrue(multipart.contentType.contains("multipart/form-data"))
        let bodyData = try Data(contentsOf: store.url(for: multipart.filename))
        XCTAssertTrue(bodyData.count > bytes.count)
    }

    func testJobsPersistEncodeDecode() throws {
        let jobs = [
            VideoEnhancementJob(
                id: "a",
                state: .uploading,
                createdAt: Date(timeIntervalSince1970: 1000),
                completedAt: nil,
                sourceFilename: "source_a.mp4",
                uploadFilename: "upload_a.mp4",
                resultFilename: nil,
                engine: "ai2",
                durationSeconds: 12.5,
                bgTaskId: 7,
                resultEntryId: nil,
                processingSource: nil,
                errorMessage: nil,
                progressFraction: 0.4,
                progressETA: 30
            ),
        ]
        let data = try JSONEncoder().encode(jobs)
        let decoded = try JSONDecoder().decode([VideoEnhancementJob].self, from: data)
        XCTAssertEqual(decoded.count, 1)
        XCTAssertEqual(decoded[0].id, "a")
        XCTAssertEqual(decoded[0].state, .uploading)
        XCTAssertEqual(decoded[0].bgTaskId, 7)
        XCTAssertEqual(decoded[0].durationSeconds, 12.5, accuracy: 0.01)
    }
}
