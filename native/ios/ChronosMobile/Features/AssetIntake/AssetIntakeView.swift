import PhotosUI
import SwiftUI
import UIKit

struct AssetIntakeView: View {
    @EnvironmentObject private var model: AppModel
    @State private var organizations: [Organization] = []
    @State private var categories: [DictionaryOption] = []
    @State private var sources: [DictionaryOption] = []
    @State private var venues: [Venue] = []
    @State private var organization = ""
    @State private var category = ""
    @State private var source = ""
    @State private var selection = ""
    @State private var keyword = ""
    @State private var page = 0
    @State private var pages = 0
    @State private var venueQuery = UUID()
    @State private var assetName = ""
    @State private var serialNumber = ""
    @State private var brand = ""
    @State private var modelName = ""
    @State private var specification = ""
    @State private var reason = ""
    @State private var quantity = 1
    @State private var clientKey = UUID()
    @State private var photo: Data?
    @State private var pickerItem: PhotosPickerItem?
    @State private var camera = false
    @State private var saving = false
    @State private var recognizingLabel = false
    @State private var recognitionHint: String?
    @State private var submitted = false
    @State private var error: String?

    var body: some View {
        Form {
            if let error { Text(error).foregroundStyle(.red) }
            if submitted {
                Text("已提交入库审核。审核通过后为每件资产生成卡片。")
            } else {
                Section {
                    Picker("所属机构", selection: $organization) {
                        Text("请选择").tag("")
                        ForEach(organizations) { Text($0.organizationName).tag($0.id) }
                    }
                    TextField("资产名称", text: $assetName)
                    Picker("资产类型", selection: $category) {
                        Text("请选择").tag("")
                        ForEach(categories, id: \.dictValue) { Text($0.dictName).tag($0.dictValue) }
                    }
                    Picker("资产来源", selection: $source) {
                        Text("请选择").tag("")
                        ForEach(sources, id: \.dictValue) { Text($0.dictName).tag($0.dictValue) }
                    }
                    Stepper("数量 \(quantity) 件", value: $quantity, in: 1...50)
                    TextField("入库说明", text: $reason, axis: .vertical)
                }
                Section("设备铭牌识别") {
                    Text("拍摄设备铭牌后可自动提取序列号、品牌、型号和规格。请复核识别结果再提交。")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    TextField("设备序列号", text: $serialNumber)
                        .textInputAutocapitalization(.characters)
                        .onChange(of: serialNumber) { value in
                            if !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { quantity = 1 }
                        }
                    TextField("品牌", text: $brand)
                    TextField("型号", text: $modelName)
                    TextField("规格", text: $specification)
                    if let recognitionHint { Text(recognitionHint).font(.footnote).foregroundStyle(.secondary) }
                    Button(recognizingLabel ? "正在识别铭牌…" : "识别照片中的铭牌") {
                        Task { await recognizeLabel() }
                    }.disabled(photo == nil || recognizingLabel)
                }
                Section("存放场地") {
                    if !selection.isEmpty {
                        Text(venueName).foregroundStyle(.secondary)
                    }
                    TextField("搜索场地", text: $keyword).onSubmit(search)
                    Button("查询场地", action: search).disabled(organization.isEmpty)
                    ForEach(venues) { venue in
                        Button(venue.name) { selection = venue.id; venueName = venue.name }
                    }
                    if pages > 1 {
                        HStack {
                            Button("上一页") { page -= 1; venueQuery = UUID() }.disabled(page == 0)
                            Spacer()
                            Text("\(page + 1) / \(pages)")
                            Spacer()
                            Button("下一页") { page += 1; venueQuery = UUID() }.disabled(page + 1 >= pages)
                        }.buttonStyle(.borderless)
                    }
                }
                Section("批次照片") {
                    if UIImagePickerController.isSourceTypeAvailable(.camera) {
                        Button("拍摄资产照片") { camera = true }
                    }
                    PhotosPicker("从相册选择", selection: $pickerItem, matching: .images)
                    if let photo, let image = UIImage(data: photo) {
                        Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 180)
                    }
                }
                Button("提交入库审核") { Task { await submit() } }.disabled(!ready)
            }
        }
        .disabled(saving)
        .navigationTitle("拍照批量入库")
        .task { await loadOptions() }
        .task(id: venueQuery) { await loadVenues() }
        .task(id: pickerItem) {
            guard let pickerItem else { return }
            if let data = try? await pickerItem.loadTransferable(type: Data.self), let image = UIImage(data: data) {
                setPhoto(image)
            }
        }
        .onChange(of: organization) {
            selection = ""
            venues = []
            search()
        }
        .sheet(isPresented: $camera) {
            IntakeCamera { image in
                if let image { setPhoto(image) }
                camera = false
            }
        }
    }

    @State private var venueName = ""

    private var ready: Bool {
        !organization.isEmpty && !category.isEmpty && !source.isEmpty && !selection.isEmpty && photo != nil
            && !assetName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !reason.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private func search() { page = 0; venueQuery = UUID() }

    private func loadOptions() async {
        do {
            organizations = try await model.session.get("/admin/organizations/options", as: [Organization].self)
            categories = try await options("FACILITY_ASSET_TYPE")
            sources = try await options("FACILITY_ASSET_SOURCE")
            if organizations.count == 1 { organization = organizations[0].id }
        } catch { self.error = error.localizedDescription }
    }

    private func options(_ name: String) async throws -> [DictionaryOption] {
        try await model.session.get("/dicts/list?dictCode=\(name)", as: [DictionaryOption].self).filter { $0.status == 1 }
    }

    private func loadVenues() async {
        guard !organization.isEmpty else { return }
        var path = URLComponents()
        path.path = "/admin/facility/governance/assets/directory-options"
        path.queryItems = ["kind": "VENUE", "organizationId": organization, "keyword": keyword, "page": String(page), "size": "10"]
            .map { URLQueryItem(name: $0.key, value: $0.value) }
        let version = venueQuery
        do {
            let result = try await model.session.get(path.string!, as: VenuePage.self)
            if version == venueQuery { venues = result.content; pages = result.totalPages }
        } catch is CancellationError { }
        catch { if version == venueQuery { self.error = error.localizedDescription } }
    }

    private func submit() async {
        guard !saving, ready, let photo else { return }
        guard photo.count <= 5 * 1024 * 1024 else { error = "照片超过 5 MB，请重新拍摄"; return }
        saving = true
        defer { saving = false }
        do {
            _ = try await model.session.uploadMultipart("/portal/facility/asset-intake", data: photo,
                name: "intake.jpg", mimeType: "image/jpeg", fields: [
                    "organizationId": organization, "clientKey": clientKey.uuidString, "assetName": assetName,
                    "category": category, "source": source, "venueId": selection,
                    "quantity": String(quantity), "reason": reason, "serialNumber": serialNumber,
                    "brand": brand, "modelName": modelName, "specification": specification
                ])
            error = nil
            submitted = true
        } catch { self.error = error.localizedDescription }
    }

    private func setPhoto(_ image: UIImage) {
        photo = image.jpegData(compressionQuality: 0.65)
        Task { await recognizeLabel(image) }
    }

    private func recognizeLabel() async {
        guard let photo, let image = UIImage(data: photo) else { return }
        await recognizeLabel(image)
    }

    private func recognizeLabel(_ image: UIImage) async {
        guard !recognizingLabel else { return }
        recognizingLabel = true
        defer { recognizingLabel = false }
        do {
            let result = try await AssetLabelRecognitionService.recognize(in: image)
            if !result.serialNumber.isEmpty { serialNumber = result.serialNumber }
            if !result.brand.isEmpty { brand = result.brand }
            if !result.modelName.isEmpty { modelName = result.modelName }
            if !result.specification.isEmpty { specification = result.specification }
            recognitionHint = result.hasValue ? "已自动填入可识别字段，请核对后提交。" : "未识别到明确字段，可手动填写。"
        } catch {
            recognitionHint = "铭牌识别失败，请手动填写或重新拍摄。"
        }
    }

    private struct Organization: Decodable, Identifiable { let id: String; let organizationName: String }
    private struct DictionaryOption: Decodable { let dictName: String; let dictValue: String; let status: Int }
    private struct Venue: Decodable, Identifiable { let id: String; let name: String }
    private struct VenuePage: Decodable { let content: [Venue]; let totalPages: Int }
}

private struct IntakeCamera: UIViewControllerRepresentable {
    let complete: (UIImage?) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(complete) }
    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ uiViewController: UIImagePickerController, context: Context) {}
    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let complete: (UIImage?) -> Void
        init(_ complete: @escaping (UIImage?) -> Void) { self.complete = complete }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { complete(nil) }
        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            complete(info[.originalImage] as? UIImage)
        }
    }
}
