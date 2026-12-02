import UIKit
import Vision

struct AssetLabelRecognition {
    var serialNumber = ""
    var brand = ""
    var modelName = ""
    var specification = ""

    var hasValue: Bool {
        !serialNumber.isEmpty || !brand.isEmpty || !modelName.isEmpty || !specification.isEmpty
    }
}

enum AssetLabelRecognitionService {
    static func recognize(in image: UIImage) async throws -> AssetLabelRecognition {
        guard let cgImage = image.cgImage else {
            throw AssetLabelRecognitionError.invalidImage
        }
        let text = try await text(in: cgImage)
        return AssetLabelRecognitionParser.parse(text)
    }

    private static func text(in image: CGImage) async throws -> String {
        try await withCheckedThrowingContinuation { continuation in
            let request = VNRecognizeTextRequest { request, error in
                if let error {
                    continuation.resume(throwing: error)
                    return
                }
                let lines = (request.results as? [VNRecognizedTextObservation] ?? [])
                    .compactMap { $0.topCandidates(1).first?.string }
                continuation.resume(returning: lines.joined(separator: "\n"))
            }
            request.recognitionLevel = .accurate
            request.usesLanguageCorrection = false
            request.recognitionLanguages = ["zh-Hans", "en-US"]
            DispatchQueue.global(qos: .userInitiated).async {
                do {
                    try VNImageRequestHandler(cgImage: image, options: [:]).perform([request])
                } catch {
                    continuation.resume(throwing: error)
                }
            }
        }
    }
}

private enum AssetLabelRecognitionError: LocalizedError {
    case invalidImage

    var errorDescription: String? { "无法识别当前照片" }
}

private enum AssetLabelRecognitionParser {
    static func parse(_ text: String) -> AssetLabelRecognition {
        AssetLabelRecognition(
            serialNumber: value(in: text, labels: ["S\\.?N\\.?", "SERIAL(?:\\s*(?:NO|NUMBER))?", "序列号"]),
            brand: value(in: text, labels: ["BRAND", "品牌"]),
            modelName: value(in: text, labels: ["MODEL(?:\\s*(?:NO|NUMBER))?", "型号"]),
            specification: value(in: text, labels: ["SPEC(?:IFICATION)?", "规格", "配置"])
        )
    }

    private static func value(in text: String, labels: [String]) -> String {
        let pattern = "(?im)(?:" + labels.joined(separator: "|") + ")\\s*[:：#]?\\s*([^\\r\\n]{1,120})"
        guard let expression = try? NSRegularExpression(pattern: pattern),
              let match = expression.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              let range = Range(match.range(at: 1), in: text) else {
            return ""
        }
        return String(text[range]).trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
