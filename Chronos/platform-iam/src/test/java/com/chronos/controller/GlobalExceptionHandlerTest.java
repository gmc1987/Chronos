package com.chronos.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.chronos.commons.model.ResultData;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

class GlobalExceptionHandlerTest {
	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	@Test
	void shouldReturnExplicitBusinessDenialReason() {
		ResponseEntity<ResultData<String>> response = handler.handleAccessDenied(
				new AccessDeniedException("申请人不能审批自己的申请"));

		assertThat(response.getStatusCode().value()).isEqualTo(403);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().getCode()).isEqualTo("403");
		assertThat(response.getBody().getMsg()).isEqualTo("申请人不能审批自己的申请");
	}

	@Test
	void shouldUseSafeFallbackWhenDenialHasNoMessage() {
		ResponseEntity<ResultData<String>> response = handler.handleAccessDenied(
				new AccessDeniedException(""));

		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().getMsg()).isEqualTo("无权访问该资源");
	}

	@Test
	void shouldAvoidWritingAgainAfterAClientDisconnectDuringJsonOutput() {
		var request = new MockHttpServletRequest("GET", "/auth/navigation");
		var disconnect = new AsyncRequestNotUsableException("Response stream failed", new IOException("Broken pipe"));
		var exception = new HttpMessageNotWritableException("Could not write JSON", disconnect);

		assertThat(handler.handleGeneric(exception, request)).isNull();
	}

	@Test
	void shouldStillReturnAnErrorForAnActualJsonSerializationFailure() {
		var request = new MockHttpServletRequest("GET", "/auth/navigation");
		var exception = new HttpMessageNotWritableException("Could not serialize menu");

		assertThat(handler.handleGeneric(exception, request).getStatusCode().value()).isEqualTo(500);
	}
}
