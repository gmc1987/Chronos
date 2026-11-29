import SwiftUI

struct AssetStocktakeListView: View {
    @EnvironmentObject private var model: AppModel
    @State private var groups: [StocktakeGroup] = []
    @State private var page = 0
    @State private var pages = 0
    @State private var keyword = ""
    @State private var status = ""
    @State private var error: String?
    @State private var loading = false

    var body: some View {
        List {
            Picker("状态", selection: $status) {
                Text("全部").tag("")
                ForEach(StocktakeLabels.group.keys.sorted(), id: \.self) { key in
                    Text(StocktakeLabels.group[key] ?? key).tag(key)
                }
            }
            if let error { InlineErrorView(message: error) { Task { await load() } } }
            if loading { ProgressView() }
            ForEach(groups) { group in
                NavigationLink {
                    AssetStocktakeDetailView(group: group)
                } label: {
                    VStack(alignment: .leading) {
                        Text(group.title).font(.headline)
                        Text("\(group.departmentName ?? "未分配部门") · \(group.location ?? "地点待确认")")
                        Text("\(group.statusLabel) · \(group.counted)/\(group.itemCount)").foregroundStyle(.secondary)
                    }
                }
            }
            if !loading && groups.isEmpty && error == nil { Text("暂无盘点任务").foregroundStyle(.secondary) }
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
        .navigationTitle("资产盘点")
        .searchable(text: $keyword, prompt: "搜索任务、部门或场地")
        .onSubmit(of: .search) { refresh() }
        .onChange(of: status) { refresh() }
        .task(id: page) { await load() }
        .refreshable { await load() }
    }

    private func refresh() {
        if page == 0 { Task { await load() } } else { page = 0 }
    }

    @MainActor private func load() async {
        loading = true
        defer { loading = false }
        do {
            let data = try await model.session.get(stocktakePage(stocktakeEndpoint, page: page, keyword: keyword, status: status),
                                                   as: StocktakePage<StocktakeGroup>.self)
            groups = data.content
            pages = data.totalPages
            error = nil
        } catch is CancellationError { } catch { self.error = error.localizedDescription }
    }
}
