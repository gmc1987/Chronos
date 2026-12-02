package com.chronos.education.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import com.chronos.education.scheduling.dao.ParentProfileRepository;
import com.chronos.education.scheduling.model.ParentProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AcademicDataServiceIdentityTest {

	@Mock
	private ParentProfileRepository parents;

	@InjectMocks
	private AcademicDataService service;

	@Test
	void createParentDiscardsEmptyAndClientAssignedIdentitiesBeforeSaving() {
		for (String id : new String[] { "", " ", "client-id" }) {
			var command = new ParentProfile();
			command.setId(id);
			command.setPhone("13800000001");

			service.saveParent(null, command);

			verify(parents).save(command);
			assertThat(command.getId()).isNull();
		}
	}
}
