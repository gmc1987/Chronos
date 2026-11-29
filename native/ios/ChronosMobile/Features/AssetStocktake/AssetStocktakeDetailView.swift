import SwiftUI

struct AssetStocktakeDetailView: View {
    @EnvironmentObject private var model: AppModel
    @State var group: StocktakeGroup
    @State private var items: [StocktakeAsset] = []
    @State private var error: String?
    @State private var keyword = ""
    @State private var onlyPending = false
    @State private var page = 0
    @State private var pages = 0
    @State private var busy = false
    @State private var scanner = false
    @State private var confirmSubmit = false
    @State private var missing: StocktakeAsset?
    @State private var missingRemark = ""
    private var path: String { "\(stocktakeEndpoint)/\(group.id)" }

    var body: some View {
        List {
            Section {
                Text(group.title).font(.headline)
                Text("\(group.statusLabel) · 第 \(group.attempt) 轮 · \(group.counted)/\(group.itemCount)")
                if let note = group.lastOpinion { Text("上轮复核意见：\(note)").foregroundStyle(.orange) }
                if let error { Text(error).foregroundStyle(.red) }
                if group.status == "OPEN" {
                    Button("领取任务") { Task { await perform("claim") } }.disabled(busy)
                }
                if group.canRecord {
                    Button("开始连续扫码") { scanner = true }
                    Button("提交复核") { confirmSubmit = true }.disabled(busy || group.counted != group.itemCount)
                }
            }
            Section("盘点清单") {
                Toggle("只看未盘点", isOn: $onlyPending)
                ForEach(items) { asset in
                    VStack(alignment: .leading) {
                        Text("\(asset.assetCode) · \(asset.assetName)")
                        Text(StocktakeLabels.result[asset.result ?? "PENDING"] ?? "").foregroundStyle(.secondary)
                        if let remark = asset.remark { Text(remark).font(.caption) }
                        if group.canRecord && asset.result == nil {
                            Button("登记未找到") { missingRemark = ""; missing = asset }.buttonStyle(.borderless).disabled(busy)
                        }
                    }
                }
                if pages > 1 {
                    HStack {
                        Button("上一页") { page -= 1 }.disabled(page == 0)
                        Spacer()
                        Text("\(page + 1) / \(pages)")
                        Spacer()
                        Button("下一页") { page += 1 }.disabled(page + 1 >= pages)
                    }.buttonStyle(.borderless)
                }
            }
        }
        .navigationTitle("盘点详情")
        .searchable(text: $keyword, prompt: "搜索资产编号或名称")
        .onSubmit(of: .search) { refresh() }
        .onChange(of: onlyPending) { refresh() }
        .task(id: page) { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $scanner, onDismiss: refresh) { AssetStocktakeScannerView(path: path) }
        .alert("提交盘点复核？", isPresented: $confirmSubmit) {
            Button("取消", role: .cancel) { }
            Button("提交") { Task { await perform("submit") } }
        } message: { Text("提交后本轮结果会锁定。") }
        .alert("登记未找到", isPresented: Binding(get: { missing != nil }, set: { if !$0 { missing = nil } }), presenting: missing) { asset in
            TextField("请输入原因", text: $missingRemark)
            Button("取消", role: .cancel) { }
            Button("保存") {
                let note = missingRemark
                Task { await perform("observations", body: ["assetId": asset.assetID, "result": "MISSING", "remark": note]) }
            }
        } message: { asset in Text(asset.assetName) }
    }

    private func refresh() {
        if page == 0 { Task { await load() } } else { page = 0 }
    }

    @MainActor private func load() async {
        do {
            group = try await model.session.get(path, as: StocktakeGroup.self)
            let itemsPath = stocktakePage(path + "/items", page: page, keyword: keyword, status: onlyPending ? "PENDING" : "")
            let data = try await model.session.get(itemsPath, as: StocktakePage<StocktakeAsset>.self)
            items = data.content
            pages = data.totalPages
            if page >= max(1, pages) { page = max(0, pages - 1) }
            error = nil
        } catch is CancellationError { } catch { self.error = error.localizedDescription }
    }

    @MainActor private func perform(_ action: String, body: [String: String] = [:]) async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            _ = try await model.session.sendJSON(path + "/" + action, body: .object(body.mapValues { .string($0) }))
            await load()
        } catch { self.error = error.localizedDescription }
    }
}
