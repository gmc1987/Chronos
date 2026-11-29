import SwiftUI
import VisionKit

struct AssetStocktakeScannerView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let path: String
    @State private var asset: StocktakeAsset?
    @State private var token = ""
    @State private var result = "IN_USE"
    @State private var remark = ""
    @State private var error: String?
    @State private var busy = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if DataScannerViewController.isSupported && DataScannerViewController.isAvailable {
                    QRCodeScannerController(continuous: true) { code in Task { await identify(code) } }
                        .frame(minHeight: 220)
                } else {
                    ContentUnavailableView("当前设备无法扫码", systemImage: "qrcode.viewfinder",
                                           description: Text("请使用支持扫码的设备并允许相机权限。"))
                }
                if let error { Text(error).foregroundStyle(.red).padding(.horizontal) }
                if let asset {
                    Form {
                        Text("\(asset.assetCode) · \(asset.assetName)")
                        Picker("盘点结果", selection: $result) {
                            Text("在用").tag("IN_USE"); Text("损坏").tag("DAMAGED"); Text("其他").tag("OTHER")
                        }
                        TextField(result == "IN_USE" ? "备注（选填）" : "异常备注", text: $remark)
                        Button("保存并继续扫码") { Task { await save() } }.disabled(busy)
                    }.frame(minHeight: 225)
                } else {
                    Text(busy ? "正在识别…" : "请将资产二维码对准相机").padding()
                }
            }
            .navigationTitle("连续扫码盘点")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("结束扫码") { dismiss() } } }
        }
    }

    @MainActor private func identify(_ code: String) async {
        guard !busy && asset == nil else { return }
        busy = true
        defer { busy = false }
        do {
            let data = try await model.session.sendJSON(path + "/scan", body: .object(["qrToken": .string(code)]))
            asset = try JSONDecoder().decode(StocktakeAsset.self, from: JSONEncoder().encode(data))
            token = code
            result = "IN_USE"
            remark = ""
            error = nil
        } catch { self.error = error.localizedDescription }
    }

    @MainActor private func save() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            _ = try await model.session.sendJSON(path + "/observations", body: .object([
                "qrToken": .string(token), "result": .string(result), "remark": .string(remark)
            ]))
            asset = nil
            error = nil
        } catch { self.error = error.localizedDescription }
    }
}
