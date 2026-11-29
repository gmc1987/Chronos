package com.chronos.facility.service;

import com.chronos.facility.service.FacilityAssetStatisticsService.Dimension;
import com.chronos.facility.service.FacilityAssetStatisticsService.Filters;
import com.chronos.service.iService.IDictService;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.openxml4j.opc.PackageRelationshipTypes;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.ShapeTypes;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xddf.usermodel.chart.AxisPosition;
import org.apache.poi.xddf.usermodel.chart.BarDirection;
import org.apache.poi.xddf.usermodel.chart.BarGrouping;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xddf.usermodel.chart.LegendPosition;
import org.apache.poi.xddf.usermodel.chart.XDDFBarChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory;
import org.apache.poi.xddf.usermodel.chart.XDDFDoughnutChartData;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FacilityAssetStatisticsWorkbook {
	private static final String DASHBOARD = "资产统计看板";
	private static final String ASSETS = "资产明细";
	private static final int MAX_CHART_GROUPS = 15;
	private static final List<Dimension> ORDER = List.of(
			Dimension.DEPARTMENT, Dimension.STATUS, Dimension.SCHOOL, Dimension.CATEGORY, Dimension.VENUE, Dimension.SOURCE);
	private static final Map<Dimension, String> LABELS = Map.of(
			Dimension.DEPARTMENT, "归属部门", Dimension.STATUS, "资产状态", Dimension.SCHOOL, "学校",
			Dimension.CATEGORY, "资产类型", Dimension.VENUE, "存放场地", Dimension.SOURCE, "资产来源");
	private static final Map<Dimension, String> DICTIONARIES = Map.of(
			Dimension.CATEGORY, "FACILITY_ASSET_TYPE", Dimension.SOURCE, "FACILITY_ASSET_SOURCE",
			Dimension.STATUS, "FACILITY_ASSET_STATUS");
	private static final String[] GROUP_COLUMNS = { "分组", "资产数量", "资产原值（元）", "数量占比", "原值占比", "在用",
			"维保中", "已报废", "地点待确认", "从未盘点", "最近盘点未找到", "差异待处置" };
	private static final String[] GROUP_METRICS = { "in_service", "in_repair", "retired", "location_unconfirmed",
			"never_counted", "last_count_missing", "open_difference_assets" };
	private static final String[] ASSET_COLUMNS = { "资产编号", "资产名称", "学校", "归属部门", "存放场地",
			"资产类型", "资产来源", "资产状态", "资产原值（元）" };
	private static final String[] ASSET_FIELDS = { "asset_code", "asset_name", "school_name", "department_name", "venue_path" };

	private final FacilityAssetStatisticsService statistics;
	private final IDictService dictionaries;

	public FacilityAssetStatisticsWorkbook(FacilityAssetStatisticsService statistics, IDictService dictionaries) {
		this.statistics = statistics;
		this.dictionaries = dictionaries;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public void export(Filters filters, Set<Dimension> valueDimensions, Authentication actor, OutputStream output)
			throws IOException {
		try (var workbook = new XSSFWorkbook()) {
			var styles = new Styles(workbook);
			var labels = dictionaryLabels();
			XSSFSheet dashboard = workbook.createSheet(DASHBOARD);
			dashboard.setDisplayGridlines(false);
			dashboard.setDefaultColumnWidth(10);
			cell(dashboard.createRow(0), 0, "资产统计看板", styles.title);
			dashboard.getRow(0).setHeightInPoints(28);
			link(dashboard.createRow(2).createCell(0), workbook, sheetLocation(ASSETS), "查看资产明细", styles.link);
			XSSFDrawing drawing = dashboard.createDrawingPatriarch();
			for (int index = 0; index < ORDER.size(); index++) {
				Dimension dimension = ORDER.get(index);
				var groups = statistics.exportGroups(filters, dimension, actor);
				var rows = new ArrayList<Group>(groups.size());
				for (var group : groups) {
					rows.add(new Group(label(labels, dimension, group.get("group_label")),
							number(group, "asset_count"), number(group, "asset_value"), group));
				}
				boolean byValue = valueDimensions.contains(dimension);
				// Preserve the full grouped data, while keeping the native chart readable.
				XSSFSheet data = writeGroups(workbook, styles, dimension, rows);
				int chartSize = writeChartSource(data, styles, rows, byValue);
				addChart(drawing, dashboard, data, styles, dimension, index, chartSize, byValue);
			}
			try (var book = new SXSSFWorkbook(workbook, 100, true)) {
				try {
					writeAssets(book, styles, labels, filters, actor);
					book.write(output);
				} finally {
					book.dispose();
				}
			}
		}
	}

	private XSSFSheet writeGroups(XSSFWorkbook book, Styles styles, Dimension dimension, List<Group> groups) {
		XSSFSheet sheet = book.createSheet(LABELS.get(dimension) + "分组");
		sheet.setColumnWidth(0, 32 * 256);
		sheet.setDefaultColumnWidth(16);
		link(sheet.createRow(0).createCell(0), book, sheetLocation(DASHBOARD), "返回统计看板", styles.link);
		link(sheet.getRow(0).createCell(1), book, sheetLocation(ASSETS), "查看逐项资产明细", styles.link);
		headings(sheet.createRow(2), GROUP_COLUMNS, styles.header);
		BigDecimal totalCount = groups.stream().map(Group::count).reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal totalValue = groups.stream().map(Group::value).reduce(BigDecimal.ZERO, BigDecimal::add);
		for (int i = 0; i < groups.size(); i++) {
			var group = groups.get(i);
			Row row = sheet.createRow(i + 3);
			cell(row, 0, group.label(), null);
			cell(row, 1, group.count(), null);
			cell(row, 2, group.value(), styles.money);
			share(row, 3, group.count(), totalCount, styles.percent);
			share(row, 4, group.value(), totalValue, styles.percent);
			for (int j = 0; j < GROUP_METRICS.length; j++) {
				cell(row, 5 + j, number(group.statistics(), GROUP_METRICS[j]), null);
			}
		}
		sheet.createFreezePane(0, 3);
		sheet.setAutoFilter(new CellRangeAddress(2, Math.max(2, groups.size() + 2), 0, GROUP_COLUMNS.length - 1));
		return sheet;
	}

	private int writeChartSource(XSSFSheet data, Styles styles, List<Group> groups, boolean byValue) {
		List<Group> ranked = groups.stream()
				.sorted(Comparator.comparing((Group group) -> group.measure(byValue)).reversed())
				.toList();
		int displayed = Math.min(ranked.size(), MAX_CHART_GROUPS);
		cell(data.getRow(2), 13, "图表分组", styles.header);
		cell(data.getRow(2), 14, byValue ? "资产原值（元）" : "资产数量", styles.header);
		for (int index = 0; index < displayed; index++) {
			writeChartRow(data.getRow(index + 3), ranked.get(index).label(), ranked.get(index).measure(byValue));
		}
		if (ranked.size() > displayed) {
			var other = ranked.subList(displayed, ranked.size()).stream()
					.map(group -> group.measure(byValue)).reduce(BigDecimal.ZERO, BigDecimal::add);
			writeChartRow(data.getRow(displayed + 3), "其余分组合计", other);
			return displayed + 1;
		}
		if (displayed == 0) {
			writeChartRow(data.createRow(3), "暂无数据", BigDecimal.ZERO);
			return 1;
		}
		return displayed;
	}

	private void addChart(XSSFDrawing drawing, XSSFSheet dashboard, XSSFSheet data, Styles styles,
			Dimension dimension, int index, int chartSize, boolean byValue) {
		int row = 4 + index / 2 * 23;
		int start = index % 2 == 0 ? 0 : 14;
		int end = index % 2 == 0 ? 13 : 24;
		String sheetTarget = sheetLocation(data.getSheetName());
		Row links = dashboard.getRow(row);
		if (links == null) {
			links = dashboard.createRow(row);
		}
		link(links.createCell(start), dashboard.getWorkbook(), sheetTarget, "查看" + LABELS.get(dimension) + "分组数据", styles.link);

		var chart = drawing.createChart(drawing.createAnchor(0, 0, 0, 0, start, row + 1, end, row + 22));
		String metric = byValue ? "原值（元）" : "数量";
		chart.setTitleText(LABELS.get(dimension) + "资产" + metric + "分布");
		chart.setTitleOverlay(false);
		var categoryRange = new CellRangeAddress(3, chartSize + 2, 13, 13);
		var valueRange = new CellRangeAddress(3, chartSize + 2, 14, 14);
		var categories = XDDFDataSourcesFactory.fromStringCellRange(data, categoryRange);
		var values = XDDFDataSourcesFactory.fromNumericCellRange(data, valueRange);
		String source = "'" + data.getSheetName() + "'!";
		var plot = chart.getCTChart().getPlotArea();
		boolean hasNegativeValue = false;
		for (int i = 0; i < chartSize; i++) {
			hasNegativeValue |= data.getRow(i + 3).getCell(14).getNumericCellValue() < 0;
		}
		if (index % 2 == 1 && !hasNegativeValue) {
			var chartData = (XDDFDoughnutChartData) chart.createData(ChartTypes.DOUGHNUT, null, null);
			chartData.setVaryColors(true);
			chartData.addSeries(categories, values).setTitle(metric);
			chart.getOrAddLegend().setPosition(LegendPosition.RIGHT);
			chart.plot(chartData);
			var ring = plot.getDoughnutChartArray(0);
			var series = ring.getSerArray(0);
			series.getCat().getStrRef().setF(source + categoryRange.formatAsString(null, true));
			series.getVal().getNumRef().setF(source + valueRange.formatAsString(null, true));
			// POI's lite schema omits the union type required by the typed hole-size setter.
			try (var cursor = ring.newCursor()) {
				cursor.toEndToken();
				cursor.beginElement("holeSize", "http://schemas.openxmlformats.org/drawingml/2006/chart");
				cursor.insertAttributeWithValue("val", "55");
			}
		} else {
			var categoryAxis = chart.createCategoryAxis(AxisPosition.LEFT);
			var valueAxis = chart.createValueAxis(AxisPosition.BOTTOM);
			var chartData = (XDDFBarChartData) chart.createData(ChartTypes.BAR, categoryAxis, valueAxis);
			chartData.setBarDirection(BarDirection.BAR);
			chartData.setBarGrouping(BarGrouping.CLUSTERED);
			chartData.addSeries(categories, values).setTitle(metric);
			chart.plot(chartData);
			var bar = plot.getBarChartArray(0);
			var series = bar.getSerArray(0);
			series.getCat().getStrRef().setF(source + categoryRange.formatAsString(null, true));
			series.getVal().getNumRef().setF(source + valueRange.formatAsString(null, true));
			bar.getAxIdArray(0).setVal(1000);
			bar.getAxIdArray(1).setVal(1001);
			plot.getCatAxArray(0).getAxId().setVal(1000);
			plot.getCatAxArray(0).getCrossAx().setVal(1001);
			plot.getValAxArray(0).getAxId().setVal(1001);
			plot.getValAxArray(0).getCrossAx().setVal(1000);
		}
		// Use a workbook name as the fragment so the drawing link stays inside this file.
		String destination = "AssetDashboard" + dimension.name();
		var name = dashboard.getWorkbook().createName();
		name.setNameName(destination);
		name.setRefersToFormula("'" + data.getSheetName() + "'!$A$1");
		var relationship = drawing.getPackagePart().addExternalRelationship("#" + destination,
				PackageRelationshipTypes.HYPERLINK_PART);
		var frame = chart.getGraphicFrame().getCTGraphicalObjectFrame().getNvGraphicFramePr().getCNvPr();
		frame.setId(index + 2);
		frame.setName("Chart " + (index + 1));
		var hyperlink = frame.addNewHlinkClick();
		hyperlink.setId(relationship.getId());
		hyperlink.setTooltip("打开" + data.getSheetName());

		var detail = drawing.createSimpleShape(drawing.createAnchor(0, 0, 0, 0, end - 2, row + 1, end, row + 3));
		detail.setShapeType(ShapeTypes.RECT);
		detail.setFillColor(38, 118, 102);
		detail.setLineStyleColor(38, 118, 102);
		detail.setText("查看数据");
		var detailFrame = detail.getCTShape().getNvSpPr().getCNvPr();
		detailFrame.setId(100 + index);
		detailFrame.setName("Data link " + (index + 1));
		var detailLink = detailFrame.addNewHlinkClick();
		detailLink.setId(relationship.getId());
		detailLink.setTooltip("打开" + data.getSheetName());
	}

	private void writeAssets(SXSSFWorkbook book, Styles styles, Map<Dimension, Map<String, String>> labels,
			Filters filters, Authentication actor) {
		class DetailWriter implements java.util.function.Consumer<Map<String, Object>> {
			private int part = 1;
			private int rowNumber;
			private Sheet sheet = nextSheet(ASSETS);

			private Sheet nextSheet(String name) {
				Sheet next = book.createSheet(name);
				next.setDefaultColumnWidth(22);
				next.setColumnWidth(4, 42 * 256);
				link(next.createRow(0).createCell(0), book, sheetLocation(DASHBOARD), "返回统计看板", styles.link);
				headings(next.createRow(2), ASSET_COLUMNS, styles.header);
				next.createFreezePane(0, 3);
				rowNumber = 3;
				return next;
			}

			@Override
			public void accept(Map<String, Object> asset) {
				if (rowNumber == SpreadsheetVersion.EXCEL2007.getMaxRows()) {
					finish();
					sheet = nextSheet(ASSETS + "-" + ++part);
				}
				Row row = sheet.createRow(rowNumber++);
				for (int i = 0; i < ASSET_FIELDS.length; i++) {
					cell(row, i, asset.get(ASSET_FIELDS[i]), null);
				}
				cell(row, 5, label(labels, Dimension.CATEGORY, asset.get("category")), null);
				cell(row, 6, label(labels, Dimension.SOURCE, asset.get("asset_source")), null);
				cell(row, 7, label(labels, Dimension.STATUS, asset.get("status")), null);
				cell(row, 8, asset.get("asset_value"), styles.money);
			}

			private void finish() {
				sheet.setAutoFilter(new CellRangeAddress(2, Math.max(2, rowNumber - 1), 0, ASSET_COLUMNS.length - 1));
			}
		}
		var writer = new DetailWriter();
		statistics.exportDetails(filters, actor, writer);
		writer.finish();
	}

	private Map<Dimension, Map<String, String>> dictionaryLabels() {
		var result = new EnumMap<Dimension, Map<String, String>>(Dimension.class);
		DICTIONARIES.forEach((dimension, code) -> {
			var values = new java.util.HashMap<String, String>();
			dictionaries.listByCode(code).forEach(item -> values.putIfAbsent(item.getDictValue(), item.getDictName()));
			result.put(dimension, values);
		});
		return result;
	}

	private String label(Map<Dimension, Map<String, String>> labels, Dimension dimension, Object value) {
		if (value == null || value.toString().isBlank()) {
			return "未填写";
		}
		return labels.getOrDefault(dimension, Map.of()).getOrDefault(value.toString(), value.toString());
	}

	private BigDecimal number(Map<String, Object> row, String key) {
		Object value = row.get(key);
		return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
	}

	private void writeChartRow(Row row, String label, BigDecimal value) {
		cell(row, 13, label, null);
		cell(row, 14, value, null);
	}

	private void share(Row row, int column, BigDecimal part, BigDecimal total, CellStyle style) {
		if (total.signum() != 0) {
			cell(row, column, part.divide(total, 8, java.math.RoundingMode.HALF_UP), style);
		}
	}

	private void headings(Row row, String[] values, CellStyle style) {
		for (int index = 0; index < values.length; index++) {
			cell(row, index, values[index], style);
		}
	}

	private void cell(Row row, int column, Object value, CellStyle style) {
		Cell cell = row.createCell(column);
		if (value instanceof Number number) {
			cell.setCellValue(number.doubleValue());
		} else if (value != null) {
			cell.setCellValue(value.toString());
		}
		if (style != null) {
			cell.setCellStyle(style);
		}
	}

	private String sheetLocation(String name) {
		return "'" + name + "'!A1";
	}

	private void link(Cell cell, org.apache.poi.ss.usermodel.Workbook book, String location, String title, CellStyle style) {
		var hyperlink = book.getCreationHelper().createHyperlink(HyperlinkType.DOCUMENT);
		hyperlink.setAddress(location);
		cell.setCellValue(title);
		cell.setHyperlink(hyperlink);
		cell.setCellStyle(style);
	}

	private record Group(String label, BigDecimal count, BigDecimal value, Map<String, Object> statistics) {
		BigDecimal measure(boolean byValue) {
			return byValue ? value : count;
		}
	}

	private static final class Styles {
		private final CellStyle header, title, link, money, percent;

		private Styles(XSSFWorkbook book) {
			header = book.createCellStyle();
			Font heading = book.createFont();
			heading.setBold(true);
			header.setFont(heading);
			title = book.createCellStyle();
			Font titleFont = book.createFont();
			titleFont.setBold(true);
			titleFont.setFontHeightInPoints((short) 18);
			title.setFont(titleFont);
			link = book.createCellStyle();
			Font linkFont = book.createFont();
			linkFont.setColor(IndexedColors.DARK_BLUE.getIndex());
			linkFont.setUnderline(Font.U_SINGLE);
			link.setFont(linkFont);
			money = book.createCellStyle();
			money.setDataFormat(book.createDataFormat().getFormat("#,##0.00"));
			percent = book.createCellStyle();
			percent.setDataFormat(book.createDataFormat().getFormat("0.00%"));
		}
	}
}
