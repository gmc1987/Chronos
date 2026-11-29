package com.chronos.facility.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chronos.ai.service.AiModelChatService;
import com.chronos.facility.service.FacilityAssetAnalysisSkill.Metric;
import com.chronos.facility.service.FacilityAssetStatisticsService.Dimension;
import com.chronos.facility.service.FacilityAssetStatisticsService.Filters;
import com.chronos.facility.service.FacilityAssetStatisticsService.SortMetric;
import com.chronos.knowledge.service.KnowledgeService;
import com.chronos.security.DirectoryDataScopeGuard;
import com.chronos.security.IamAuthorization;
import com.chronos.service.iService.IDictService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

class FacilityAssetAnalysisSkillTest {
	private final AiModelChatService ai = mock(AiModelChatService.class);
	private final FacilityAssetStatisticsService statistics = mock(FacilityAssetStatisticsService.class);
	private final DirectoryDataScopeGuard scopes = mock(DirectoryDataScopeGuard.class);
	private final Authentication actor = mock(Authentication.class);
	private final FacilityAssetAnalysisSkill skill = new FacilityAssetAnalysisSkill(ai, new ObjectMapper(),
			statistics, mock(IDictService.class), mock(KnowledgeService.class), scopes, mock(IamAuthorization.class));

	@Test
	void usesModelIntentAndServerScopeForMultiDimensionRanking() {
		when(ai.chat(isNull(), anyString())).thenReturn("""
				{"dimensions":["DEPARTMENT","CATEGORY"],"metrics":["COUNT","ORIGINAL_VALUE"],
				 "orderBy":"ASSET_VALUE","top":10}
				""");

		var answer = skill.ask("按部门和类型查资产，原值排前十", "school-1", null, null, actor);

		assertThat(answer.intent().metrics()).containsExactly(Metric.COUNT, Metric.ORIGINAL_VALUE);
		verify(scopes).requireOrganization(actor, "school-1");
		verify(statistics).statistics(new Filters("school-1", null, null, null, null), Dimension.DEPARTMENT,
				Dimension.CATEGORY, SortMetric.ASSET_VALUE, false, 10, 0, 10, actor);
	}

	@Test
	void rejectsFieldsOutsideTheAllowedQueryContract() {
		when(ai.chat(isNull(), anyString())).thenReturn("""
				{"dimensions":[],"metrics":["COUNT"],"sql":"SELECT * FROM fm_asset"}
				""");

		assertThatThrownBy(() -> skill.ask("统计资产", null, null, null, actor))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("查询条件不符合约定");
	}
}
