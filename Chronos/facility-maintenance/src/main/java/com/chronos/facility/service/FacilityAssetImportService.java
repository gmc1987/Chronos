package com.chronos.facility.service;

import com.chronos.Idao.IDictRepository;
import com.chronos.Idao.IOrganizationRepository;
import com.chronos.facility.model.FacilityAssetDetails;
import com.chronos.facility.service.FacilityAssetGovernanceService.AssetCommand;
import com.chronos.model.pojo.Organization;
import com.chronos.security.DirectoryDataScopeGuard;

import lombok.extern.slf4j.Slf4j;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import org.apache.poi.ss.usermodel.Picture;
import com.chronos.facility.service.FacilityAssetImageService.EmbeddedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.commons.csv.CSVFormat;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Slf4j
public class FacilityAssetImportService {
	private static final long MAX_FILE_BYTES = 5 * 1024 * 1024;
	private static final int MAX_COLUMNS = 64;
	private static final List<String> REQUIRED_HEADERS = List.of("资产编号", "资产名称", "资产类型", "资产状态", "资产来源");
	private static final Map<String, String> HEADER_ALIASES = Map.of(
			"资产名", "资产名称", "采购日期", "采购时间", "质保年限", "质保时长", "原系统 ID", "ID");

	private final DirectoryDataScopeGuard scope;
	private final IOrganizationRepository organizations;
	private final IDictRepository dictionaries;
	private final FacilityAssetLifecycleService lifecycle;
	private final FacilityAssetOwnershipService locations;

	public FacilityAssetImportService(DirectoryDataScopeGuard scope, IOrganizationRepository organizations,
			IDictRepository dictionaries, FacilityAssetLifecycleService lifecycle, FacilityAssetOwnershipService locations) {
		this.scope = scope;
		this.organizations = organizations;
		this.dictionaries = dictionaries;
		this.lifecycle = lifecycle;
		this.locations = locations;
	}

	public record Preview(List<AssetCommand> rows, List<RowError> errors, Map<String, EmbeddedImage> images) { }
	private record ParsedFile(List<FileRow> rows, Map<Long, EmbeddedImage> images) { }
	public record RowError(long row, String message) { }
	private record FileRow(long number, List<String> values) { }

	@Transactional(readOnly = true)
	public Preview preview(String organizationId, MultipartFile file, Authentication actor) {
		String organization = scope.resolveOrganization(actor, organizationId);
		Organization target = organizations.findById(organization)
				.orElseThrow(() -> new IllegalArgumentException("所属机构不存在"));
		if (file.isEmpty() || file.getSize() > MAX_FILE_BYTES) {
			throw new IllegalArgumentException("请选择不超过 5 MB 的 XLSX、XLS 或 UTF-8 CSV 文件");
		}
		var parsed = readFile(file);
		var fileRows = parsed.rows();
		if (fileRows.size() < 2) throw new IllegalArgumentException("文件中没有资产数据");
		var header = headers(fileRows.getFirst().values());
		var mappings = Map.of(
				"资产类型", dictionary("FACILITY_ASSET_TYPE"),
				"资产状态", dictionary("FACILITY_ASSET_STATUS"),
				"资产来源", dictionary("FACILITY_ASSET_SOURCE"));
		var codes = new HashSet<String>();
		var sourceIds = new HashSet<String>();
		var valid = new ArrayList<AssetCommand>();
		var errors = new ArrayList<RowError>();
		var previewImages = new HashMap<String, EmbeddedImage>();

		for (FileRow row : fileRows.subList(1, fileRows.size())) {
			try {
				var values = new HashMap<String, String>();
				header.forEach((name, column) -> values.put(name, cell(row, column)));
				var command = toCommand(values, target, mappings);
				var validated = lifecycle.validateAcquisition(command, organization, codes, sourceIds);
				valid.add(validated);
				var image = parsed.images().get(row.number());
				if (image != null) previewImages.put(validated.assetCode(), image);
			} catch (IllegalArgumentException error) {
				errors.add(new RowError(row.number(), error.getMessage()));
			}
		}
		return new Preview(errors.isEmpty() ? valid : List.of(), errors, errors.isEmpty() ? previewImages : Map.of());
	}

	private ParsedFile readFile(MultipartFile file) {
		try (var input = new BufferedInputStream(file.getInputStream())) {
			FileMagic magic = FileMagic.valueOf(input);
			return switch (magic) {
				case OOXML, OLE2 -> readWorkbook(input);
				case UNKNOWN -> new ParsedFile(readCsv(input), Map.of());
				default -> throw new IllegalArgumentException("不支持此文件格式，请使用 XLSX、XLS 或 UTF-8 CSV");
			};
		} catch (IllegalArgumentException error) {
			throw error;
		} catch (IOException | RuntimeException error) {
			throw new IllegalArgumentException("资产文件无法读取，请检查格式及文件内容", error);
		}
	}

