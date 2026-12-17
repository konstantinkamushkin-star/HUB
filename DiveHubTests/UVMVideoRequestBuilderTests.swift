//
//  UVMVideoRequestBuilderTests.swift
//  DiveHubTests
//

import XCTest
@testable import DiveHub

final class UVMVideoRequestBuilderTests: XCTestCase {
    func testProcessVideoURL_nestFacade() {
        let url = UVMVideoRequestBuilder.processVideoURL(
            baseURLString: "https://api.dive-hub.ru",
            engine: "ai2"
        )
        XCTAssertEqual(
            url?.absoluteString,
            "https://api.dive-hub.ru/api/v1/process/video/ai2?video_mode=fast&sample_frames=12&max_side=1280"
        )
    }

    func testProcessVideoURL_directUVM() {
        let url = UVMVideoRequestBuilder.processVideoURL(
            baseURLString: "http://127.0.0.1:8010",
            engine: "ai2"
        )
        XCTAssertEqual(
            url?.absoluteString,
            "http://127.0.0.1:8010/v1/process/video/ai2?video_mode=fast&sample_frames=12&max_side=1280"
        )
    }

    func testIsDirectHost() {
        XCTAssertTrue(UVMVideoRequestBuilder.isDirectUnderwaterVisionHost("http://10.0.0.5:8010"))
        XCTAssertFalse(UVMVideoRequestBuilder.isDirectUnderwaterVisionHost("https://api.dive-hub.ru"))
    }

    func testMultipartBodyContainsVideoPart() throws {
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("uvm_mp_test_\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: tmp, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tmp) }

        let video = tmp.appendingPathComponent("in.mp4")
        let payload = Data("fake-video-bytes".utf8)
        try payload.write(to: video)

        let body = tmp.appendingPathComponent("body.multipart")
        let boundary = "TestBoundary123"
        let contentType = try UVMVideoRequestBuilder.writeMultipartBody(
            videoFileURL: video,
            bodyURL: body,
            boundary: boundary
        )
        XCTAssertEqual(contentType, "multipart/form-data; boundary=\(boundary)")
        let text = try String(contentsOf: body, encoding: .utf8)
        XCTAssertTrue(text.contains("name=\"video\""))
        XCTAssertTrue(text.contains("filename=\"video.mp4\""))
        XCTAssertTrue(text.contains("fake-video-bytes"))
        XCTAssertTrue(text.hasPrefix("--\(boundary)"))
        XCTAssertTrue(text.contains("--\(boundary)--"))
    }

    func testIsMP4Sniff() {
        var good = Data([0, 0, 0, 0])
        good.append(contentsOf: "ftyp".utf8)
        good.append(contentsOf: [0, 0, 0, 0])
        XCTAssertTrue(UVMVideoRequestBuilder.isMP4(good))

        let bad = Data("notanmp4file!".utf8)
        XCTAssertFalse(UVMVideoRequestBuilder.isMP4(bad))
        XCTAssertFalse(UVMVideoRequestBuilder.isMP4(Data()))
    }

    func testSessionIdentifierStable() {
        XCTAssertEqual(UVMVideoRequestBuilder.sessionIdentifier, "ru.divehub.uvm.video")
    }
}
