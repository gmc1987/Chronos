package com.chronos.facility.service;

import com.chronos.Idao.IDictRepository;
import com.chronos.Idao.IOrganizationRepository;
import com.chronos.commons.model.PageView;
import com.chronos.facility.dao.FacilityAssetRepository;
import com.chronos.facility.model.FacilityAsset;
import com.chronos.service.iService.IAuditLogService;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.persistence.criteria.Predicate;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FacilityAssetRegistryService {
	private static final Sort REGISTRY_ORDER = Sort.by("assetCode", "id");
	private final FacilityAssetRepository assets;
	private final FacilityAssetGovernanceService governance;
	private final NamedParameterJdbcTemplate jdbc;
	private final IDictRepository dictionaries;
	private final IOrganizationRepository organizations;
	private final IAuditLogService audit;

	public FacilityAssetRegistryService(FacilityAssetRepository assets, FacilityAssetGovernanceService governance,
			NamedParameterJdbcTemplate jdbc, IDictRepository dictionaries, IOrganizationRepository organizations, IAuditLogService audit) {
		this.assets = assets;
		this.governance = governance;
		this.jdbc = jdbc;
		this.dictionaries = dictionaries;
		this.organizations = organizations;
		this.audit = audit;
	}

	public record Filters(String organizationId, String keyword, String category, String status, String source, boolean eligibleOnly) { }
	public record Selection(List<String> ids, String status) { }
	public record Card(FacilityAsset asset, String organizationName, String qrPng) { }

	@Transactional(readOnly = true)
	public PageView<FacilityAsset> page(Filters filter, int page, int size) {
		return PageView.from(assets.findAll(specification(filter), PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), REGISTRY_ORDER)));
	}

	private Specification<FacilityAsset> specification(Filters filter) {
		return (root, query, cb) -> {
			var predicates = new ArrayList<Predicate>();
			predicates.add(cb.equal(root.get("organizationId"), filter.organizationId()));
			if (filter.eligibleOnly()) predicates.add(root.get("status").in("IN_SERVICE", "OUT_OF_SERVICE"));
			if (filled(filter.category())) predicates.add(cb.equal(root.get("category"), filter.category().strip()));
			if (filled(filter.status())) predicates.add(cb.equal(root.get("status"), filter.status().strip()));
			if (filled(filter.source())) predicates.add(cb.equal(root.get("source"), filter.source().strip()));
			if (filled(filter.keyword())) {
				String pattern = contains(filter.keyword().strip().toLowerCase(Locale.ROOT));
				predicates.add(cb.or(
						cb.like(cb.lower(root.get("assetCode")), pattern, '!'),
						cb.like(cb.lower(root.get("assetName")), pattern, '!'),
						cb.like(cb.lower(root.get("serialNumber")), pattern, '!'),
						cb.like(cb.lower(root.get("location")), pattern, '!'),
						cb.like(cb.lower(root.get("venuePath")), pattern, '!'),
						cb.like(cb.lower(root.get("venueCode")), pattern, '!'),
						cb.like(cb.lower(root.get("details").get("departmentName")), pattern, '!'),
						cb.like(cb.lower(root.get("details").get("custodianName")), pattern, '!')));
			}
			return cb.and(predicates.toArray(Predicate[]::new));
		};
	}

	static String contains(String text) {
		return "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
	}

	private static boolean filled(String value) {
		return value != null && !value.isBlank();
	}

	@Transactional
	public int archive(String organization, Selection command, String actor) {
		var parameters = selection(organization, command.ids());
		lockSelection(parameters);
		requireNoOpenWork(parameters);
		// Archive the registry row to preserve links from historical approvals and cards.
		if (Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (
				    SELECT 1 FROM fm_preventive_plan WHERE asset_id IN (:ids) AND status IN ('ACTIVE','OVERDUE')
				    UNION ALL
				    SELECT 1 FROM fm_safety_incident WHERE asset_id IN (:ids) AND status<>'CLOSED'
				    UNION ALL
				    SELECT 1 FROM fm_asset_lifecycle_request WHERE asset_id IN (:ids) AND status IN ('FIRST_REVIEW','SECOND_REVIEW','PENDING_REVIEW'))
				""", parameters, Boolean.class))) {
			throw new IllegalStateException("所选资产存在待处理申请、保养计划或安全事件，请先处理后再删除");
		}
		parameters.put("actor", actor);
		int changed = jdbc.update("""
				UPDATE fm_asset SET deleted_at=now(), deleted_by=:actor, last_update_by=:actor, last_update_time=now(),
				    row_version=row_version+1
				WHERE organization_id=:organization AND id IN (:ids) AND deleted_at IS NULL
				""", parameters);
		recordBatchAudit(actor, "FACILITY_ASSET_ARCHIVE", "", command.ids(), organization);
		return changed;
	}

	@Transactional
	public int changeStatus(String organization, Selection command, String actor) {
		String status = governance.validateAssetStatus(command.status());
		var parameters = selection(organization, command.ids());
		lockSelection(parameters);
		requireNoOpenWork(parameters);
		parameters.put("actor", actor);
		parameters.put("status", status);
		int changed = jdbc.update("""
				UPDATE fm_asset SET status=:status, last_update_by=:actor, last_update_time=now(), row_version=row_version+1
				WHERE organization_id=:organization AND id IN (:ids) AND deleted_at IS NULL AND status<>:status
				""", parameters);
		recordBatchAudit(actor, "FACILITY_ASSET_STATUS", "status=" + status + ", ", command.ids(), organization);
		return changed;
	}

	private void requireNoOpenWork(Map<String, Object> parameters) {
		if (Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS(SELECT 1 FROM fm_asset_maintenance_order WHERE asset_id IN (:ids)
				        AND status NOT IN ('COMPLETED','CANCELLED'))
				    OR EXISTS(SELECT 1 FROM fm_asset_lifecycle_request WHERE asset_id IN (:ids) AND operation='ISSUE'
				        AND status IN ('PENDING_REVIEW','AWAITING_HANDOVER','AWAITING_RECEIPT'))
				""", parameters, Boolean.class))) {
			throw new IllegalStateException("所选资产存在待完成的出库或维保工单");
		}
	}

	private void recordBatchAudit(String actor, String operation, String detail, List<String> ids, String organization) {
		var unique = List.copyOf(new LinkedHashSet<>(ids));
		// Keep each audit entry within the platform's detail column limit.
		for (int start = 0; start < unique.size(); start += 20) {
			audit.log(actor, operation, detail + "assetIds=" + unique.subList(start, Math.min(start + 20, unique.size())), organization);
		}
	}

	private void lockSelection(Map<String, Object> parameters) {
		var locked = jdbc.queryForList("""
				SELECT id FROM fm_asset WHERE organization_id=:organization AND id IN (:ids) AND deleted_at IS NULL
				ORDER BY id FOR UPDATE
				""", parameters, String.class);
		if (locked.size() != ((List<?>) parameters.get("ids")).size()) {
			throw new IllegalArgumentException("所选资产已删除、不存在或不属于当前机构，请刷新后重试");
		}
	}

	@Transactional(readOnly = true)
	public List<Card> cards(String organization, Selection command) {
		var parameters = selection(organization, command.ids());
		var ids = new ArrayList<>(new LinkedHashSet<>(command.ids()));
		var rows = assets.findAllById(ids);
		if (rows.size() != ids.size() || rows.stream().anyMatch(asset -> !parameters.get("organization").equals(asset.getOrganizationId()))) {
			throw new IllegalArgumentException("所选资产已删除、不存在或不属于当前机构，请刷新后重试");
		}
		var index = new HashMap<String, FacilityAsset>();
		rows.forEach(asset -> index.put(asset.getId(), asset));
		String organizationName = organizationName(organization);
		return ids.stream().map(index::get)
				.map(asset -> new Card(asset, organizationName, qrPng(asset.getQrToken()))).toList();
	}

	private Map<String, Object> selection(String organization, List<String> assetIds) {
		if (assetIds == null || assetIds.isEmpty() || assetIds.size() > 200
				|| assetIds.stream().anyMatch(id -> !filled(id) || id.length() > 64)) {
			throw new IllegalArgumentException("每次请选择 1 至 200 张资产卡片");
		}
		return new HashMap<>(Map.of("organization", organization, "ids", List.copyOf(new LinkedHashSet<>(assetIds))));
	}

	private String qrPng(String token) {
		try {
			var matrix = new QRCodeWriter().encode(token, BarcodeFormat.QR_CODE, 160, 160);
			var image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
			for (int y = 0; y < matrix.getHeight(); y++) {
				for (int x = 0; x < matrix.getWidth(); x++) image.setRGB(x, y, matrix.get(x, y) ? 0x000000 : 0xFFFFFF);
			}
			var output = new ByteArrayOutputStream();
			ImageIO.write(image, "png", output);
			return Base64.getEncoder().encodeToString(output.toByteArray());
		} catch (IOException | com.google.zxing.WriterException error) {
			throw new IllegalStateException("资产二维码生成失败", error);
		}
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public void export(Filters filter, OutputStream output) throws IOException {
		var types = labels("FACILITY_ASSET_TYPE");
		var statuses = labels("FACILITY_ASSET_STATUS");
		var sources = labels("FACILITY_ASSET_SOURCE");
		String organization = organizationName(filter.organizationId());
		var writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
		writer.write('\uFEFF');
		try (var csv = new CSVPrinter(writer, CSVFormat.DEFAULT.builder().setHeader(
				"ID", "资产类型", "资产编号", "序列号", "资产名称", "资产状态", "所属单位", "责任人", "存放地点",
				"所属部门", "职位", "品牌", "型号", "规格", "采购时间", "资产来源", "资产价值", "质保时长",
				"报废年限", "资产图片", "备注", "最后操作时间", "质保到期", "场地编码", "位置备注").build())) {
			var spec = specification(filter);
			// Stream the filtered result in bounded batches with a consistent database snapshot.
			int page = 0;
			while (true) {
				int index = page++;
				var slice = assets.findBy(spec, query -> query.slice(PageRequest.of(index, 500, REGISTRY_ORDER)));
				for (var asset : slice.getContent()) {
					var detail = asset.getDetails() == null ? new com.chronos.facility.model.FacilityAssetDetails() : asset.getDetails();
					csv.printRecord(safeCell(detail.getLegacySourceId()), safeCell(types.getOrDefault(asset.getCategory(), asset.getCategory())),
							safeCell(asset.getAssetCode()), safeCell(asset.getSerialNumber()), safeCell(asset.getAssetName()),
							safeCell(statuses.getOrDefault(asset.getStatus(), asset.getStatus())), safeCell(organization),
							safeCell(detail.getCustodianName()), safeCell(asset.getVenuePath() == null ? asset.getLocation() : asset.getVenuePath()), safeCell(detail.getDepartmentName()),
							safeCell(detail.getCustodianPosition()), safeCell(detail.getBrand()), safeCell(detail.getModelName()),
							safeCell(detail.getSpecification()), asset.getPurchaseDate(), safeCell(sources.getOrDefault(asset.getSource(), asset.getSource())),
							detail.getAssetValue(), detail.getWarrantyYears(), detail.getRetirementYears(), safeCell(detail.getLegacyImageReference()),
							safeCell(detail.getRemark()), detail.getLegacyUpdatedAt(), asset.getWarrantyExpiry(),
							safeCell(asset.getVenueCode()), safeCell(detail.getLocationRemark()));
				}
				if (!slice.hasNext()) break;
			}
		}
	}

	private String organizationName(String id) {
		return organizations.findById(id).map(value -> value.getOrganizationName()).orElse(id);
	}

	private Map<String, String> labels(String code) {
		var values = new HashMap<String, String>();
		dictionaries.findByDictCode(code).forEach(value -> {
			if (value.getDictValue() != null) values.putIfAbsent(value.getDictValue(), value.getDictName());
		});
		return values;
	}

	private String safeCell(String value) {
		if (value == null || value.isBlank()) return value;
		char first = value.stripLeading().charAt(0);
		return "=+-@".indexOf(first) >= 0 ? "'" + value : value;
	}
}