	private ParsedFile readWorkbook(InputStream input) throws IOException {
		try (var workbook = WorkbookFactory.create(input)) {
			var sheet = workbook.getSheetAt(0);
			var formatter = new DataFormatter(Locale.ROOT);
			var rows = new ArrayList<FileRow>();
			for (var row : sheet) {
				var cells = new ArrayList<String>();
				checkWidth(row.getLastCellNum());
				for (int index = 0; index < row.getLastCellNum(); index++) {
					var cell = row.getCell(index);
					if (cell != null && cell.getCellType() == CellType.FORMULA) {
						throw new IllegalArgumentException("第 " + (row.getRowNum() + 1) + " 行含公式，请粘贴为数值后导入");
					}
					if (cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
						var date = cell.getLocalDateTimeCellValue();
						cells.add(date.toLocalTime().equals(java.time.LocalTime.MIDNIGHT) ? date.toLocalDate().toString() : date.toString());
					} else {
						cells.add(formatter.formatCellValue(cell));
					}
				}
				addRow(rows, row.getRowNum() + 1L, cells);
			}
			if (rows.isEmpty()) return new ParsedFile(rows, Map.of());
			Integer column = headers(rows.getFirst().values()).get("资产图片");
			if (column == null || sheet.getDrawingPatriarch() == null) return new ParsedFile(rows, Map.of());
			var images = new HashMap<Long, EmbeddedImage>();
			var assetRows = rows.subList(1, rows.size()).stream().map(FileRow::number).collect(java.util.stream.Collectors.toSet());
			long totalSize = 0;
			for (var shape : sheet.getDrawingPatriarch()) {
				if (!(shape instanceof Picture picture) || picture.getClientAnchor() == null) continue;
				var anchor = picture.getClientAnchor();
				long row = anchor.getRow1() + 1L;
				if (anchor.getCol1() != column || !assetRows.contains(row)) continue;
				var data = picture.getPictureData();
				byte[] bytes = data.getData();
				totalSize += bytes.length;
				if (totalSize > FacilityAssetImageService.MAX_SIZE) throw new IllegalArgumentException("导入图片合计不能超过 5 MB");
				String mime = data.getMimeType();
				if (!"image/png".equals(mime) && !"image/jpeg".equals(mime)) {
					throw new IllegalArgumentException("第 " + row + " 行的资产图片必须为 PNG 或 JPEG");
				}
				var image = new EmbeddedImage("asset-" + row + "." + data.suggestFileExtension(), mime, Base64.getEncoder().encodeToString(bytes));
				if (images.putIfAbsent(row, image) != null) throw new IllegalArgumentException("第 " + row + " 行只能导入一张资产图片");
			}
			return new ParsedFile(rows, images);
		}
	}

	private List<FileRow> readCsv(InputStream input) throws IOException {
		var rows = new ArrayList<FileRow>();
		try (var reader = new PushbackReader(new InputStreamReader(input, StandardCharsets.UTF_8.newDecoder()))) {
			int first = reader.read();
			if (first != -1 && first != '\uFEFF') reader.unread(first);
			try (var csv = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(false).build().parse(reader)) {
				long line = 1;
				for (var record : csv) {
					checkWidth(record.size());
					addRow(rows, line, record.toList());
					line = csv.getCurrentLineNumber() + 1;
				}
			}
		}
		return rows;
	}

	private void addRow(List<FileRow> rows, long number, List<String> values) {
		if (values.stream().allMatch(String::isBlank)) return;
		if (rows.size() >= FacilityAssetLifecycleService.MAX_ACQUISITION_ROWS + 1) {
			throw new IllegalArgumentException("单个文件最多 500 条资产");
		}
		rows.add(new FileRow(number, values));
	}

	private void checkWidth(int width) {
		if (width > MAX_COLUMNS) throw new IllegalArgumentException("资产文件列数超过 " + MAX_COLUMNS);
	}

	private Map<String, Integer> headers(List<String> cells) {
		var names = new HashMap<String, Integer>();
		for (int index = 0; index < cells.size(); index++) {
			String name = cells.get(index).strip();
			if (name.isEmpty()) continue;
			String resolved = HEADER_ALIASES.getOrDefault(name, name);
			if (names.putIfAbsent(resolved, index) != null) throw new IllegalArgumentException("文件列名重复：" + resolved);
		}
		var missing = new ArrayList<>(REQUIRED_HEADERS.stream().filter(name -> !names.containsKey(name)).toList());
		if (!names.containsKey("场地编码") && !names.containsKey("存放地点")) missing.add("场地编码或存放地点");
		if (!missing.isEmpty()) throw new IllegalArgumentException("缺少列：" + String.join("、", missing));
		return names;
	}

