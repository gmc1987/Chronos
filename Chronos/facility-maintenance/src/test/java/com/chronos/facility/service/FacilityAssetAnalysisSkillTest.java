package com.chronos.facility.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.chronos.Idao.IOrganizationRepository;
import com.chronos.ai.service.AiModelChatService;
import com.chronos.facility.service.FacilityAssetAnalysisSkill.Metric;
import com.chronos.facility.service.FacilityAssetStatisticsService.Dimension;
import com.chronos.facility.service.FacilityAssetStatisticsService.Filters;
import com.chronos.facility.service.FacilityAssetStatisticsService.SortMetric;
import com.chronos.knowledge.service.KnowledgeService;
import com.chronos.model.vo.DictVO;
import com.chronos.model.pojo.Organization;
import com.chronos.security.DirectoryDataScopeGuard;
import com.chronos.security.IamAuthorization;
import com.chronos.service.iService.IDictService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;

class FacilityAssetAnalysisSkillTest {
	private final AiModelChatService ai = mock(AiModelChatService.class);
	private final FacilityAssetStatisticsService statistics = mock(FacilityAssetStatisticsService.class);
	private final DirectoryDataScopeGuard scopes = mock(DirectoryDataScopeGuard.class);
	private final Authentication actor = mock(Authentication.class);
	private final IOrganizationRepository organizations = mock(IOrganizationRepository.class);
	private final IDictService dictionaries = mock(IDictService.class);
	private final FacilityAssetAnalysisSkill skill = new FacilityAssetAnalysisSkill(ai, new ObjectMapper(),
			statistics, dictionaries, mock(KnowledgeService.class), scopes, mock(IamAuthorization.class), organizations);

	@BeforeEach
	void configureSchool() {
		Organization school = new Organization();
		school.setId("school-1");
		school.setOrganizationName("星河高等职业技术学院（演示）");
		school.setShortName("星河高职");
		school.setOrgCode("SCALE-HV-2026");
		school.setOrganizationType("SCHOOL");
		when(organizations.findById("school-1")).thenReturn(Optional.of(school));
		when(scopes.visibleOrganizationIds(actor)).thenReturn(Set.of("school-1"));
		when(organizations.findAllById(Set.of("school-1"))).thenReturn(List.of(school));
	}

	@Test
	void countsDistinctCategoriesUsingTheSelectedDemoSchool() {
		DictVO inService = new DictVO();
		inService.setDictValue("IN_SERVICE");
		inService.setDictName("在用");
		inService.setStatus(1);
		when(dictionaries.listByCode("FACILITY_ASSET_STATUS")).thenReturn(List.of(inService));
		when(ai.chat(isNull(), anyString())).thenReturn("""
				{"dimensions":[],"metrics":["CATEGORY_COUNT"],"status":"IN_SERVICE","organizationId":"school-1"}
				""");

		var answer = skill.ask("请统计一下星河高等职业技术学院目前在用的资产种类数量给我",
				"school-1", null, null, actor);

		assertThat(answer.intent().clarification()).isNull();
		assertThat(answer.organizationName()).isEqualTo("星河高等职业技术学院（演示）");
		assertThat(answer.intent().metrics()).containsExactly(Metric.CATEGORY_COUNT);
		var prompt = ArgumentCaptor.forClass(String.class);
		verify(ai).chat(isNull(), prompt.capture());
		assertThat(prompt.getValue()).contains("看板当前机构 ID：school-1", "name=星河高等职业技术学院（演示）");
		verify(statistics).statistics(new Filters("school-1", null, null, "IN_SERVICE", null), null,
				null, SortMetric.ASSET_CATEGORY_COUNT, false, null, 0, 10, actor);
	}

	@Test
	void rejectsAnOrganizationOutsideTheAuthorizedCandidates() {
		when(ai.chat(isNull(), anyString())).thenReturn("""
				{"dimensions":["CATEGORY"],"metrics":["COUNT"],"organizationId":"outside-school"}
				""");

		assertThat(skill.ask("统计星河应用技术大学的资产", "school-1", null, null, actor).intent().clarification())
				.contains("无法确定你要查询的机构");
		assertThat(skill.ask("统计星河应用技术大学的资产", null, null, null, actor).intent().clarification())
				.contains("无法确定你要查询的机构");
		verifyNoInteractions(statistics);
	}

	@Test
	void usesTheDashboardSchoolWhenTheQuestionRefersToTheCurrentSchool() {
		when(ai.chat(isNull(), anyString())).thenReturn("""
				{"dimensions":[],"metrics":["CATEGORY_COUNT"],"organizationId":null}
				""");
		var answer = skill.ask("请统计一下当前学校的资产分类总数", "school-1", null, null, actor);

		assertThat(answer.organizationName()).isEqualTo("星河高等职业技术学院（演示）");
		verify(statistics).statistics(new Filters("school-1", null, null, null, null), null, null,
				SortMetric.ASSET_CATEGORY_COUNT, false, null, 0, 10, actor);
	}

	@Test
	void keepsAnExplicitlyNamedAuthorizedSchoolOnLaterPages() {
		Organization school = new Organization();
		school.setId("school-2");
		school.setOrganizationName("星河应用技术大学");
		Set<String> allowed = Set.of("school-1", "school-2");
		when(scopes.visibleOrganizationIds(actor)).thenReturn(allowed);
		when(organizations.findAllById(allowed)).thenReturn(List.of(school));
		when(ai.chat(isNull(), anyString())).thenReturn("""
				{"dimensions":["DEPARTMENT"],"metrics":["CATEGORY_COUNT"],"organizationId":"school-2"}
				""");

		var answer = skill.ask("按部门统计星河应用技术大学的资产种类数量", "school-1", null, null, actor);
		assertThat(answer.organizationName()).isEqualTo("星河应用技术大学");
		skill.execute(answer.intent(), "school-1", 1, 10, actor);
		verify(statistics).statistics(new Filters("school-2", null, null, null, null), Dimension.DEPARTMENT,
				null, SortMetric.ASSET_CATEGORY_COUNT, false, null, 1, 10, actor);

		doThrow(new AccessDeniedException("无权访问该机构数据")).when(scopes).requireOrganization(actor, "school-2");
		assertThatThrownBy(() -> skill.execute(answer.intent(), "school-1", 2, 10, actor))
				.isInstanceOf(AccessDeniedException.class);
	}

	@Test
	void usesModelIntentAndServerScopeForMultiDimensionRanking() {
		when(ai.chat(isNull(), anyString())).thenReturn("""
				{"dimensions":["DEPARTMENT","CATEGORY"],"metrics":["COUNT","ORIGINAL_VALUE"],
				 "orderBy":"ASSET_VALUE","top":10}
				""");

		var answer = skill.ask("按部门和类型查资产，原值排前十", "school-1", null, null, actor);

		assertThat(answer.intent().metrics()).containsExactly(Metric.COUNT, Metric.ORIGINAL_VALUE);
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
