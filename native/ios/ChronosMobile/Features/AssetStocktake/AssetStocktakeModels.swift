import Foundation

let stocktakeEndpoint = "/portal/facility/asset-stocktakes/groups"

func stocktakePage(_ path: String, page: Int, keyword: String, status: String = "") -> String {
    var components = URLComponents()
    components.path = path
    components.queryItems = [
        URLQueryItem(name: "page", value: String(page)), URLQueryItem(name: "size", value: "10"),
        URLQueryItem(name: "keyword", value: keyword), URLQueryItem(name: "status", value: status)
    ]
    return components.string ?? path
}

struct StocktakePage<T: Decodable>: Decodable {
    let content: [T]
    let totalPages: Int
}

struct StocktakeGroup: Decodable, Identifiable {
    let id, title, status: String
    let departmentName, location, lastOpinion: String?
    let attempt, counted, itemCount: Int

    enum CodingKeys: String, CodingKey {
        case id, title, status, location, attempt, counted
        case itemCount = "item_count", departmentName = "department_name", lastOpinion = "last_opinion"
    }

    var canRecord: Bool { status == "COUNTING" || status == "RECOUNT" }
    var statusLabel: String { StocktakeLabels.group[status] ?? status }
}

struct StocktakeAsset: Decodable, Identifiable {
    let assetID, assetCode, assetName: String
    let result, remark: String?
    var id: String { assetID }

    enum CodingKeys: String, CodingKey {
        case assetID = "asset_id", assetCode = "asset_code", assetName = "asset_name", result, remark
    }
}

enum StocktakeLabels {
    static let group = ["OPEN": "待领取", "COUNTING": "盘点中", "REVIEW": "待复核", "RECOUNT": "待重盘", "APPROVED": "已通过"]
    static let result = ["IN_USE": "在用", "DAMAGED": "损坏", "OTHER": "其他", "MISSING": "未找到", "PENDING": "未盘点"]
}
