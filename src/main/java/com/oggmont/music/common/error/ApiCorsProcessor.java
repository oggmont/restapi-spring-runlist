package com.oggmont.music.common.error;

import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.cors.DefaultCorsProcessor;
import tools.jackson.databind.json.JsonMapper;

/**
 * Spring's CORS checks, but a refused request (an origin, method or header that isn't
 * allowed) gets the {@link ApiError} envelope like every other error, instead of the
 * plain-text {@code Invalid CORS request}.
 */
public class ApiCorsProcessor extends DefaultCorsProcessor {

	private final JsonMapper jsonMapper;

	public ApiCorsProcessor(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	@Override
	protected void rejectRequest(ServerHttpResponse response) throws IOException {
		response.setStatusCode(HttpStatus.FORBIDDEN);
		response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
		response.getBody()
			.write(this.jsonMapper.writeValueAsBytes(ApiError.of(ErrorCodes.FORBIDDEN,
					"This cross-origin request isn't allowed: the origin, method or a header isn't on the API's CORS list.")));
		response.flush();
	}

}