	private Map<String, String> dictionary(String code) {
		var values = new HashMap<String, String>();
		var ambiguous = new HashSet<String>();
		var options = dictionaries.findByDictCode(code).stream().filter(item -> item.getParentId() != null
				&& Integer.valueOf(1).equals(item.getStatus()) && item.getDictValue() != null).toList();
		for (var item : options) {
			String prior = values.putIfAbsent(item.getDictName(), item.getDictValue());
			if (prior != null && !prior.equals(item.getDictValue())) ambiguous.add(item.getDictName());
		}
		ambiguous.forEach(values::remove);
		options.forEach(item -> values.put(item.getDictValue(), item.getDictValue()));
		return values;
	}

	private AssetCommand toCommand(Map<String, String> row, Organization target, Map<String, Map<String, String>> mappings) {
		String sourceOrganization = row.get("所属单位");
		if (sourceOrganization != null && Stream.of(target.getOrganizationName(), target.getShortName(), target.getOrgCode())
				.noneMatch(sourceOrganization::equals)) {
			throw new IllegalArgumentException("所属单位与所选机构不一致。请使用该机构的全名、简称或机构编码");
		}
		var details = new FacilityAssetDetails();
		String venueCode = row.get("场地编码");
		String location = row.get("存放地点");
		if (venueCode != null) {
			details.setVenueId(locations.matchVenue(target.getId(), venueCode, true)
					.orElseThrow(() -> new IllegalArgumentException("场地编码不存在、未启用或不属于当前机构：" + venueCode)).id());
		} else if (location != null) {
			locations.matchVenue(target.getId(), location, false).ifPresent(venue -> details.setVenueId(venue.id()));
		}
		details.setLocationRemark(row.get("位置备注"));
		details.setLegacySourceId(row.get("ID"));
		details.setDepartmentName(row.get("所属部门"));
		details.setCustodianName(row.get("责任人"));
		details.setCustodianPosition(row.get("职位"));
		details.setBrand(row.get("品牌"));
		details.setModelName(row.get("型号"));
		details.setSpecification(row.get("规格"));
		details.setAssetValue(decimal(row.get("资产价值")));
		details.setWarrantyYears(years(row.get("质保时长"), "质保时长"));
		details.setRetirementYears(years(row.get("报废年限"), "报废年限"));
		details.setLegacyImageReference(row.get("资产图片"));
		details.setRemark(row.get("备注"));
		details.setLegacyUpdatedAt(dateTime(row.get("最后操作时间"), "最后操作时间"));
		var purchased = dateTime(row.get("采购时间"), "采购时间");
		var expiry = dateTime(row.get("质保到期"), "质保到期");
		return new AssetCommand(row.get("资产编号"), row.get("资产名称"), option(row, mappings, "资产类型"),
				row.get("序列号"), target.getId(), location, purchased == null ? null : purchased.toLocalDate(),
				expiry == null ? null : expiry.toLocalDate(), option(row, mappings, "资产状态"),
				option(row, mappings, "资产来源"), details);
	}

	private String option(Map<String, String> row, Map<String, Map<String, String>> mappings, String label) {
		String raw = row.get(label);
		String code = mappings.get(label).get(raw);
		if (code == null) throw new IllegalArgumentException(label + "未填写、未启用或无法匹配字典：" + (raw == null ? "" : raw));
		return code;
	}

	private String cell(FileRow row, int index) {
		if (index >= row.values().size()) return null;
		String value = row.values().get(index).strip();
		return value.isEmpty() ? null : value;
	}

	private BigDecimal decimal(String value) {
		if (value == null) return null;
		try {
			if (!value.matches("[+-]?(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:\\.[0-9]+)?")) {
				throw new NumberFormatException();
			}
			return new BigDecimal(value.replace(",", ""));
		} catch (NumberFormatException error) {
			throw new IllegalArgumentException("资产价值必须是数字", error);
		}
	}

	private Integer years(String value, String label) {
		if (value == null) return null;
		try {
			return Integer.valueOf(value.endsWith("年") ? value.substring(0, value.length() - 1).strip() : value);
		} catch (NumberFormatException error) {
			throw new IllegalArgumentException(label + "必须是整年数", error);
		}
	}

	private LocalDateTime dateTime(String value, String label) {
		if (value == null) return null;
		try {
			String formatted = value.replace('/', '-').replace(' ', 'T');
			return formatted.contains("T") ? LocalDateTime.parse(formatted) : LocalDate.parse(formatted).atStartOfDay();
		} catch (DateTimeParseException error) {
			throw new IllegalArgumentException(label + "格式无效，请使用 YYYY-MM-DD 或 YYYY-MM-DD HH:mm:ss", error);
		}
	}
}
