package com.chronos.facility.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.commons.model.PageView;
import com.chronos.facility.service.FacilityAssetAnalysisSkill;
import com.chronos.facility.service.FacilityAssetAnalysisSkill.Answer;
import com.chronos.facility.service.FacilityAssetAnalysisSkill.Intent;
import com.chronos.facility.service.FacilityAssetStatisticsService;
import com.chronos.facility.service.FacilityAssetStatisticsWorkbook;
import com.chronos.facility.service.FacilityAssetStatisticsService.Dimension;
import com.chronos.facility.service.FacilityAssetStatisticsService.Drill;
import com.chronos.facility.service.FacilityAssetStatisticsService.SortMetric;
import com.chronos.facility.service.FacilityAssetStatisticsService.Filters;
import com.chronos.facility.service.FacilityAssetStatisticsService.Summary;
import java.util.Map;
import java.util.Set;
import java.io.IOException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class FacilityAssetStatisticsController {
	private final FacilityAssetStatisticsService service;
	private final FacilityAssetAnalysisSkill analysis;
	private final FacilityAssetStatisticsWorkbook workbook;

	public FacilityAssetStatisticsController(FacilityAssetStatisticsService service, FacilityAssetAnalysisSkill analysis,
			FacilityAssetStatisticsWorkbook workbook) {
		this.service = service;
		this.analysis = analysis;
		this.workbook = workbook;
	}

	@GetMapping("/admin/facility/asset-statistics/export")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public void export(@RequestParam(required = false) String organizationId,
			@RequestParam(required = false) String category, @RequestParam(required = false) String source,
			@RequestParam(required = false) String status, @RequestParam(required = false) String keyword,
			@RequestParam(required = false) Set<Dimension> valueDimensions,
			Authentication actor, HttpServletResponse response) throws IOException {
		response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
		response.setHeader("Content-Disposition", "attachment; filename=asset-statistics.xlsx");
		response.setHeader("Cache-Control", "private, no-store");
		try {
			workbook.export(new Filters(organizationId, category, source, status, keyword),
					valueDimensions == null ? Set.of() : valueDimensions, actor, response.getOutputStream());
		} catch (IOException | RuntimeException exception) {
			if (!response.isCommitted()) {
				response.reset();
			}
			throw exception;
		}
	}

	@GetMapping("/admin/facility/asset-statistics")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<Summary> statistics(@RequestParam(required=false) String organizationId,
			@RequestParam(required=false) String category,@RequestParam(required=false) String source,
			@RequestParam(required=false) String status,@RequestParam(required=false) String keyword,
			@RequestParam(defaultValue="SCHOOL") Dimension dimension,@RequestParam(defaultValue="0") int page,
			@RequestParam(defaultValue="10") int size,Authentication actor) {
		return ResultData.<Summary>builder().code("200").msg("ok")
				.data(service.statistics(new Filters(organizationId,category,source,status,keyword),dimension,page,size,actor))
				.build();
	}

	@PostMapping("/admin/facility/asset-statistics/analyze")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<Answer> analyze(@RequestBody AnalysisCommand command, Authentication actor) {
		return ResultData.<Answer>builder().code("200").msg("ok")
				.data(analysis.ask(command.question(), command.organizationId(), command.knowledgeBaseId(), command.previous(), actor))
				.build();
	}

	@PostMapping("/admin/facility/asset-statistics/analyze/page")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<Summary> analysisPage(@RequestBody AnalysisPage command, Authentication actor) {
		return ResultData.<Summary>builder().code("200").msg("ok")
				.data(analysis.execute(command.intent(), command.organizationId(), command.page(), command.size(), actor))
				.build();
	}

	public record AnalysisCommand(String question, String organizationId, String knowledgeBaseId, Intent previous) {}

	public record AnalysisPage(Intent intent, String organizationId, int page, int size) {}

	@PostMapping("/admin/facility/asset-statistics/drill")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<Summary> drill(@RequestBody DrillCommand command, Authentication actor) {
		if (command.dimension() == null || command.first() == null || command.first().dimension() == null
				|| command.first().dimension() == command.dimension()) {
			throw new IllegalArgumentException("请选择不同的统计维度进行钻取");
		}
		return ResultData.<Summary>builder().code("200").msg("ok")
				.data(service.breakdown(command.filters(), command.first(), command.dimension(), command.sort(),
						command.page(), command.size(), actor)).build();
	}

	@PostMapping("/admin/facility/asset-statistics/drill/details")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<PageView<Map<String,Object>>> details(@RequestBody DetailsCommand command, Authentication actor) {
		if (command.first() == null || command.first().dimension() == null || command.second() == null
				|| command.second().dimension() == null || command.first().dimension() == command.second().dimension()) {
			throw new IllegalArgumentException("请选择需要查看的两个统计分组");
		}
		return ResultData.<PageView<Map<String,Object>>>builder().code("200").msg("ok")
				.data(service.details(command.filters(), command.first(), command.second(), command.detailKeyword(),
						command.page(), command.size(), actor)).build();
	}

	public record DrillCommand(Filters filters, Drill first, Dimension dimension, SortMetric sort, int page, int size) {}
	public record DetailsCommand(Filters filters, Drill first, Drill second, String detailKeyword, int page, int size) {}
}
