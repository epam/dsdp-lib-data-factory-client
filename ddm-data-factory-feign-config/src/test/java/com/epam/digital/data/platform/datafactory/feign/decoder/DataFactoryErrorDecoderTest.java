/*
 * Copyright 2021 EPAM Systems.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.epam.digital.data.platform.datafactory.feign.decoder;

import static com.epam.digital.data.platform.datafactory.feign.enums.DataFactoryError.CONSTRAINT_VIOLATION;
import static com.epam.digital.data.platform.datafactory.feign.enums.DataFactoryError.JWT_EXPIRED;
import static com.epam.digital.data.platform.datafactory.feign.enums.DataFactoryError.VALIDATION_ERROR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import com.epam.digital.data.platform.starter.errorhandling.dto.ErrorDetailDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.ErrorsListDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.SystemErrorDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.ValidationErrorDto;
import com.epam.digital.data.platform.starter.errorhandling.exception.SystemException;
import com.epam.digital.data.platform.starter.errorhandling.exception.UnauthorizedException;
import com.epam.digital.data.platform.starter.errorhandling.exception.ValidationException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Request;
import feign.RequestTemplate;
import feign.Response;
import feign.codec.ErrorDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith({MockitoExtension.class})
class DataFactoryErrorDecoderTest {

  private static final String MESSAGE_KEY = "key";

  private DataFactoryErrorDecoder errorDecoder;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Mock
  private ErrorDecoder errorDecoderChain;

  @BeforeEach
  void beforeEach() {
    errorDecoder = new DataFactoryErrorDecoder(objectMapper, errorDecoderChain);
  }

  @Test
  void expectRedirectOnChainIfNoResponseBody() {
    var response = mockResponse(HttpStatus.OK, null);

    errorDecoder.decode(MESSAGE_KEY, response);

    verify(errorDecoderChain).decode(MESSAGE_KEY, response);
  }

  @Test
  void expectSystemExceptionLocalizedIfJwtExpired() throws JsonProcessingException {
    var responseBodyStr = objectMapper
        .writeValueAsBytes(SystemErrorDto.builder().code(JWT_EXPIRED.name()).build());
    var response = mockResponse(HttpStatus.OK, responseBodyStr);

    var actualException = errorDecoder.decode("key", response);
    assertThat(actualException).isInstanceOf(SystemException.class);
    assertThat(((SystemException) actualException).getMessageKey()).isEqualTo("data-factory.error.jwt-expired");
    assertThat(((SystemException) actualException).getCode()).isEqualTo(JWT_EXPIRED.name());
  }

  @Test
  void expectValidationExceptionLocalizedIfUnprocessable() throws JsonProcessingException {
    var responseBodyStr =
        objectMapper.writeValueAsBytes(
            ValidationErrorDto.builder()
                .code(VALIDATION_ERROR.name())
                .details(
                    new ErrorsListDto(
                        Collections.singletonList(
                            new ErrorDetailDto("error", null, null, "field", "value"))))
                .build());
    var response = mockResponse(HttpStatus.UNPROCESSABLE_ENTITY, responseBodyStr);

    var actualException = errorDecoder.decode("key", response);
    assertThat(actualException).isInstanceOf(ValidationException.class);
    assertThat(
        ((ValidationException) actualException).getDetails().getErrors().get(0).getMessage())
        .isEqualTo("error");
    assertThat(
        ((ValidationException) actualException).getDetails().getErrors().get(0).getMessageKey())
        .isEqualTo("data-factory.error.validation-error");
    assertThat(((ValidationException) actualException).getCode()).isEqualTo(
        VALIDATION_ERROR.name());
  }

  @Test
  void expectMapToValidDtoResponseIfServiceUnavailable() {
    var response = mockResponse(HttpStatus.SERVICE_UNAVAILABLE, "invalid json".getBytes());

    var actualException = errorDecoder.decode("key", response);
    assertThat(actualException).isInstanceOf(SystemException.class);
    assertThat(((SystemException) actualException).getMessageKey()).isEqualTo(
        "data-factory.error.service-unavailable");
    assertThat(((SystemException) actualException).getCode()).isEqualTo(
        HttpStatus.SERVICE_UNAVAILABLE.name());
  }

  @Test
  void expectConstraintViolationExceptionLocalizedIfConflict() throws JsonProcessingException {
    var responseBodyStr = objectMapper
        .writeValueAsBytes(SystemErrorDto.builder().code(CONSTRAINT_VIOLATION.name()).build());
    var response = mockResponse(HttpStatus.CONFLICT, responseBodyStr);

    var actualException = errorDecoder.decode("key", response);
    assertThat(actualException).isInstanceOf(SystemException.class);
    assertThat(((SystemException) actualException).getMessageKey()).isEqualTo(
        "data-factory.error.constraint-violation");
    assertThat(((SystemException) actualException).getCode()).isEqualTo(
        CONSTRAINT_VIOLATION.name());
  }

  @Test
  void expectUnauthorizedExceptionFromResponseWithStringBody() throws JsonProcessingException {
    var responseBodyStr = "Jwt is expired";
    var response = mockResponse(HttpStatus.UNAUTHORIZED,
        responseBodyStr.getBytes(StandardCharsets.UTF_8));

    var actualException = errorDecoder.decode("key", response);
    assertThat(actualException).isInstanceOf(UnauthorizedException.class);
    assertThat(((UnauthorizedException) actualException).getMessageKey()).isEqualTo(
        "Jwt is expired");
    assertThat(((UnauthorizedException) actualException).getCode()).isEqualTo(
        HttpStatus.UNAUTHORIZED.name());
  }

  @Test
  void expectUnauthorizedExceptionFromResponseWithJsonBody() throws JsonProcessingException {
    var responseBodyStr = objectMapper
        .writeValueAsBytes(SystemErrorDto.builder().code(HttpStatus.UNAUTHORIZED.name()).build());
    var response = mockResponse(HttpStatus.UNAUTHORIZED, responseBodyStr);

    var actualException = errorDecoder.decode("key", response);
    assertThat(actualException).isInstanceOf(SystemException.class);
    assertThat(((SystemException) actualException).getMessageKey()).isEqualTo(
        "data-factory.error.runtime-error");
    assertThat(((UnauthorizedException) actualException).getCode()).isEqualTo(
        HttpStatus.UNAUTHORIZED.name());
  }

  private Response mockResponse(HttpStatus status, byte[] body) {
    return Response.builder()
        .request(
            Request.create(
                Request.HttpMethod.GET,
                "url",
                Collections.emptyMap(),
                new byte[]{},
                Charset.defaultCharset(),
                new RequestTemplate()))
        .body(body)
        .status(status.value())
        .build();
  }
}
