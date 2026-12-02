package com.chronos.commons.utils;

import static org.assertj.core.api.Assertions.assertThat;

import com.chronos.model.dto.RoleDTO;
import com.chronos.model.pojo.Role;
import org.junit.jupiter.api.Test;

class BeanCopyUtilTest {

	@Test
	void createKeepsGeneratedIdAndEntityDefaults() {
		for (String suppliedId : new String[] { null, "", " ", "client-id" }) {
			RoleDTO input = new RoleDTO();
			input.setId(suppliedId);
			input.setRoleName("资产管理员");
			input.setDescription("");
			input.setStatus(0);
			Role entity = new Role();
			entity.setDescription("默认说明");

			BeanCopyUtil.copyForCreate(input, entity);

			assertThat(entity.getId()).isNull();
			assertThat(entity.getRoleName()).isEqualTo("资产管理员");
			assertThat(entity.getDescription()).isEqualTo("默认说明");
			assertThat(entity.getStatus()).isZero();
		}
	}

	@Test
	void updateAllowsExplicitClearAndPreservesIdAndOmittedFields() {
		RoleDTO input = new RoleDTO();
		input.setId("other-role");
		input.setDescription("");
		Role entity = new Role();
		entity.setId("existing-role");
		entity.setRoleName("资产管理员");
		entity.setDescription("原描述");

		BeanCopyUtil.copyForUpdate(input, entity);

		assertThat(entity.getId()).isEqualTo("existing-role");
		assertThat(entity.getRoleName()).isEqualTo("资产管理员");
		assertThat(entity.getDescription()).isEmpty();
	}
}
